package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.LookupResult.Found;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Payment;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.PaymentState;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Transaction;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.TransactionsResult;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.TransactionsResult.Fetched;
import com.ssafy.kkugi.domain.payment.model.PaymentLedgerEntry;
import com.ssafy.kkugi.domain.payment.model.PaymentLedgerEntryRepository;
import com.ssafy.kkugi.domain.payment.model.PaymentReconciliationIssue;
import com.ssafy.kkugi.domain.payment.model.PaymentReconciliationIssueRepository;
import com.ssafy.kkugi.domain.payment.model.PaymentReconciliationIssueType;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 결제사 거래와 내부 원장을 비교한다(ADR-0038). 승인 요청, 웹훅, 복구가 모두 놓친 건을 찾는 마지막 확인이다.
 *
 * <p>자동으로 고치는 것은 하나뿐이다. 결제사가 승인했고 주문번호와 금액이 맞는데 원장에 없는 주문은 결제를 다시 조회해 확정한다. 돈을 돌려주는 취소나 원장 수정은 하지
 * 않고 불일치로 남겨 사람에게 넘긴다.
 */
@Slf4j
@Service
public class PaymentReconciliationService {

    /**
     * 기간 경계의 여유. 결제사 거래는 넓게 읽고 원장은 안쪽만 비교한다. 두 시계가 조금 달라도 경계에 있는 정상 거래를 결제사 누락으로 잘못 보지 않는다. 뺀 부분은
     * 다음 회차의 기간에 들어온다.
     */
    static final Duration EDGE = Duration.ofMinutes(5);

