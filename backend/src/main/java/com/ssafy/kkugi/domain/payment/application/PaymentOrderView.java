package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.domain.payment.model.PaymentOrder;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import java.time.LocalDateTime;

/** 회원에게 보여 줄 주문. 결제 키와 내부 확인 값은 담지 않는다. */
public record PaymentOrderView(
        String orderNo,
        PaymentProduct product,
        String productName,
        long amount,
        PaymentOrderStatus status,
        String failureCode,
        LocalDateTime approvedAt) {

    static PaymentOrderView of(PaymentOrder order) {
        return new PaymentOrderView(
                order.getOrderNo(),
                order.getProduct(),
                order.getProduct().getDisplayName(),
                order.getAmount(),
                order.getStatus(),
                // 미확인 이유는 내부 값이다. 실패로 정해진 뒤에만 보여 준다
                order.getStatus() == PaymentOrderStatus.FAILED ? order.getFailureCode() : null,
                order.getApprovedAt());
    }
}
