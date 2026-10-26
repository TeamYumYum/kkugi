package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

/**
 * [GrowthHomeScreen]이 그리는 불변 상태.
 *
 * @property content 불러온 꾸기와 스트릭 값. 처음 불러오기 전과 처음 불러오기에 실패했을 때는 null이다
 * @property hasError 마지막 불러오기가 실패했으면 true
 */
data class GrowthHomeUiState(
    val isLoading: Boolean = false,
    val content: GrowthHomeContent? = null,
    val hasError: Boolean = false,
)

/**
 * 성장 탭 본문에 그대로 그릴 값. 식단의 이번 주 칸은 월요일부터 일요일까지 7개다.
 * 운동은 서버가 운동한 요일과 횟수를 주지 않으므로 칸 없이 주수만 그린다(플랜 S15P31E101-148 D2).
 *
 * @property workoutAchievedThisWeek 이번 주 운동 목표를 이미 채웠는지. 채운 즉시 [workoutStreakWeeks]에 이번 주가 들어 있다(REQ-GROWTH-13)
 */
data class GrowthHomeContent(
    val dietStreakDays: Int,
    val dietWeek: List<WeekDayCell>,
    val workoutStreakWeeks: Int,
    val workoutAchievedThisWeek: Boolean,
)

/** 이번 주 칸 하나. [isToday]이면 요일 이름 대신 "오늘"을 쓴다. */
data class WeekDayCell(
    val dayOfWeek: DayOfWeek,
    val isToday: Boolean,
    val mark: DayMark,
)

/** 이번 주 칸의 표시. */
enum class DayMark {
    /** 하루 목표를 달성한 날 */
    DONE,

    /** 하루 목표를 달성하지 못한 날 */
    MISSED,

    /** 아직 채우지 않은 오늘. 판정이 자정에 나므로 오늘은 항상 이 표시다 */
    IN_PROGRESS,

    /** 앞으로 올 날, 판정이 없는 날 */
    EMPTY,
}

/**
 * 서버 값을 성장 탭이 그릴 값으로 바꾼다. 이번 주는 [GrowthSummary.today]가 속한 주(월요일 시작, Q-GROWTH-09)이고,
 * 그 주 밖의 날짜는 무시한다. 꾸기를 받기 전([GrowthSummary.started]가 false)은 시작 직후와 같게 그린다(플랜 D3).
 * 이때 서버가 보관해 둔 이번 주 판정이 와도 칸을 채우지 않는다. "오늘 시작" 제목과 달성 칸이 함께 보여 헷갈리지 않게 하기 위해서다(리뷰 F1).
 *
 * 운동은 가장 늦게 판정된 주가 이번 주이면 이번 주 목표를 채운 것으로 본다. 미달성 판정은 주가 끝난 뒤에만 나오기 때문이다(플랜 S15P31E101-245 설계 결정 2).
 */
internal fun GrowthSummary.toContent(): GrowthHomeContent {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val dietWeek =
        DayOfWeek.entries.map { day ->
            val date = monday.plusDays(day.ordinal.toLong())
            val isToday = date == today
            val result = if (started) dietStreak.thisWeek[date] else null
            WeekDayCell(day, isToday = isToday, mark = dietMark(result, isToday))
        }
    return GrowthHomeContent(
        dietStreakDays = dietStreak.days,
        dietWeek = dietWeek,
        workoutStreakWeeks = workoutStreak.weeks,
        workoutAchievedThisWeek = started && workoutStreak.lastJudgedWeekStart == monday,
    )
}

private fun dietMark(
    result: DayResult?,
    isToday: Boolean,
): DayMark =
    when {
        isToday -> DayMark.IN_PROGRESS
        result == DayResult.ACHIEVED -> DayMark.DONE
        result == DayResult.MISSED -> DayMark.MISSED
        else -> DayMark.EMPTY
    }
