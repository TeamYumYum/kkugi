package com.ssafy.kkugi.domain.coaching.application;

/**
 * 이번 주 주간 운동 진행(S15P31E101-279). 화면이 "이번 주 3회 중 2회"를 보여 줄 값이다.
 *
 * @param countedCount 이번 주 인정 운동 횟수. 판정과 같은 규칙으로 조회할 때 센다. 판정 행의 {@code counted_count}(판정 때 센 값)와
 *     달리 목표를 넘겨도 계속 늘어난다
 * @param achieved 인정 횟수가 이번 주 목표 이상인가. 즉시 판정이 실패해 판정 행이 아직 없어도 기록대로 참이다
 */
// 운동 기록 조회가 실패하면 화면 응답에서 이 값 자리가 null이 된다(WeeklyWorkoutGoalService.progress)
public record WeeklyWorkoutProgress(int countedCount, boolean achieved) {}
