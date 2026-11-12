package com.nyamnyam.feature.workout.data.model

import java.time.Instant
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

/**
 * 운동 스트릭(`growth/me`의 `workout`). [lastWeekStartDate]는 가장 늦게 판정된 주의 월요일이다.
 * [checkedAt]은 이 값을 서버에서 받은 시각이다. 연결이 없을 때 "마지막으로 확인한 스트릭 · 오후 6:12"에 쓴다(S15P31E101-668)
 */
data class WorkoutStreak(
    val currentWeeks: Int,
    val lastWeekStartDate: LocalDate?,
    val checkedAt: Instant? = null,
)

/**
 * 주간 목표 판정 이력(`GET /weekly-workout-goal/me/history`). 서버 값 그대로이며 폰에서 판정하지 않는다.
 *
 * @property to 범위 종료일(한국 오늘). 이 날짜가 든 주가 이번 주다
 * @property weeks 주 시작일 오름차순
 */
data class WeeklyGoalHistory(
    val to: LocalDate,
    val weeks: List<GoalHistoryWeek>,
)

/** @property achieved 저장된 판정의 달성 여부. 판정이 없으면 null @property targetCount 그 판정에 적용된 목표. 판정이 없으면 null */
data class GoalHistoryWeek(
    val weekStartDate: LocalDate,
    val achieved: Boolean?,
    val targetCount: Int?,
)
