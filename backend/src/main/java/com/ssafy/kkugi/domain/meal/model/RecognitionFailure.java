package com.ssafy.kkugi.domain.meal.model;

/** 사진 인식이 실패한 이유. 운영과 검수에서 원인을 나누려고 저장하며, 회원에게는 보내지 않는다. */
public enum RecognitionFailure {
    /** 정한 시간 안에 인식이 끝나지 않았다. 늦게 온 결과는 읽지 않는다(Q-MEAL-18). */
    TIMEOUT,
    /** 인식 서버에 닿지 않았거나 모델이 준비되지 않았다. */
    UNAVAILABLE,
    /** 인식 서버가 사진을 받지 않았다(열 수 없는 이미지, 치수 한계 등). */
    REJECTED,
    /** 인식 서버 내부 오류. */
    ERROR,
    /** 응답이 인식 계약(후보 1~3개, 서로 다른 이름 등)에 맞지 않았다. */
    INVALID_RESPONSE
}
