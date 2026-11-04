package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.toItems
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** 상세 화면에서 선택하는 스트릭. 선택은 Route가 회전·프로세스 복원에 보존한다. */
enum class StreakType(
    val label: String,
    val unit: String,
) {
    DIET("식단 · 일", "일"),
    WORKOUT("운동 · 주", "주"),
}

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
    val week: List<StreakDay>,
    val dietMilestones: List<BadgeItem> = emptyList(),
    val workoutMilestones: List<BadgeItem> = emptyList(),
)

data class StreakDay(
    val date: LocalDate,
    val status: StreakDayStatus,
)

enum class StreakDayStatus(
    val label: String,
) {
    ACHIEVED("달성"),
    MISSED("미달성"),
    UNJUDGED("기록 없음"),
    TODAY("판정 전"),
    FUTURE("예정"),
}

/** 판정이 없는 과거 날짜를 실패로 추측하지 않는다. 오늘과 미래의 판정도 표시하지 않는다. */
internal fun GrowthSummary.toDetailContent(): StreakDetailContent {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val dietDays = if (started) dietStreak.days else 0
    val workoutWeeks = if (started) workoutStreak.weeks else 0
    return StreakDetailContent(
        dietMilestones = badges.filter { it.isDietStreak }.toItems(dietDays, workoutWeeks),
        workoutMilestones = badges.filter { it.isWorkoutStreak }.toItems(dietDays, workoutWeeks),
        dietCurrent = if (started) dietStreak.days else 0,
        dietBest = if (started) dietStreak.longestDays else 0,
        workoutCurrent = if (started) workoutStreak.weeks else 0,
        workoutBest = if (started) workoutStreak.longestWeeks else 0,
        week =
            (0L..6L).map { offset ->
                val date = monday.plusDays(offset)
                val result = if (started) dietStreak.thisWeek[date] else null
                val status =
                    when {
                        date == today -> StreakDayStatus.TODAY
                        date.isAfter(today) -> StreakDayStatus.FUTURE
                        result == DayResult.ACHIEVED -> StreakDayStatus.ACHIEVED
                        result == DayResult.MISSED -> StreakDayStatus.MISSED
                        else -> StreakDayStatus.UNJUDGED
                    }
                StreakDay(date, status)
            },
    )
}
