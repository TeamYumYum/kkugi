package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmCommand;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult.Approved;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult.Rejected;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult.Unknown;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Provider;
import com.ssafy.kkugi.domain.payment.application.PaymentSettlementService.Claim;
import com.ssafy.kkugi.domain.payment.model.PaymentOrder;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 결제 승인(ADR-0038). 순서는 세 단계다. 승인 의도를 커밋한다. 트랜잭션 없이 결제사를 부른다. 결과를 짧은 트랜잭션으로 저장한다. 결제사를 기다리는 동안 DB
 * 연결을 쥐지 않는다.
 *
 * <p>결제사의 답을 받지 못하면 실패로 바꾸지 않는다. 돈이 나갔을 수 있기 때문이다. {@code UNKNOWN}으로 두고 {@link
 * PaymentRecoveryService}가 결제사에 물어 정한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentConfirmService {
    private final PaymentSettlementService settlement;
    private final PaymentGateway gateway;
    private final PaymentMetrics metrics;

    /**
     * 결제창 인증을 마친 결제를 승인한다. 같은 주문에 여러 번 와도 결제사 승인은 한 번만 부른다. 돌려준 상태가 {@code CONFIRMING}이나 {@code
     * UNKNOWN}이면 화면은 주문 조회로 결과를 기다린다.
     *
     * @throws BusinessException {@link PaymentSettlementService#beginConfirm}과 같다. 결제를 끈 서버면 {@code
     *     PAYMENT_UNAVAILABLE}(503)
     */
    public PaymentOrderView confirm(Long memberId, String orderNo, String paymentKey, long amount) {
        if (gateway.provider() == Provider.OFF) {
            throw new BusinessException(ErrorCode.PAYMENT_UNAVAILABLE);
        }
        Claim claim;
        try {
            claim = settlement.beginConfirm(memberId, orderNo, paymentKey, amount);
        } catch (DataIntegrityViolationException e) {
            // 다른 주문이 이미 쓴 결제 키다
            throw new BusinessException(ErrorCode.PAYMENT_ORDER_CONFLICT);
        }
        PaymentOrder order = claim.order();
        if (claim.claimed()) {
            requestApproval(order, PaymentSettlementSource.CONFIRM);
        }
        return settlement.view(order.getId());
    }

    /** 결제사에 승인을 요청하고 결과를 저장한다. 복구도 같은 멱등키로 이 길을 쓴다. */
    void requestApproval(PaymentOrder order, PaymentSettlementSource source) {
        ConfirmResult result =
                gateway.confirm(
                        new ConfirmCommand(
                                order.getPaymentKey(),
                                order.getOrderNo(),
                                order.getAmount(),
                                order.idempotencyKey()));
        switch (result) {
            case Approved approved -> {
                metrics.confirm("approved");
                if (!settlement.settle(order.getId(), approved.payment(), source)) {
                    settlement.keepUnknown(order.getId(), "APPROVAL_NOT_VERIFIED");
                }
            }
            case Rejected rejected -> {
                metrics.confirm("rejected");
                settlement.fail(order.getId(), rejected.code());
            }
            case Unknown unknown -> {
                metrics.confirm("unknown");
                log.warn(
                        "결제 승인 결과를 받지 못했다. 복구 작업이 확인한다. orderNo={}, reason={}",
                        order.getOrderNo(),
                        unknown.reason());
                settlement.keepUnknown(order.getId(), unknown.reason());
            }
        }
    }
}
