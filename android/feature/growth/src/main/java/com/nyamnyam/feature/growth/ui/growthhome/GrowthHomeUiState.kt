package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import java.time.DayOfWeek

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
 * 성장 탭 본문에 그대로 그릴 값. 이번 주 칸은 월요일부터 일요일까지 7개다.
 *
 * @property workoutGoal 주간 운동 목표 횟수
 * @property workoutDoneThisWeek 이번 주에 목표 횟수로 인정된 운동 횟수
 */
data class GrowthHomeContent(
    val nickname: String,
    val dietStreakDays: Int,
    val dietWeek: List<WeekDayCell>,
    val workoutStreakWeeks: Int,
    val workoutWeek: List<WeekDayCell>,
    val workoutGoal: Int,
    val workoutDoneThisWeek: Int,
)

/** 이번 주 칸 하나. [isToday]이면 요일 이름 대신 "오늘"을 쓴다. */
data class WeekDayCell(
    val dayOfWeek: DayOfWeek,
    val isToday: Boolean,
    val mark: DayMark,
)

/** 이번 주 칸의 표시. */
enum class DayMark {
    /** 식단은 하루 목표를 달성한 날, 운동은 운동한 날 */
    DONE,

    /** 하루 목표를 달성하지 못한 날. 식단 칸에만 쓴다 */
    MISSED,

    /** 아직 채우지 않은 오늘. 식단은 판정이 자정에 나므로 오늘은 항상 이 표시다 */
    IN_PROGRESS,

    /** 앞으로 올 날, 판정이 없는 날, 운동하지 않은 날 */
    EMPTY,
}

/** 서버(지금은 목데이터) 값을 성장 탭이 그릴 값으로 바꾼다. */
internal fun GrowthSummary.toContent(): GrowthHomeContent =
    GrowthHomeContent(
        nickname = nickname,
        dietStreakDays = dietStreak.days,
        dietWeek = week(today) { day -> dietMark(dietStreak.thisWeek[day], isToday = day == today) },
        workoutStreakWeeks = workoutStreak.weeks,
        workoutWeek = week(today) { day -> workoutMark(day in workoutStreak.workoutDays, isToday = day == today) },
        workoutGoal = workoutStreak.weeklyGoal,
        workoutDoneThisWeek = workoutStreak.doneThisWeek,
    )

private fun week(
    today: DayOfWeek,
    markOf: (DayOfWeek) -> DayMark,
): List<WeekDayCell> = DayOfWeek.entries.map { day -> WeekDayCell(day, isToday = day == today, mark = markOf(day)) }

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

private fun workoutMark(
    workedOut: Boolean,
    isToday: Boolean,
): DayMark =
    when {
        workedOut -> DayMark.DONE
        isToday -> DayMark.IN_PROGRESS
        else -> DayMark.EMPTY
    }
