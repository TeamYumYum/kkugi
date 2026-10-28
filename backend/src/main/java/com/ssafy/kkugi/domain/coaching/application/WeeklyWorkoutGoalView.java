package com.ssafy.kkugi.domain.coaching.application;

/**
 * 회원의 주간 운동 목표 상태. 목표를 정한 적이 없으면 {@code configured}가 거짓이고 두 주는 null이다. 임의 목표를 만들지 않는다(정책 2장).
 *
 * @param thisWeek 이번 주에 적용되는 목표
 * @param nextWeek 다음 주에 적용될 목표. 바꾼 값이 있으면 그 값이다
 * @param progress 이번 주 진행. 인정 횟수는 조회할 때 운동 기록으로 다시 센다(S15P31E101-279)
 */
public record WeeklyWorkoutGoalView(
        boolean configured,
        WeeklyWorkoutTarget thisWeek,
        WeeklyWorkoutTarget nextWeek,
        WeeklyWorkoutProgress progress) {

    static final WeeklyWorkoutGoalView NOT_CONFIGURED =
            new WeeklyWorkoutGoalView(false, null, null, null);
}
