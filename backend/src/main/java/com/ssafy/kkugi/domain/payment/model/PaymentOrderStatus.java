package com.ssafy.kkugi.domain.payment.model;

import java.util.Set;

/** 주문 상태(ADR-0038). 전이는 {@link PaymentOrderRepository}의 조건부 UPDATE만 한다. */
public enum PaymentOrderStatus {
    /** 주문을 만들었고 승인을 시작하지 않았다. */
    READY,
    /** 승인 의도를 저장했고 결제사의 답을 기다린다. */
    CONFIRMING,
    /** 결제사의 답을 받지 못해 승인 여부를 모른다. 실패가 아니다. */
    UNKNOWN,
    /** 승인을 확인했고 원장에 적었다. */
    PAID,
    /** 승인되지 않은 것을 확인했다. */
    FAILED;

    /** 승인 여부가 아직 정해지지 않은 상태. */
    public static final Set<PaymentOrderStatus> UNRESOLVED = Set.of(CONFIRMING, UNKNOWN);

    /** 결제사 조회로 승인이 증명되면 {@link #PAID}로 바꿀 수 있는 상태. 대사만 쓴다. */
    public static final Set<PaymentOrderStatus> NOT_PAID =
            Set.of(READY, CONFIRMING, UNKNOWN, FAILED);

    public boolean isUnresolved() {
        return UNRESOLVED.contains(this);
    }
}
