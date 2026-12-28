package com.ssafy.kkugi.domain.payment.presentation;

import com.ssafy.kkugi.domain.payment.application.PaymentConfirmService;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 루틴 추천 이용권 결제(ADR-0038). 로그인한 회원 자신의 주문만 다룬다(REQ-NF-02). */
@Tag(name = "Payment")
@RestController
@RequestMapping(value = "/api/v1/payments", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentOrderService orders;
    private final PaymentConfirmService confirms;

    @Operation(
            operationId = "getPaymentCatalog",
            summary = "파는 상품 조회",
            description =
                    "상품과 결제창을 여는 데 필요한 값을 준다. provider가 OFF면 결제를 받지 않는 서버이고 화면은 구매 버튼을 막는다. FAKE는 로컬 개발용이라 결제창 없이 승인으로 넘어간다. checkingPayment가 참이면 결과를 확인 중인 결제가 있으므로 화면은 구매를 막고 기다리게 한다. 오류: UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @GetMapping("/products")
    public ApiResponse<PaymentCatalogResponse> products(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ApiResponse.ok(PaymentCatalogResponse.from(orders.catalog(member.memberId())));
    }

    @Operation(
            operationId = "createPaymentOrder",
            summary = "주문 만들기",
            description =
                    "주문을 만들고 주문번호와 금액을 준다. 금액은 서버의 상품 가격이다. 같은 회원의 같은 clientRequestId면 처음 만든 주문을 준다. 오류: INVALID_INPUT(400), UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), PAYMENT_ORDER_CONFLICT(409) 같은 clientRequestId로 다른 상품을 주문함, PAYMENT_UNAVAILABLE(503) 결제를 받지 않는 서버.")
    @PostMapping("/orders")
    public ApiResponse<PaymentOrderResponse> create(
            @Valid @RequestBody PaymentOrderCreateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ApiResponse.ok(
                PaymentOrderResponse.from(
                        orders.create(
                                member.memberId(),
                                request.clientRequestId(),
                                request.productCode())));
    }

    @Operation(
            operationId = "getPaymentOrder",
            summary = "주문 조회",
            description =
                    "주문 상태를 준다. CONFIRMING이나 UNKNOWN이면 결제사에 확인하는 중이므로 몇 초 간격으로 다시 부른다. 오류: UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), PAYMENT_ORDER_NOT_FOUND(404) 없거나 다른 회원의 주문.")
    @GetMapping("/orders/{orderNo}")
    public ApiResponse<PaymentOrderResponse> get(
            @PathVariable String orderNo,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ApiResponse.ok(PaymentOrderResponse.from(orders.get(member.memberId(), orderNo)));
    }

    @Operation(
            operationId = "confirmPaymentOrder",
            summary = "결제 승인",
            description =
                    "결제창 인증을 마친 결제를 승인하고 주문 상태를 준다. 여러 번 보내도 승인은 한 번이다. PAID면 이용권을 준다. FAILED면 돈이 나가지 않았고 새 주문으로 다시 산다. CONFIRMING이나 UNKNOWN이면 승인 여부를 확인하는 중이므로 다시 결제하지 않고 주문 조회로 기다린다. 오류: INVALID_INPUT(400), PAYMENT_AMOUNT_MISMATCH(400) 금액이 주문과 다름, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), PAYMENT_ORDER_NOT_FOUND(404) 없거나 다른 회원의 주문, PAYMENT_ORDER_CONFLICT(409) 다른 결제로 이미 처리한 주문, PAYMENT_UNAVAILABLE(503) 결제를 받지 않는 서버.")
    @PostMapping("/orders/{orderNo}/confirm")
    public ApiResponse<PaymentOrderResponse> confirm(
            @PathVariable String orderNo,
            @Valid @RequestBody PaymentConfirmRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ApiResponse.ok(
                PaymentOrderResponse.from(
                        confirms.confirm(
                                member.memberId(),
                                orderNo,
                                request.paymentKey(),
                                request.amount())));
    }
}
