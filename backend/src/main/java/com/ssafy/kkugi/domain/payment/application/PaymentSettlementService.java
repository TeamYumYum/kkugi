package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Payment;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.PaymentState;
import com.ssafy.kkugi.domain.payment.event.PaymentCompleted;
import com.ssafy.kkugi.domain.payment.model.PaymentLedgerEntry;
import com.ssafy.kkugi.domain.payment.model.PaymentLedgerEntryRepository;
import com.ssafy.kkugi.domain.payment.model.PaymentOrder;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderRepository;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주문의 상태를 바꾸는 짧은 트랜잭션 모음(ADR-0038). 결제사는 여기서 부르지 않는다.
 *
 * <p>승인 요청, 웹훅, 복구, 대사가 같은 주문을 동시에 확정하려 할 수 있다. 상태를 조건으로 건 UPDATE에서 1행을 바꾼 쪽만 원장과 이벤트를 쓰므로 어느 경로가
 * 이겨도 한 번만 남는다. 원장의 유일 키는 이 규칙이 깨졌을 때의 두 번째 방어선이다.
 *
 * <p>0행을 받은 쪽은 주문을 다시 읽어 이긴 쪽의 결과를 돌려준다. MySQL의 기본 격리 수준(REPEATABLE READ)에서는 이 다시 읽기가 처음 읽은 스냅숏을
 * 돌려주어 이긴 쪽의 변경이 보이지 않는다. 그래서 다시 읽는 두 메서드는 READ COMMITTED로 연다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentSettlementService {

    /** 승인 호출이 끝나지 않았다고 볼 시간. 승인 읽기 제한(30초)보다 길어 진행 중인 호출과 복구가 겹치지 않는다. */
    static final Duration IN_FLIGHT = Duration.ofSeconds(60);

    /** 결과를 모르게 된 뒤 처음 확인할 때까지의 시간. */
    static final Duration FIRST_CHECK = Duration.ofSeconds(5);

    /** 확인 간격의 상한. */
    static final Duration MAX_CHECK_INTERVAL = Duration.ofMinutes(10);

    private final PaymentOrderRepository orders;
    private final PaymentLedgerEntryRepository ledger;
    private final DurableEventPublisher events;
    private final PaymentClock clock;
    private final PaymentMetrics metrics;

    /**
     * 승인 의도를 저장한다. 커밋된 뒤에 결제사를 불러야 응답을 잃거나 서버가 죽어도 복구할 수 있다.
     *
     * @return {@code claimed}가 참이면 이 호출이 승인을 맡는다. 거짓이면 이미 다른 요청이 맡았고 주문의 지금 상태를 돌려준다
     * @throws BusinessException 내 주문이 아니면 {@code PAYMENT_ORDER_NOT_FOUND}(404), 금액이 다르면 {@code
     *     PAYMENT_AMOUNT_MISMATCH}(400), 다른 결제 키로 이미 처리한 주문이면 {@code PAYMENT_ORDER_CONFLICT}(409)
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Claim beginConfirm(Long memberId, String orderNo, String paymentKey, long amount) {
        PaymentOrder order =
                orders.findByOrderNoAndMemberId(orderNo, memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.PAYMENT_ORDER_NOT_FOUND));
        if (order.getAmount() != amount) {
            throw new BusinessException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
        if (order.getStatus() == PaymentOrderStatus.READY) {
            LocalDateTime now = clock.now();
            boolean claimed =
                    orders.claimConfirm(order.getId(), paymentKey, now, now.plus(IN_FLIGHT)) == 1;
            order = orders.findById(order.getId()).orElseThrow();
            if (claimed) {
                return new Claim(true, order);
            }
        }
        if (!paymentKey.equals(order.getPaymentKey())) {
            throw new BusinessException(ErrorCode.PAYMENT_ORDER_CONFLICT);
        }
        return new Claim(false, order);
    }

    /**
     * 결제사가 승인했다고 말한 결제를 확정한다. 주문번호, 금액, 상태를 다시 대조하고 다르면 아무것도 바꾸지 않는다.
     *
     * @return 지금 이 주문이 결제된 상태면 참. 이미 다른 경로가 확정했어도 참이다
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean settle(Long orderId, Payment payment, PaymentSettlementSource source) {
        PaymentOrder order = orders.findById(orderId).orElseThrow();
        if (!proves(order, payment)) {
            log.error(
                    "결제사 승인 내용이 주문과 달라 확정하지 않는다. orderNo={}, source={}, orderAmount={},"
                            + " providerAmount={}, state={}",
                    order.getOrderNo(),
                    source,
                    order.getAmount(),
                    payment.amount(),
                    payment.state());
            return false;
        }
        int changed =
                orders.markPaid(
                        orderId,
                        payment.paymentKey(),
                        payment.approvedAt(),
                        source == PaymentSettlementSource.RECONCILIATION
                                ? PaymentOrderStatus.NOT_PAID
                                : PaymentOrderStatus.UNRESOLVED);
        if (changed == 0) {
            // 다른 경로가 먼저 정했다. 원장과 이벤트는 그쪽이 썼다
            return orders.findById(orderId).orElseThrow().getStatus() == PaymentOrderStatus.PAID;
        }
        ledger.saveAndFlush(
                PaymentLedgerEntry.of(
                        order,
                        payment.paymentKey(),
                        payment.transactionKey(),
                        payment.approvedAt(),
                        clock.now()));
        events.publish(
                new PaymentCompleted(
                        orderId,
                        order.getMemberId(),
                        order.getProduct().name(),
                        order.getQuantity()));
        metrics.settled(source);
        return true;
    }

    /** 승인되지 않은 것이 확실한 주문을 닫는다. */
    @Transactional
    public void fail(Long orderId, String code) {
        orders.markFailed(orderId, code, PaymentOrderStatus.UNRESOLVED);
    }

    /** 결과를 모르는 주문을 남기고 다음 확인 시각을 정한다. 확인할수록 간격을 두 배로 늘린다. */
    @Transactional
    public void keepUnknown(Long orderId, String reason) {
        PaymentOrder order = orders.findById(orderId).orElseThrow();
        orders.markUnknown(
                orderId,
                reason,
                clock.now().plus(checkInterval(order.getCheckCount())),
                PaymentOrderStatus.UNRESOLVED);
    }

    /** 확인할 때가 된 주문을 읽는다. 아직 선점하지 않는다. */
    @Transactional(readOnly = true)
    public List<PaymentOrder> due(int limit) {
        return orders.findDue(PaymentOrderStatus.UNRESOLVED, clock.now(), Limit.of(limit));
    }

    /** 복구할 주문을 선점한다. 거짓이면 다른 서버가 먼저 집었다. 확인 중에 서버가 죽으면 {@link #IN_FLIGHT} 뒤에 다시 집힌다. */
    @Transactional
    public boolean claimCheck(PaymentOrder order) {
        return orders.claimCheck(
                        order.getId(),
                        order.getCheckCount(),
                        PaymentOrderStatus.UNRESOLVED,
                        clock.now().plus(IN_FLIGHT))
                == 1;
    }

    @Transactional(readOnly = true)
    public Optional<PaymentOrder> findByOrderNo(String orderNo) {
        return orders.findByOrderNo(orderNo);
    }

    @Transactional(readOnly = true)
    public PaymentOrderView view(Long orderId) {
        return PaymentOrderView.of(orders.findById(orderId).orElseThrow());
    }

    @Transactional(readOnly = true)
    public long countUnresolved() {
        return orders.countByStatusIn(PaymentOrderStatus.UNRESOLVED);
    }

    static Duration checkInterval(int checkCount) {
        // 5초, 10초, 20초, … 로 늘리다가 10분에서 멈춘다
        long seconds = FIRST_CHECK.toSeconds() << Math.min(checkCount, 10);
        return Duration.ofSeconds(Math.min(seconds, MAX_CHECK_INTERVAL.toSeconds()));
    }

    /** 결제사 기록이 이 주문의 승인을 증명하는가. */
    private static boolean proves(PaymentOrder order, Payment payment) {
        return payment.state() == PaymentState.DONE
                && Objects.equals(payment.orderNo(), order.getOrderNo())
                && payment.amount() == order.getAmount()
                && payment.paymentKey() != null
                && payment.transactionKey() != null
                && payment.approvedAt() != null;
    }

    /** 승인 선점의 결과. */
    public record Claim(boolean claimed, PaymentOrder order) {}
}
