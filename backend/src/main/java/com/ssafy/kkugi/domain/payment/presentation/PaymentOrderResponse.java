package com.ssafy.kkugi.domain.payment.presentation;

import com.ssafy.kkugi.domain.payment.application.PaymentClock;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderView;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

/** 주문 상태(ADR-0038). */
public record PaymentOrderResponse(
        @Schema(description = "주문번호", requiredMode = Schema.RequiredMode.REQUIRED) String orderNo,
        @Schema(description = "상품 코드", requiredMode = Schema.RequiredMode.REQUIRED)
                PaymentProduct productCode,
        @Schema(description = "상품 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                String productName,
        @Schema(description = "원 단위 금액", requiredMode = Schema.RequiredMode.REQUIRED) long amount,
        @Schema(
                        description =
                                "READY 승인 전, CONFIRMING 승인 중, UNKNOWN 승인 여부 확인 중, PAID 결제됨, FAILED 결제되지 않음",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                PaymentOrderStatus status,
        @Schema(description = "FAILED일 때의 이유 코드", nullable = true) String failureCode,
        @Schema(description = "승인 시각(+09:00). PAID일 때만 있다", nullable = true)
                OffsetDateTime approvedAt) {

    static PaymentOrderResponse from(PaymentOrderView order) {
        return new PaymentOrderResponse(
                order.orderNo(),
                order.product(),
                order.productName(),
                order.amount(),
                order.status(),
                order.failureCode(),
                order.approvedAt() == null
                        ? null
                        : order.approvedAt().atZone(PaymentClock.ZONE).toOffsetDateTime());
    }
}
