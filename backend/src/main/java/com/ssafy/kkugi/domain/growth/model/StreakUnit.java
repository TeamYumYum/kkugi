package com.ssafy.kkugi.domain.growth.model;

import java.time.LocalDate;

/**
 * 스트릭 단위(모델 문서 1.2). 식단 스트릭은 일, 운동 스트릭은 주를 쓴다. 같은 셈법에서 "직전 단위"가 하루 전인지 7일 전인지만 다르다. 주는 판정 결과에 실린
 * 월요일 날짜로 가리키며, Growth는 그 날짜가 어느 주인지 다시 판단하지 않는다(규칙 9).
 */
public enum StreakUnit {
    DAY(1),
    WEEK(7);

    private final int days;

    StreakUnit(int days) {
        this.days = days;
    }

    /** 바로 앞 단위. 일이면 하루 전, 주면 7일 전 월요일이다. */
    public LocalDate previous(LocalDate on) {
        return on.minusDays(days);
    }
}
