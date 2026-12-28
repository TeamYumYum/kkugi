package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.LookupResult;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.LookupResult.Found;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.LookupResult.NotFound;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.LookupResult.Unavailable;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Payment;
import com.ssafy.kkugi.domain.payment.model.PaymentOrder;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 승인 여부를 모르는 주문을 결제사에 물어 정한다(ADR-0038).
 *
 * <ul>
 *   <li>승인됐으면 확정한다.
 *   <li>승인되지 않고 끝났으면 실패로 닫는다.
 *   <li>아직 승인 전이면 승인 가능 시간 안에서만 같은 멱등키로 다시 승인한다. 앞선 요청이 늦게 도착해도 결제사가 하나로 묶는다.
 *   <li>조회하지 못했거나 판단할 수 없으면 그대로 두고 나중에 다시 묻는다.
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentRecoveryService {

    /** 다시 승인할 수 있는 시간. 토스는 인증 뒤 10분 안의 승인만 받는다. */
    static final Duration APPROVAL_WINDOW = Duration.ofMinutes(10);

    /** 승인 기록이 없으면 실패로 닫는 시간. 토스 결제의 유효 시간 30분에 여유를 더했다. 그 전에는 늦은 승인이 남아 있을 수 있다. */
    static final Duration GIVE_UP_AFTER = Duration.ofMinutes(35);

    static final int BATCH_SIZE = 50;

    /** 한 회차에 새 주문을 집는 시간. 작업 잠금(1분)이 끝나기 전에 다음 회차로 넘긴다. */
    private static final Duration ROUND_BUDGET = Duration.ofSeconds(25);

    private final PaymentSettlementService settlement;
    private final PaymentConfirmService confirmService;
    private final PaymentGateway gateway;
    private final PaymentClock clock;
    private final PaymentMetrics metrics;
    private final MemberOnboardingStatus members;

    /** 확인할 때가 된 주문을 처리한다. 한 주문이 실패해도 다음 주문을 계속한다. 확인한 주문 수를 돌려준다. */
    public int recoverDue() {
        int checked = 0;
        long deadline = System.nanoTime() + ROUND_BUDGET.toNanos();
        for (PaymentOrder order : settlement.due(BATCH_SIZE)) {
            if (System.nanoTime() - deadline > 0) {
                break;
            }
            try {
                if (settlement.claimCheck(order)) {
                    resolve(order, PaymentSettlementSource.RECOVERY, true);
                    checked++;
                }
            } catch (RuntimeException e) {
                log.error("결제 복구가 실패했다. 다음에 다시 확인한다. orderNo={}", order.getOrderNo(), e);
            }
        }
        metrics.unresolvedOrders(settlement.countUnresolved());
        return checked;
    }

    /**
     * 결제사 상태로 주문을 정한다.
     *
     * @param mayRetryApproval 참이면 승인 전인 결제를 다시 승인할 수 있다. 웹훅은 진행 중인 승인과 겹치므로 거짓이다
     */
    void resolve(PaymentOrder order, PaymentSettlementSource source, boolean mayRetryApproval) {
        LookupResult result = gateway.find(order.getPaymentKey());
        switch (result) {
            case Found found -> resolveFound(order, found.payment(), source, mayRetryApproval);
            case NotFound ignored -> resolveNotApproved(order, "NOT_FOUND", mayRetryApproval);
            case Unavailable unavailable -> {
                if (mayRetryApproval) {
                    settlement.keepUnknown(order.getId(), unavailable.reason());
                }
            }
        }
    }

    private void resolveFound(
            PaymentOrder order,
            Payment payment,
            PaymentSettlementSource source,
            boolean mayRetryApproval) {
        switch (payment.state()) {
            case DONE -> {
                if (!settlement.settle(order.getId(), payment, source)) {
                    settlement.keepUnknown(order.getId(), "APPROVAL_NOT_VERIFIED");
                } else if (members.isWithdrawn(order.getMemberId())) {
                    log.error("탈퇴한 회원의 결제가 승인돼 있다. 환불이 필요하다. orderNo={}", order.getOrderNo());
                }
            }
            case NOT_APPROVED -> settlement.fail(order.getId(), "NOT_APPROVED");
            case CANCELED -> settlement.fail(order.getId(), "CANCELED_BY_PROVIDER");
            case PENDING -> resolveNotApproved(order, "PENDING", mayRetryApproval);
            case PARTIAL_CANCELED, OTHER ->
                    // 돈이 일부 남았거나 모르는 상태다. 자동으로 정하지 않는다
                    settlement.keepUnknown(order.getId(), "PROVIDER_" + payment.state());
        }
    }

    private void resolveNotApproved(PaymentOrder order, String reason, boolean mayRetryApproval) {
        if (!mayRetryApproval) {
            return;
        }
        LocalDateTime now = clock.now();
        // 탈퇴한 회원의 결제를 새로 승인하면 이용권을 받을 사람이 없다. 앞선 요청이 승인됐는지만 본다
        if (now.isBefore(order.getConfirmRequestedAt().plus(APPROVAL_WINDOW))
                && !members.isWithdrawn(order.getMemberId())) {
            confirmService.requestApproval(order, PaymentSettlementSource.RECOVERY);
        } else if (now.isBefore(order.getConfirmRequestedAt().plus(GIVE_UP_AFTER))) {
            settlement.keepUnknown(order.getId(), reason);
        } else {
            settlement.fail(order.getId(), "APPROVAL_EXPIRED");
        }
    }
}