    private final PaymentGateway gateway;
    private final PaymentSettlementService settlement;
    private final PaymentLedgerEntryRepository ledger;
    private final PaymentReconciliationIssueRepository issues;
    private final PaymentClock clock;
    private final PaymentMetrics metrics;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public PaymentReconciliationService(
            PaymentGateway gateway,
            PaymentSettlementService settlement,
            PaymentLedgerEntryRepository ledger,
            PaymentReconciliationIssueRepository issues,
            PaymentClock clock,
            PaymentMetrics metrics,
            PlatformTransactionManager transactionManager) {
        this.gateway = gateway;
        this.settlement = settlement;
        this.ledger = ledger;
        this.issues = issues;
        this.clock = clock;
        this.metrics = metrics;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    /** 기간의 거래를 비교한다. 결제사 거래를 못 읽으면 아무것도 판단하지 않는다. */
    public Report reconcile(LocalDateTime from, LocalDateTime to) {
        TransactionsResult result = gateway.transactions(from, to);
        if (!(result instanceof Fetched fetched)) {
            log.warn(
                    "결제사 거래를 읽지 못해 대사를 건너뛴다. reason={}",
                    ((TransactionsResult.Unavailable) result).reason());
            return new Report(false, 0, 0, 0);
        }
        List<Transaction> transactions = fetched.transactions();
        List<Transaction> approvals =
                transactions.stream().filter(t -> t.state() == PaymentState.DONE).toList();
        Map<String, PaymentLedgerEntry> recorded = recorded(approvals);

        int found = 0;
        int repaired = 0;
        for (Transaction approval : approvals) {
            PaymentLedgerEntry entry = recorded.get(approval.transactionKey());
            if (entry == null) {
                Missing missing = settleMissing(approval);
                if (missing == Missing.EXPLAINED) {
                    resolveIfOpen(approval.transactionKey());
                    continue;
                }
                boolean settled = missing == Missing.SETTLED;
                found +=
                        record(
                                PaymentReconciliationIssueType.INTERNAL_MISSING,
                                approval.transactionKey(),
                                approval.orderNo(),
                                approval.amount(),
                                null,
                                settled);
                repaired += settled ? 1 : 0;
            } else if (entry.getAmount() != approval.amount()) {
                found +=
                        record(
                                PaymentReconciliationIssueType.AMOUNT_MISMATCH,
                                approval.transactionKey(),
                                approval.orderNo(),
                                approval.amount(),
                                entry.getAmount(),
                                false);
            }
        }
        found += providerMissing(from, to, approvals);
        found += cancelMismatch(transactions);
        closeSettledLater();
        metrics.openIssues(count());
        return new Report(true, transactions.size(), found, repaired);
    }

    private Map<String, PaymentLedgerEntry> recorded(List<Transaction> approvals) {
        if (approvals.isEmpty()) {
            return Map.of();
        }
        List<String> keys = approvals.stream().map(Transaction::transactionKey).toList();
        return readTx.execute(
                status ->
                        ledger.findAllByTransactionKeyIn(keys).stream()
                                .collect(
                                        Collectors.toMap(
                                                PaymentLedgerEntry::getTransactionKey,
                                                Function.identity())));
    }

    private enum Missing {
        /** 이번 대사가 확정했다. */
        SETTLED,
        /** 불일치가 아니다. 그사이 복구가 확정했거나 결제사가 돈을 모두 돌려줬다. */
        EXPLAINED,
        /** 사람이 확인해야 한다. */
        OPEN
    }

    /** 거래 목록만 믿지 않고 결제를 다시 조회해, 주문과 맞는 승인일 때만 확정한다. */
    private Missing settleMissing(Transaction approval) {
        Payment payment =
                gateway.find(approval.paymentKey()) instanceof Found found ? found.payment() : null;
        if (payment != null && payment.state() == PaymentState.CANCELED) {
            return Missing.EXPLAINED;
        }
        boolean settled =
                payment != null
                        && approval.transactionKey().equals(payment.transactionKey())
                        && settlement
                                .findByOrderNo(approval.orderNo())
                                .filter(order -> order.getAmount() == approval.amount())
                                // 이미 다른 거래로 결제된 주문이면 두 번 받은 돈이다. 자동으로 정하지 않는다
                                .filter(order -> order.getApprovedAt() == null)
                                .map(
                                        order ->
                                                settlement.settle(
                                                        order.getId(),
                                                        payment,
                                                        PaymentSettlementSource.RECONCILIATION))
                                .orElse(false);
        if (settled) {
            return Missing.SETTLED;
        }
        // 원장은 대사를 시작할 때 한 번 읽었다. 그 뒤에 복구나 웹훅이 확정했는지 다시 본다
        return recorded(List.of(approval)).isEmpty() ? Missing.OPEN : Missing.EXPLAINED;
    }

    private void resolveIfOpen(String transactionKey) {
        writeTx.executeWithoutResult(
                status ->
                        issues.findByTypeAndTransactionKey(
                                        PaymentReconciliationIssueType.INTERNAL_MISSING,
                                        transactionKey)
                                .ifPresent(issue -> issue.resolve(clock.now())));
    }

    /** 원장에 없다고 남긴 뒤 복구가 확정한 거래를 닫는다. 닫지 않으면 사람이 볼 것과 섞인다. */
    private void closeSettledLater() {
        writeTx.executeWithoutResult(
                status -> {
                    Map<String, PaymentReconciliationIssue> open =
                            issues
                                    .findAllByTypeAndResolvedAtIsNull(
                                            PaymentReconciliationIssueType.INTERNAL_MISSING)
                                    .stream()
                                    .collect(
                                            Collectors.toMap(
                                                    PaymentReconciliationIssue::getTransactionKey,
                                                    Function.identity()));
                    if (!open.isEmpty()) {
                        ledger.findAllByTransactionKeyIn(List.copyOf(open.keySet()))
                                .forEach(e -> open.get(e.getTransactionKey()).resolve(clock.now()));
                    }
                });
    }

    private int providerMissing(LocalDateTime from, LocalDateTime to, List<Transaction> approvals) {
        Set<String> provided =
                approvals.stream().map(Transaction::transactionKey).collect(Collectors.toSet());
        List<PaymentLedgerEntry> entries =
                readTx.execute(
                        status ->
                                ledger.findAllByApprovedAtGreaterThanEqualAndApprovedAtLessThan(
                                        from.plus(EDGE), to.minus(EDGE)));
        int found = 0;
        for (PaymentLedgerEntry entry : entries) {
            if (!provided.contains(entry.getTransactionKey())) {
                found +=
                        record(
                                PaymentReconciliationIssueType.PROVIDER_MISSING,
                                entry.getTransactionKey(),
                                entry.getOrderNo(),
                                null,
                                entry.getAmount(),
                                false);
            }
        }
        return found;
    }

    /** 이 서비스는 취소를 부르지 않는다. 그래서 결제된 주문의 취소 거래는 모두 밖에서 생긴 것이다. */
    private int cancelMismatch(List<Transaction> transactions) {
        int found = 0;
        for (Transaction transaction : transactions) {
            if (transaction.state() != PaymentState.CANCELED
                    && transaction.state() != PaymentState.PARTIAL_CANCELED) {
                continue;
            }
            Long paidAmount =
                    settlement
                            .findByOrderNo(transaction.orderNo())
                            .filter(order -> order.getApprovedAt() != null)
                            .map(order -> order.getAmount())
                            .orElse(null);
            if (paidAmount != null) {
                found +=
                        record(
                                PaymentReconciliationIssueType.CANCEL_MISMATCH,
                                transaction.transactionKey(),
                                transaction.orderNo(),
                                transaction.amount(),
                                paidAmount,
                                false);
            }
        }
        return found;
    }

    /** 처음 찾은 불일치만 1을 돌려준다. 짧은 대사와 긴 대사는 잠금이 달라 겹칠 수 있고, 유일 키가 한 줄만 남긴다. */
    private int record(
            PaymentReconciliationIssueType type,
            String transactionKey,
            String orderNo,
            Long providerAmount,
            Long ledgerAmount,
            boolean resolved) {
        Boolean created;
        try {
            created =
                    writeTx.execute(
                            status -> {
                                LocalDateTime now = clock.now();
                                PaymentReconciliationIssue issue =
                                        issues.findByTypeAndTransactionKey(type, transactionKey)
                                                .orElse(null);
                                boolean isNew = issue == null;
                                if (isNew) {
                                    issue =
                                            PaymentReconciliationIssue.of(
                                                    type,
                                                    transactionKey,
                                                    orderNo,
                                                    providerAmount,
                                                    ledgerAmount,
                                                    now);
                                }
                                if (resolved) {
                                    issue.resolve(now);
                                }
                                issues.saveAndFlush(issue);
                                return isNew;
                            });
        } catch (DataIntegrityViolationException e) {
            // 짧은 대사와 긴 대사가 겹쳐 다른 쪽이 먼저 남겼다
            return 0;
        }
        if (!Boolean.TRUE.equals(created)) {
            return 0;
        }
        metrics.issue(type);
        if (resolved) {
            log.warn("원장에 없던 결제를 대사가 확정했다. orderNo={}", orderNo);
        } else {
            log.error("결제 대사가 사람이 확인할 불일치를 찾았다. type={}, orderNo={}", type, orderNo);
        }
        return 1;
    }

    private long count() {
        return readTx.execute(status -> issues.countByResolvedAtIsNull());
    }

    /**
     * 대사 한 번의 결과.
     *
     * @param completed 거짓이면 결제사 거래를 못 읽어 비교하지 않았다
     * @param found 이번에 처음 찾은 불일치 수
     * @param repaired 자동으로 확정한 주문 수
     */
    public record Report(boolean completed, int transactions, int found, int repaired) {}
}
