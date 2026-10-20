package com.nyamnyam.feature.growth.data.model

import java.time.LocalDate

/**
 * 성장 탭이 보여 주는 꾸기와 두 스트릭의 현재 값(REQ-GROWTH-01·11). 성장 조회 API(`GET /api/v1/growth/me`,
 * `contracts/openapi.json`의 `GrowthSummaryResponse`)와 같은 값만 담는다. 지금은 목데이터이고, `:core` 생성 DTO가 생기면
 * Repository가 그 응답을 이 모양으로 바꾼다.
 *
 * 닉네임, 이번 주 운동한 요일, 운동 횟수, 주간 목표는 서버가 주지 않으므로 담지 않는다(Q-GROWTH-10·11).
 *
 * @property started 꾸기를 받았는지. 온보딩 전 회원은 false이고 두 스트릭이 0이다
 * @property today 한국 시간 기준 오늘(REQ-NF-06). 서버가 아니라 Repository가 기기 시계로 정한다. 이번 주 칸과 "오늘" 표시에 쓴다
 */
data class GrowthSummary(
    val started: Boolean,
    val today: LocalDate,
    val dietStreak: DietStreak,
    val workoutStreak: WorkoutStreak,
)

/**
 * 식단 스트릭. 하루 목표를 달성한 날이 이어진 일수다(REQ-GROWTH-06·07).
 * 달성 판정은 Coaching이 그날 자정에 한 번 하므로(ADR-0015), 오늘은 아직 판정 결과가 없다.
 *
 * @property days 지금 이어지고 있는 일수. 온보딩 직후는 0이다
 * @property longestDays 가장 길었던 일수. 화면에는 아직 보여 주지 않는다(Q-GROWTH-05)
 * @property thisWeek 이번 주(한국 시간 월요일부터 오늘까지) 판정이 끝난 날의 결과. 판정이 없는 날은 넣지 않는다
 */
data class DietStreak(
    val days: Int,
    val longestDays: Int,
    val thisWeek: Map<LocalDate, DayResult>,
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
 * @property longestWeeks 가장 길었던 주수. 화면에는 아직 보여 주지 않는다(Q-GROWTH-05)
 */
data class WorkoutStreak(
    val weeks: Int,
    val longestWeeks: Int,
)
