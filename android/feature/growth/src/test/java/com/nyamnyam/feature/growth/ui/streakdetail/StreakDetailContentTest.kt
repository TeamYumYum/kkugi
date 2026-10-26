package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StreakDetailContentTest {
    @Test
    fun weekSeparatesResultsAndUnjudgedDays() {
        val today = LocalDate.of(2026, 10, 22)
        val summary =
            GrowthSamples.ongoing.copy(
                today = today,
                dietStreak =
                    DietStreak(
                        days = 0,
                        longestDays = 12,
                        thisWeek =
                            mapOf(
                                today.minusDays(3) to DayResult.ACHIEVED,
                                today.minusDays(1) to DayResult.MISSED,
                                today.minusDays(8) to DayResult.ACHIEVED,
                                today to DayResult.ACHIEVED,
                                today.plusDays(1) to DayResult.ACHIEVED,
                            ),
                    ),
            )
        val content = summary.toDetailContent()

        assertEquals(
            listOf(
                StreakDayStatus.ACHIEVED,
                StreakDayStatus.UNJUDGED,
                StreakDayStatus.MISSED,
                StreakDayStatus.TODAY,
                StreakDayStatus.FUTURE,
                StreakDayStatus.FUTURE,
                StreakDayStatus.FUTURE,
            ),
            content.week.map { it.status },
        )
        assertEquals((0L..6L).map { today.minusDays(3).plusDays(it) }, content.week.map { it.date })
    }

    @Test
    fun notStartedHidesStoredResults() {
        val content = GrowthSamples.ongoing.copy(started = false).toDetailContent()

        assertEquals(0, content.dietCurrent)
        assertEquals(0, content.dietBest)
        assertEquals(0, content.workoutCurrent)
        assertEquals(0, content.workoutBest)
        assertEquals(StreakDayStatus.UNJUDGED, content.week.first().status)
    }

    @Test
    fun weekCrossesYearBoundary() {
        val content =
            GrowthSamples.ongoing
                .copy(
                    today = LocalDate.of(2027, 1, 1),
                    dietStreak = DietStreak(0, 0, emptyMap()),
                    workoutStreak = WorkoutStreak(0, 0, null),
                ).toDetailContent()

        assertEquals(LocalDate.of(2026, 12, 28), content.week.first().date)
        assertEquals(LocalDate.of(2027, 1, 3), content.week.last().date)
        assertEquals(StreakDayStatus.TODAY, content.week[4].status)
    }
}
