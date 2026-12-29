package com.ssafy.kkugi.domain.workout.model;

/** 이용권 이력의 종류(ADR-0038). */
public enum AiRoutinePassEntryType {
    /** 결제로 받았다. 근거는 결제 주문 ID다. */
    GRANT,
    /** 추천 작업을 등록하며 한 장 썼다. 근거는 작업 ID다. */
    USE,
    /** 쓴 이용권이 돌아왔다. 근거는 쓴 작업 ID다. */
    RESTORE
}
