package com.nyamnyam.feature.workout.data.model

import java.time.LocalDate

/**
 * 주간 운동 목표(REQ-COACH-16). 서버 응답(`WeeklyWorkoutGoalResponse`) 그대로이며 폰에서 계산하지 않는다.
 *
 * @property configured 목표를 정한 적이 있는가. 거짓이면 세 값이 모두 null이다
 * @property progress 이번 주 진행. 정했어도 서버가 운동 기록을 일시적으로 세지 못하면 null이다
 */
data class WeeklyGoal(
    val configured: Boolean,
    val thisWeek: GoalWeek?,
    val nextWeek: GoalWeek?,
    val progress: GoalProgress?,
)

/** @property firstWeek 처음 목표를 정한 주. 그 주는 1회로 달성한다 */
data class GoalWeek(
    val weekStartDate: LocalDate,
    val targetCount: Int,
    val firstWeek: Boolean,
)

data class GoalProgress(
    val countedCount: Int,
    val achieved: Boolean,
)

/** 운동 스트릭(`growth/me`의 `workout`). [lastWeekStartDate]는 가장 늦게 판정된 주의 월요일이다 */
data class WorkoutStreak(
    val currentWeeks: Int,
    val lastWeekStartDate: LocalDate?,
)
