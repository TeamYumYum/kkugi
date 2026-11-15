package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.toItems
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeTexts
import com.nyamnyam.feature.growth.ui.growthhome.StreakMark
import java.time.LocalDate
import java.time.YearMonth

data class StreakDetailUiState(
    val isLoading: Boolean = true,
    val content: StreakDetailContent? = null,
    val hasError: Boolean = false,
)

data class StreakDetailContent(
    val dietCurrent: Int,
    val dietBest: Int,
    val workoutCurrent: Int,
    val workoutBest: Int,
    val summary: GrowthSummary,
    val dietMilestones: List<BadgeItem> = emptyList(),
    val workoutMilestones: List<BadgeItem> = emptyList(),
)

/**
 * 달력 한 칸. 기간 밖 날짜는 판정을 추측하지 않는다.
 * [inMonth]가 false면 첫 줄·마지막 줄을 채우는 이전·다음 달 날짜다(S15P31E101-675). 화면은 흐리게 그린다.
 */
data class StreakCalendarDay(
    val date: LocalDate,
    val mark: StreakMark,
    val dietDescription: String,
    val workedOut: Boolean,
    val weeklyGoal: Boolean,
    val isToday: Boolean,
    val isDimmed: Boolean,
    val inMonth: Boolean = true,
) {
    val description: String
        get() =
            "${date.monthValue}월 ${date.dayOfMonth}일 ${GrowthHomeTexts.dayShortName(date.dayOfWeek)}, " +
                dietDescription + ", " + (if (workedOut) "운동 기록" else "운동 기록 없음") +
                (if (weeklyGoal) ", 주간 목표 채운 날" else "") + (if (isToday) ", 오늘" else "")
}

internal val StreakDetailContent.currentMonth: YearMonth get() = YearMonth.from(summary.today)

/**
 * 달력을 넘길 수 있는 범위. 이번 달 기준 뒤로 [CALENDAR_MONTH_RANGE]개월까지, 앞으로는 이번 달까지다(S15P31E101-686·704).
 * 미래 달에는 기록이 없으므로 식사 달력처럼 이번 달을 넘기지 않는다.
 * 서버는 최근 30일만 판정해 주므로 그 밖의 날은 기록 표시 없이 흐린 빈칸으로 보인다. 서버 기간은 늘리지 않는다.
 */
internal val StreakDetailContent.firstMonth: YearMonth get() = currentMonth.minusMonths(CALENDAR_MONTH_RANGE)
internal val StreakDetailContent.lastMonth: YearMonth get() = currentMonth

internal const val CALENDAR_MONTH_RANGE = 12L

/**
 * 월요일부터 일요일까지 7칸씩 채운 달력. 첫 줄과 마지막 줄의 빈자리는 이전·다음 달 날짜로 채운다(S15P31E101-675).
 * 서버가 알려 준 기간만 표시한다. 오늘은 식단 판정 대신 운동 기록만 표시한다.
 */
internal fun GrowthSummary.calendarDays(month: YearMonth): List<StreakCalendarDay> {
    val first = month.atDay(1)
    val leading = first.dayOfWeek.value - 1
    val trailing = (7 - (leading + month.lengthOfMonth()) % 7) % 7
    val start = first.minusDays(leading.toLong())
    return List(leading + month.lengthOfMonth() + trailing) { offset ->
        val date = start.plusDays(offset.toLong())
        calendarDay(date, inMonth = YearMonth.from(date) == month)
    }
}

private fun GrowthSummary.calendarDay(
    date: LocalDate,
    inMonth: Boolean,
): StreakCalendarDay {
    val known = started && path.from?.let { date >= it && date <= today } == true
    val result = if (known && date < today) path.days[date] else null
    val workout = known && date in workoutDates
    return StreakCalendarDay(
        date = date,
        mark = StreakMark.of(result == DayResult.ACHIEVED, workout),
        dietDescription =
            when {
                date > today -> "예정"
                date == today -> "판정 전"
                result == DayResult.ACHIEVED -> "식단 달성"
                result == DayResult.MISSED -> "식단 미달성"
                else -> "식단 판정 없음"
            },
        workedOut = workout,
        weeklyGoal = known && date in weeklyGoalDates,
        isToday = date == today,
        isDimmed = !known,
        inMonth = inMonth,
    )
}

internal fun GrowthSummary.toDetailContent(): StreakDetailContent {
    val dietDays = if (started) dietStreak.days else 0
    val workoutWeeks = if (started) workoutStreak.weeks else 0
    return StreakDetailContent(
        dietMilestones = badges.filter { it.isDietStreak }.toItems(dietDays, workoutWeeks),
        workoutMilestones = badges.filter { it.isWorkoutStreak }.toItems(dietDays, workoutWeeks),
        dietCurrent = if (started) dietStreak.days else 0,
        dietBest = if (started) dietStreak.longestDays else 0,
        workoutCurrent = if (started) workoutStreak.weeks else 0,
        workoutBest = if (started) workoutStreak.longestWeeks else 0,
        summary = this,
    )
}
