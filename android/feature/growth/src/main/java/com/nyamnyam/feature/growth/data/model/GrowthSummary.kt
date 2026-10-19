package com.nyamnyam.feature.growth.data.model

import java.time.DayOfWeek

/**
 * 성장 탭이 보여 주는 꾸기와 두 스트릭의 현재 값(REQ-GROWTH-01·06·07·11·13).
 * 지금은 목데이터이고, Growth 서버 API가 생기면 그 응답을 이 모양으로 바꾼다.
 * 한 주는 한국 시간 월요일 0시부터 일요일 24시까지다(Q-GROWTH-09).
 *
 * @property nickname 꾸기 이름 앞에 붙는 회원 닉네임
 * @property today 한국 시간 기준 오늘의 요일. 이번 주 칸에서 "오늘"을 표시할 때 쓴다
 */
data class GrowthSummary(
    val nickname: String,
    val today: DayOfWeek,
    val dietStreak: DietStreak,
    val workoutStreak: WorkoutStreak,
)

/**
 * 식단 스트릭. 하루 목표를 달성한 날이 이어진 일수다(REQ-GROWTH-06·07).
 * 달성 판정은 Coaching이 그날 자정에 한 번 하므로(ADR-0015), 오늘은 아직 판정 결과가 없다.
 *
 * @property days 지금 이어지고 있는 일수. 온보딩 직후는 0이다
 * @property thisWeek 이번 주에 판정이 끝난 날의 결과. 판정 전인 날(오늘, 앞으로 올 날, 가입 전)은 넣지 않는다
 */
data class DietStreak(
    val days: Int,
    val thisWeek: Map<DayOfWeek, DayResult>,
)

/** 하루 목표 판정 결과. */
enum class DayResult {
    ACHIEVED,
    MISSED,
}

/**
 * 운동 스트릭. 주간 운동 목표 횟수를 채운 주가 이어진 주수다(REQ-GROWTH-13).
 * 주중에 목표를 채워도 주가 끝날 때 반영된다.
 *
 * @property weeks 지금 이어지고 있는 주수. 온보딩 직후는 0이다
 * @property workoutDays 이번 주에 운동한 요일
 * @property weeklyGoal 주간 운동 목표 횟수. 정하는 방법은 미결이다(Q-GROWTH-10)
 * @property doneThisWeek 이번 주에 목표 횟수로 인정된 운동 횟수. 세는 기준은 미결이다(Q-GROWTH-11)
 */
data class WorkoutStreak(
    val weeks: Int,
    val workoutDays: Set<DayOfWeek>,
    val weeklyGoal: Int,
    val doneThisWeek: Int,
)
