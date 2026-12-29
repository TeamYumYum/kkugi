package com.ssafy.kkugi.domain.payment.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 결제 승인 요청(ADR-0038). 결제창이 성공 주소로 돌려준 값을 그대로 보낸다. */
public record PaymentConfirmRequest(
        @Schema(description = "결제사의 결제 키")
                @NotBlank
                @Size(max = 200)
                @Pattern(regexp = "[A-Za-z0-9_-]*")
                String paymentKey,
        @Schema(description = "원 단위 금액. 주문 금액과 다르면 승인하지 않는다") @NotNull @Positive Long amount) {}
