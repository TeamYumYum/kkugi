package com.ssafy.kkugi.domain.payment.presentation;

import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** 주문 만들기 요청(ADR-0038). 금액은 받지 않는다. */
public record PaymentOrderCreateRequest(
        @Schema(description = "화면이 만든 등록 키. 다시 보낼 때 같은 값을 쓴다") @NotNull UUID clientRequestId,
        @Schema(description = "상품 코드") @NotNull PaymentProduct productCode) {}
