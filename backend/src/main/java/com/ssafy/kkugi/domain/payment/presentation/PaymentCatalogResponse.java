package com.ssafy.kkugi.domain.payment.presentation;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Provider;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderService.Catalog;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 파는 상품과 결제창 정보(ADR-0038). */
public record PaymentCatalogResponse(
        @Schema(
                        description = "OFF 결제 안 받음, FAKE 로컬 가짜 결제사, TOSS 토스페이먼츠 테스트",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Provider provider,
        @Schema(description = "결제창을 여는 공개 키. TOSS일 때만 있다", nullable = true) String clientKey,
        @Schema(description = "상품 목록", requiredMode = Schema.RequiredMode.REQUIRED)
                List<ProductItem> products,
        @Schema(
                        description = "승인 결과를 확인 중인 결제가 있는지. 참이면 다시 사지 않게 한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean checkingPayment) {

    static PaymentCatalogResponse from(Catalog catalog) {
        return new PaymentCatalogResponse(
                catalog.provider(),
                catalog.clientKey(),
                catalog.products().stream()
                        .map(p -> new ProductItem(p.code(), p.name(), p.amount()))
                        .toList(),
                catalog.checkingPayment());
    }

    @Schema(name = "PaymentProductItem")
    public record ProductItem(
            @Schema(description = "상품 코드", requiredMode = Schema.RequiredMode.REQUIRED)
                    PaymentProduct productCode,
            @Schema(description = "상품 이름", requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(description = "원 단위 가격", requiredMode = Schema.RequiredMode.REQUIRED)
                    long amount) {}
}
