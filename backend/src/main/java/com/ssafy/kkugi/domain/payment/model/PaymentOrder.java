package com.ssafy.kkugi.domain.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 결제 주문 하나(ADR-0038). 이 entity는 만들기와 읽기만 한다. 상태 전이는 승인 요청, 웹훅, 복구, 대사가 경쟁하므로 {@link
 * PaymentOrderRepository}의 조건부 UPDATE가 맡는다.
 *
 * <p>시각은 모두 한국 시간이고 서비스의 시계 값을 넣는다.
 */
@Entity
@Table(
        name = "payment_order",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_payment_order_order_no", columnNames = "order_no"),
            @UniqueConstraint(name = "uk_payment_order_payment_key", columnNames = "payment_key"),
            @UniqueConstraint(
                    name = "uk_payment_order_member_id_client_request_id",
                    columnNames = {"member_id", "client_request_id"})
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 결제사에 보내는 주문번호. 추측할 수 없는 값이다. */
    @Column(name = "order_no", nullable = false, updatable = false, length = 64)
    private String orderNo;

    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    /** 화면이 만든 등록 키. 같은 값의 재요청은 같은 주문을 받는다. */
    @Column(name = "client_request_id", nullable = false, updatable = false, length = 36)
    private String clientRequestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_code", nullable = false, updatable = false, length = 30)
    private PaymentProduct product;

    @Column(nullable = false, updatable = false)
    private int quantity;

    /** 원 단위 금액. 주문 때의 가격이다. */
    @Column(nullable = false, updatable = false)
    private long amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentOrderStatus status;

    /** 결제사의 결제 키. 승인을 부르기 전에 저장해 응답을 잃어도 조회할 수 있게 한다. */
    @Column(name = "payment_key", length = 200)
    private String paymentKey;

    /** 승인을 처음 시작한 시각. 다시 승인할 수 있는 시간과 실패로 닫는 시각의 기준이다. */
    @Column(name = "confirm_requested_at")
    private LocalDateTime confirmRequestedAt;

    /** 복구 작업이 다음에 확인할 시각. 정해진 상태에서는 null이다. */
    @Column(name = "next_check_at")
    private LocalDateTime nextCheckAt;

    /** 복구 작업이 확인한 횟수. 선점의 조건으로도 쓴다. */
    @Column(name = "check_count", nullable = false)
    private int checkCount;

    /** 마지막 실패나 미확인의 이유. 결제사 오류 코드나 내부 코드다. */
    @Column(name = "failure_code", length = 100)
    private String failureCode;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static PaymentOrder create(
            Long memberId, UUID clientRequestId, PaymentProduct product, LocalDateTime createdAt) {
        if (memberId == null
                || memberId <= 0
                || clientRequestId == null
                || product == null
                || createdAt == null) {
            throw new IllegalArgumentException("주문 값이 올바르지 않다");
        }
        PaymentOrder order = new PaymentOrder();
        order.orderNo = "KK-" + UUID.randomUUID();
        order.memberId = memberId;
        order.clientRequestId = clientRequestId.toString();
        order.product = product;
        order.quantity = product.getQuantity();
        order.amount = product.getAmount();
        order.status = PaymentOrderStatus.READY;
        order.createdAt = createdAt;
        return order;
    }

    /** 결제사에 보내는 멱등키. 주문 하나에 하나이고 다시 승인할 때도 같은 값을 쓴다. */
    public String idempotencyKey() {
        return "confirm-" + orderNo;
    }
}
