package com.ssafy.kkugi.domain.payment.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 파는 상품. 가격은 여기에서만 정하고 요청이 보낸 금액으로 정하지 않는다(ADR-0038).
 *
 * <p>이름은 주문 행에 저장되고 이벤트로 나가므로 배포 뒤 바꾸지 않는다. 가격을 바꿔도 이미 만든 주문은 주문 때의 금액을 쓴다.
 */
@Getter
@RequiredArgsConstructor
public enum PaymentProduct {
    /** AI 루틴 추천을 주 5회 한도와 별도로 5회 더 받는다. */
    AI_ROUTINE_5("AI 루틴 추천 5회", 3_900L, 5);

    private final String displayName;

    /** 원 단위 가격. */
    private final long amount;

    /** 주는 이용권 수. */
    private final int quantity;
}
