package com.ssafy.kkugi.domain.payment.application;

import java.util.Optional;

/** 웹훅의 출처를 확인하는 포트(ADR-0038). 구현은 결제사 규격을 아는 {@code infrastructure/payment}에 있다. */
public interface PaymentWebhookVerifier {

    /**
     * @return 결제사가 보낸 것이 맞으면 내용. 서명, 전송 시각, 보안 키 중 하나라도 확인되지 않으면 빈 값이다
     */
    Optional<Notice> verify(byte[] body, String signatureHeader, String transmissionTime);

    /**
     * @param orderNo 본문의 주문번호. 우리가 쓰지 않는 이벤트면 null이다
     */
    record Notice(String orderNo) {}
}
