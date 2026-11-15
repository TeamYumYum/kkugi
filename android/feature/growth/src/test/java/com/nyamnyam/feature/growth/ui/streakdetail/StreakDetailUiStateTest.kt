package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthPath
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.growthhome.StreakMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StreakDetailUiStateTest {
    @Test
    fun `PR과_첫_기록은_스트릭_상세에_섞이지_않는다`() {
        val badges =
            listOf(
                GrowthBadge("D3", "식단 3일", "조건", "DIET", "STREAK_DAYS", 3, null),
                GrowthBadge("W1", "운동 1주", "조건", "WORKOUT", "STREAK_WEEKS", 1, null),
                GrowthBadge("PR1", "첫 PR", "조건", "WORKOUT", "PR_COUNT", 1, null),
                GrowthBadge("FIRST", "첫 운동", "조건", "WORKOUT", "FIRST_RECORD", 1, null),
            )
        val content = GrowthSamples.ongoing.copy(badges = badges).toDetailContent()
        assertEquals(listOf("D3"), content.dietMilestones.map { it.code })
        assertEquals(listOf("W1"), content.workoutMilestones.map { it.code })
    }

    private val today = LocalDate.of(2026, 11, 12)
    private val month = YearMonth.of(2026, 11)
    private val summary =
        GrowthSamples.ongoing.copy(
            today = today,
            path =
                GrowthPath(
                    LocalDate.of(2026, 10, 14),
                    today,
                    mapOf(
                        today.minusDays(4) to DayResult.ACHIEVED,
                        today.minusDays(3) to DayResult.ACHIEVED,
                        today.minusDays(1) to DayResult.MISSED,
                        today to DayResult.ACHIEVED,
                    ),
                ),
            workoutDates = setOf(today.minusDays(4), today.minusDays(2), today),
            weeklyGoalDates = setOf(today.minusDays(4)),
        )

    @Test
    fun t1MarksUsePathResultsAndWorkoutDates() {
        val days = summary.calendarDays(month).associateBy { it.date }
        assertEquals(
            listOf(StreakMark.BOTH, StreakMark.DIET, StreakMark.WORKOUT, StreakMark.NONE),
            (4L downTo 1L).map { days.getValue(today.minusDays(it)).mark },
        )
    }

    @Test
    fun t2WeeklyGoalUsesOnlyKnownGoalDates() {
        assertEquals(
            listOf(today.minusDays(4)),
            summary
                .calendarDays(month)
                .filter { it.weeklyGoal }
                .map { it.date },
        )
    }

    @Test
    fun t3OutsidePeriodAndFutureHideAllMarks() {
        val outside = LocalDate.of(2026, 10, 13)
        val future = today.plusDays(1)
        val dirty =
            summary.copy(
                path = summary.path.copy(days = summary.path.days + (outside to DayResult.ACHIEVED) + (future to DayResult.ACHIEVED)),
                workoutDates = summary.workoutDates + outside + future,
                weeklyGoalDates = summary.weeklyGoalDates + outside + future,
            )
        listOf(outside, future).forEach { date ->
            val cell = dirty.calendarDays(YearMonth.from(date)).single { it.date == date }
            assertTrue(cell.isDimmed)
            assertEquals(StreakMark.NONE, cell.mark)
            assertFalse(cell.weeklyGoal)
        }
        assertEquals(
            "예정",
            dirty
                .calendarDays(YearMonth.from(future))
                .single { it.date == future }
                .dietDescription,
        )
    }

    @Test
    fun t4TodayKeepsWorkoutButIgnoresDietJudgment() {
        val cell = summary.calendarDays(month).single { it.date == today }
        assertTrue(cell.isToday)
        assertFalse(cell.isDimmed)
        assertEquals(StreakMark.WORKOUT, cell.mark)
        assertEquals("판정 전", cell.dietDescription)
    }

    @Test
    fun t5NovemberFillsMondayBasedRowsWithAdjacentMonthDays() {
        val cells = summary.calendarDays(month)
        // 2026년 11월 1일은 일요일이라 첫 줄 앞 여섯 칸은 10월 26~31일이다(S15P31E101-675)
        assertEquals((26..31).map { LocalDate.of(2026, 10, it) }, cells.take(6).map { it.date })
        assertTrue(cells.take(6).none { it.inMonth })
        assertEquals(month.atDay(1), cells[6].date)
        assertEquals(30, cells.count { it.inMonth })
        // 마지막 줄은 11월 30일(월) 뒤로 12월 1~6일이 채운다
        assertEquals((1..6).map { LocalDate.of(2026, 12, it) }, cells.takeLast(6).map { it.date })
        assertEquals(0, cells.size % 7)
    }

    @Test
    fun t6MonthRangeIsTwelveMonthsBackAndStopsAtCurrentMonth() {
        // 서버 기간(최근 30일)과 관계없이 12개월 전까지 볼 수 있고, 미래 달은 막는다(S15P31E101-686·704)
        val content = summary.toDetailContent()
        assertEquals(YearMonth.of(2025, 11), content.firstMonth)
        assertEquals(month, content.currentMonth)
        assertEquals(month, content.lastMonth)
    }

    @Test
    fun t8MonthsOutsideServerPeriodShowOnlyDimmedDays() {
        val past = YearMonth.of(2026, 3)
        val future = YearMonth.of(2027, 2)
        listOf(past, future).forEach { m ->
            assertTrue(summary.calendarDays(m).all { it.isDimmed && it.mark == StreakMark.NONE && !it.weeklyGoal })
        }
    }

    @Test
    fun t7NotStartedShowsZeroRecords() {
        val stopped = summary.copy(started = false)
        val content = stopped.toDetailContent()
        assertEquals(month, content.currentMonth)
        assertEquals(listOf(0, 0, 0, 0), listOf(content.dietCurrent, content.dietBest, content.workoutCurrent, content.workoutBest))
        assertTrue(stopped.calendarDays(month).all { it.mark == StreakMark.NONE && !it.weeklyGoal && it.isDimmed })
    }
}
