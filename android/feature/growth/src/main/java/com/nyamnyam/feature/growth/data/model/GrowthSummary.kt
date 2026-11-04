package com.nyamnyam.feature.growth.data.model

import java.time.LocalDate

/**
 * 성장 탭이 보여 주는 꾸기와 두 스트릭의 현재 값(REQ-GROWTH-01·11). 성장 조회 API(`GET /api/v1/growth/me`,
 * `contracts/openapi.json`의 `GrowthSummaryResponse`)와 같은 값만 담는다. `DefaultGrowthRepository`가 서버 응답을 이 모양으로 바꾼다.
 *
 * 닉네임, 이번 주 운동한 요일, 운동 횟수, 주간 목표는 서버가 주지 않으므로 담지 않는다(Q-GROWTH-10·11).
 *
 * @property started 꾸기를 받았는지. 온보딩 전 회원은 false이고 두 스트릭이 0이다
 * @property startedOn 성장 시작일(한국 시간). 꾸기를 받기 전이면 null이다. 블럭 길이 이 날보다 앞으로 가지 않는다(플랜 S15P31E101-253 설계 결정 8)
 * @property today 한국 시간 기준 오늘(REQ-NF-06). 서버가 아니라 Repository가 기기 시계로 정한다. 블럭 길과 "오늘" 표시에 쓴다
 * @property badges 서버가 저장해 둔 뱃지 전부. 받지 못한 뱃지도 들어 있고 [GrowthBadge.earnedOn]이 null이다(REQ-GROWTH-08)
 * @property path 날짜별 식단 판정. 블럭 길의 종류를 이 값으로만 정한다(S15P31E101-300 설계 결정 3)
 * @property workoutDates 운동을 기록한 날(한국 시간). 블럭 윗면에 덤벨을 넣는다(S15P31E101-404 설계 결정 4).
 * 운동 기록 조회가 실패하면 비어 있다. 비었다는 것이 "운동하지 않았다"를 뜻하지는 않는다
 * @property weeklyGoalDates 주간 운동 목표를 채운 날(한국 시간). 그 블럭 전체를 황금색으로 바꾼다(설계 결정 5).
 * 달성한 주인데 서버가 도달일을 주지 않으면 그 주의 날짜가 들어 있지 않다
 */
data class GrowthSummary(
    val started: Boolean,
    val startedOn: LocalDate?,
    val today: LocalDate,
    val dietStreak: DietStreak,
    val workoutStreak: WorkoutStreak,
    val badges: List<GrowthBadge> = emptyList(),
    val path: GrowthPath = GrowthPath.EMPTY,
    val workoutDates: Set<LocalDate> = emptySet(),
    val weeklyGoalDates: Set<LocalDate> = emptySet(),
)

/**
 * 서버가 저장해 둔 뱃지 하나(REQ-GROWTH-08). 받았는지와 받은 날짜를 서버가 정하므로 화면이 최고 기록으로 추정하지 않는다.
 * 뱃지 종류는 서버가 늘릴 수 있으므로 화면은 [code]를 알지 못해도 [name]과 [earnedOn]만으로 그린다.
 *
 * @property code 종류 식별자. 표시명과 독립이다. 같은 뱃지를 다시 받지 않도록 서버가 이 값으로 가른다
 * @property name 표시명. 예: "식단 7일"
 * @property description 받는 방법 설명
 * @property category 묶음. 식단은 `DIET`이고 운동은 `WORKOUT`이다
 * @property conditionKind 조건 종류. 식단 연속일 뱃지는 `STREAK_DAYS`다
 * @property threshold 조건 값. 식단 연속일 뱃지는 마일스톤 일수다
 * @property earnedOn 받은 날(한국 시간). 아직 받지 못했으면 null이다
 */
data class GrowthBadge(
    val code: String,
    val name: String,
    val description: String,
    val category: String,
    val conditionKind: String,
    val threshold: Int,
    val earnedOn: LocalDate?,
) {
    /** 연속 일수로 받는 식단 뱃지인지. 아직 못 받았을 때 "며칠 남았어요"를 셀 수 있는 종류다 */
    val isDietStreak: Boolean get() = category == "DIET" && conditionKind == "STREAK_DAYS" && threshold > 0

    // 운동은 주 단위로 쌓이므로 식단 일수와 구분한다.
    val isWorkoutStreak: Boolean get() = category == "WORKOUT" && conditionKind == "STREAK_WEEKS" && threshold > 0
}

/**
 * 서버가 돌려준 날짜별 식단 판정(`GrowthPathResponse`). 서버는 성장 시작일과 30일 전 가운데 늦은 날부터 오늘까지를 준다.
 *
 * @property from 판정을 아는 기간의 첫날. 성장 기록이 없으면 null이다
 * @property to 판정을 아는 기간의 마지막 날(오늘). 성장 기록이 없으면 null이다
 * @property days 판정이 있는 날만 담는다. 판정이 아직 없거나 기간 밖인 날은 들어 있지 않다
 * @property weeklyGoals 주간 운동 목표의 저장 판정. 주 시작일(월요일)로 가른다. 판정이 아직 없는 주는 들어 있지 않다
 */
data class GrowthPath(
    val from: LocalDate?,
    val to: LocalDate?,
    val days: Map<LocalDate, DayResult>,
    val weeklyGoals: Map<LocalDate, WeeklyGoal> = emptyMap(),
) {
    companion object {
        val EMPTY = GrowthPath(from = null, to = null, days = emptyMap())
    }
}

/**
 * Growth에 반영된 주간 운동 목표 판정 하나(`GrowthPathWeekResponse`). 황금 블럭을 만들어도 되는 주인지 가리는 데 쓴다.
 *
 * @property achieved 그 주의 목표를 채웠는가. 판정이 없는 주는 [GrowthPath.weeklyGoals]에 아예 없다
 * @property recovered 명시적 문의 복구로 받은 달성인가. 복구일은 목표 도달일이 아니므로 황금 블럭을 만들지 않는다(설계 모델 6.1)
 */
data class WeeklyGoal(
    val achieved: Boolean,
    val recovered: Boolean,
)

/**
 * 식단 스트릭. 하루 목표를 달성한 날이 이어진 일수다(REQ-GROWTH-06·07).
 * 달성 판정은 Coaching이 그날 자정에 한 번 하므로(ADR-0015), 오늘은 아직 판정 결과가 없다.
 *
 * @property days 지금 이어지고 있는 일수. 온보딩 직후는 0이다
 * @property longestDays 가장 길었던 일수. 스트릭 상세에서 최고 기록으로 보여 준다(Q-GROWTH-05)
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
 * 주중에 목표를 채우면 주가 끝나기를 기다리지 않고 그 즉시 1주가 늘어난다. 목표를 채우지 못한 주는 끝난 뒤에 0주가 된다.
 *
 * @property weeks 지금 이어지고 있는 주수. 온보딩 직후는 0이다
 * @property longestWeeks 가장 길었던 주수. 스트릭 상세에서 최고 기록으로 보여 준다(Q-GROWTH-05)
 * @property lastJudgedWeekStart 가장 늦게 판정된 주의 시작 월요일. 판정이 없으면 null이다. 미달성 판정은 주가 끝난 뒤에만 나오므로
 * 이 값이 이번 주 월요일이면 이번 주 목표를 채운 것이다
 */
data class WorkoutStreak(
    val weeks: Int,
    val longestWeeks: Int,
    val lastJudgedWeekStart: LocalDate?,
)
