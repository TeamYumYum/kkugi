package com.ssafy.kkugi.domain.payment.event;

/**
 * 결제 승인을 확인하고 원장에 적었다(ADR-0038). 원장과 같은 트랜잭션에서 {@code DurableEventPublisher}로 발행한다. 주문마다 한 번 발행하지만
 * 전달은 두 번 될 수 있다. 받는 쪽은 {@code orderId}로 한 번만 처리한다.
 *
 * @param productCode {@code PaymentProduct}의 이름
 * @param quantity 줄 이용권 수. 주문 때의 값이다
 */
public record PaymentCompleted(long orderId, long memberId, String productCode, int quantity) {}
