package com.ssafy.kkugi.domain.coaching.application;

import java.time.LocalDate;

/**
 * 한 주에 적용되는 주간 운동 목표.
 *
 * @param weekStartDate 그 주의 월요일(한국 시간)
 * @param targetCount 그 주의 목표 횟수(1~7)
 * @param firstWeek 처음 목표를 정한 주인가. 그 주는 인정 운동 1회로 달성한다(정책 1장 3)
 */
public record WeeklyWorkoutTarget(LocalDate weekStartDate, int targetCount, boolean firstWeek) {}
