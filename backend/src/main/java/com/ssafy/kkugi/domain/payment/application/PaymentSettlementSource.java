package com.ssafy.kkugi.domain.payment.application;

/** 결제를 확정하는 경로. 넷이 같은 주문을 동시에 확정하려 할 수 있다. */
public enum PaymentSettlementSource {
    CONFIRM,
    WEBHOOK,
    RECOVERY,
    RECONCILIATION
}
