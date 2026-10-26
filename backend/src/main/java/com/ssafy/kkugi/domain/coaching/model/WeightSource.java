package com.ssafy.kkugi.domain.coaching.model;

/** 체중 기록의 출처. Health Connect 연동은 MVP2에서 추가한다(REQ-COACH-10). */
public enum WeightSource {
    /** 회원이 체중 기록 화면에서 입력했다. */
    MANUAL,
    /** 온보딩 때 입력한 시작 체중으로 서버가 만들었다. 기존 회원의 데이터 이관도 이 값이다(S15P31E101-230). */
    ONBOARDING
}
