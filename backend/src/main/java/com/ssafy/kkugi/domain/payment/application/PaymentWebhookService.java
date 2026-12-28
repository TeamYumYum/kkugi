package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 결제사 웹훅(ADR-0038). 서명을 검증한 뒤에도 본문의 상태를 믿지 않는다. 본문은 어느 주문을 확인할지 고르는 데만 쓰고, 상태와 금액은 결제사 조회로 정한다.
 *
 * <p>중복과 순서가 바뀐 웹훅은 같은 조회 결과와 조건부 상태 전이가 흡수한다. 조회에 실패해도 오류로 답하지 않는다. 복구 작업이 이어받기 때문이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentWebhookService {
    private final PaymentWebhookVerifier verifier;
    private final PaymentSettlementService settlement;
    private final PaymentRecoveryService recovery;

    /**
     * @param body 받은 본문 그대로의 바이트. 다시 직렬화하면 서명이 달라진다
     * @throws BusinessException 서명이나 전송 시각이 틀리면 {@code PAYMENT_WEBHOOK_REJECTED}(401)
     */
    public void receive(byte[] body, String signatureHeader, String transmissionTime) {
        String orderNo =
                verifier.verify(body, signatureHeader, transmissionTime)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.PAYMENT_WEBHOOK_REJECTED))
                        .orderNo();
        if (orderNo == null) {
            return;
        }
        settlement
                .findByOrderNo(orderNo)
                .filter(order -> order.getStatus().isUnresolved())
                .ifPresent(
                        order -> {
                            try {
                                recovery.resolve(order, PaymentSettlementSource.WEBHOOK, false);
                            } catch (RuntimeException e) {
                                log.error("웹훅으로 결제를 확정하지 못했다. 복구 작업이 확인한다. orderNo={}", orderNo, e);
                            }
                        });
    }
}
