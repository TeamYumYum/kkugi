package com.ssafy.kkugi.domain.payment.model;

/** 결제사 거래와 내부 원장이 어긋난 종류(ADR-0038). */
public enum PaymentReconciliationIssueType {
    /** 결제사는 승인했는데 원장에 없다. 회원은 돈을 냈고 이용권을 받지 못했다. */
    INTERNAL_MISSING,
    /** 원장에 있는데 결제사 거래에 없다. */
    PROVIDER_MISSING,
    /** 두 기록의 금액이 다르다. */
    AMOUNT_MISMATCH,
    /** 결제사는 취소했는데 내부는 결제된 상태다. */
    CANCEL_MISMATCH
}
