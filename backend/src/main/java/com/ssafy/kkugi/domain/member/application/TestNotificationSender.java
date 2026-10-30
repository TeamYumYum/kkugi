package com.ssafy.kkugi.domain.member.application;

/**
 * 개발 서버에서 알림이 실제로 오는지 확인하는 시험 발송 포트(S15P31E101-362 플랜 U4 A). 구현은 {@code infrastructure/fcm}에
 * 있다(ADR-0021).
 */
public interface TestNotificationSender {

    /** 그 회원이 등록한 폰들에 고정 문구의 시험 알림을 보낸다. 발송이 꺼져 있으면 아무것도 하지 않는다. */
    void sendTo(Long memberId);
}
