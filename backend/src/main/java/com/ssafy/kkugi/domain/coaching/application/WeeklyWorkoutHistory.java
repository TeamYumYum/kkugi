package com.ssafy.kkugi.domain.coaching.application;

import java.time.LocalDate;
import java.util.List;

/** 최근 30일 전부터 오늘까지와 겹치는 주의 확정 판정. 날짜는 모두 한국 시간 기준이다. */
public record WeeklyWorkoutHistory(LocalDate from, LocalDate to, List<Week> weeks) {

    public WeeklyWorkoutHistory {
        weeks = List.copyOf(weeks);
    }

    /**
     * 미판정은 achieved=null이며, 정확한 원천이 없으면 achievedOn도 null이다. targetCount는 저장된 판정 행의 목표 횟수이고, 미판정이면
     * null이다(S15P31E101-643). 판정 행의 인정 횟수는 판정 때 센 값이라 내보내지 않는다(S15P31E101-279).
     */
    public record Week(
            LocalDate weekStartDate, Boolean achieved, LocalDate achievedOn, Integer targetCount) {}
}
