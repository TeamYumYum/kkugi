package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 플랜 S15P31E101-148 T1~T4. 서버가 날짜로 준 이번 주 판정을 요일 칸으로 바꾸는 규칙(Q-GROWTH-09: 한 주는 월요일 시작).
 * 플랜 S15P31E101-245 T3~T7. 가장 늦게 판정된 운동 주로 이번 주 운동 달성을 정하는 규칙(REQ-GROWTH-13).
 * 날짜는 2026년이고 10/19가 월요일이다.
 */
class GrowthHomeContentTest {
    private fun d(day: Int): LocalDate = LocalDate.of(2026, 10, day)

    private fun summary(
        today: LocalDate,
        thisWeek: Map<LocalDate, DayResult> = emptyMap(),
        started: Boolean = true,
        lastJudgedWeekStart: LocalDate? = null,
    ) = GrowthSummary(
        started = started,
        today = today,
        dietStreak = DietStreak(days = 0, longestDays = 0, thisWeek = thisWeek),
        workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 0, lastJudgedWeekStart = lastJudgedWeekStart),
    )

    @Test
    fun mapsJudgedDatesToThisWeekDayCells() {
        val content = summary(today = d(21), thisWeek = mapOf(d(19) to DayResult.ACHIEVED, d(20) to DayResult.MISSED)).toContent()

        assertEquals(DayOfWeek.entries, content.dietWeek.map { it.dayOfWeek })
        assertEquals(
            listOf(DayMark.DONE, DayMark.MISSED, DayMark.IN_PROGRESS, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY),
            content.dietWeek.map { it.mark },
        )
        assertEquals(listOf(DayOfWeek.WEDNESDAY), content.dietWeek.filter { it.isToday }.map { it.dayOfWeek })
    }

    @Test
    fun ignoresDatesOutsideThisWeek() {
        // 10/18은 지난주 일요일이다. 일요일 칸에 들어가면 안 된다
        val content = summary(today = d(21), thisWeek = mapOf(d(18) to DayResult.MISSED, d(19) to DayResult.ACHIEVED)).toContent()

        assertEquals(
            listOf(DayMark.DONE, DayMark.EMPTY, DayMark.IN_PROGRESS, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY),
            content.dietWeek.map { it.mark },
        )
    }

    @Test
    fun onMondayOnlyTodayIsInProgress() {
        val content = summary(today = d(19), thisWeek = emptyMap()).toContent()

        assertEquals(
            listOf(DayMark.IN_PROGRESS, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY),
            content.dietWeek.map { it.mark },
        )
        assertEquals(listOf(DayOfWeek.MONDAY), content.dietWeek.filter { it.isToday }.map { it.dayOfWeek })
    }

    @Test
    fun notStartedLooksLikeJustStarted() {
        // 플랜 D3. 꾸기를 받기 전(started=false)은 따로 그리지 않고 시작 직후 화면과 같다
        assertEquals(GrowthSamples.justStarted.toContent(), GrowthSamples.notStarted.toContent())

        val content = GrowthSamples.notStarted.toContent()
        assertEquals(0, content.dietStreakDays)
        assertEquals(0, content.workoutStreakWeeks)
        assertEquals(listOf(DayOfWeek.WEDNESDAY), content.dietWeek.filter { it.mark == DayMark.IN_PROGRESS }.map { it.dayOfWeek })
    }

    @Test
    fun notStartedIgnoresStoredJudgmentsThisWeek() {
        // 리뷰 F1. 서버는 꾸기를 받기 전에도 보관해 둔 이번 주 판정을 보낸다. 칸을 채우지 않고 시작 직후와 같게 그린다
        val content =
            summary(
                today = d(21),
                thisWeek = mapOf(d(19) to DayResult.ACHIEVED, d(20) to DayResult.MISSED),
                started = false,
            ).toContent()

        assertEquals(
            listOf(DayMark.EMPTY, DayMark.EMPTY, DayMark.IN_PROGRESS, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY),
            content.dietWeek.map { it.mark },
        )
    }

    @Test
    fun workoutAchievedWhenThisWeekIsJudged() {
        // 플랜 S15P31E101-245 T3. 미달성 판정은 주가 끝난 뒤에만 나오므로 이번 주 판정은 달성이다
        assertTrue(summary(today = d(21), lastJudgedWeekStart = d(19)).toContent().workoutAchievedThisWeek)
    }

    @Test
    fun workoutNotAchievedWhenLastJudgedWeekIsPast() {
        // T4. 지난주(10/12 주) 판정만 있으면 이번 주는 아직 채우지 않았다
        assertFalse(summary(today = d(21), lastJudgedWeekStart = d(12)).toContent().workoutAchievedThisWeek)
    }

    @Test
    fun workoutNotAchievedWithoutJudgment() {
        // T5
        assertFalse(summary(today = d(21), lastJudgedWeekStart = null).toContent().workoutAchievedThisWeek)
    }

    @Test
    fun workoutAchievedOnSundayOfSameWeek() {
        // T6. 10/25는 10/19 주의 일요일이다. 주가 끝날 때까지 달성으로 보인다
        assertTrue(summary(today = d(25), lastJudgedWeekStart = d(19)).toContent().workoutAchievedThisWeek)
    }

    @Test
    fun notStartedIsNeverAchieved() {
        // T7. 꾸기를 받기 전은 시작 직후와 같게 그린다(플랜 S15P31E101-148 D3)
        assertFalse(summary(today = d(21), started = false, lastJudgedWeekStart = d(19)).toContent().workoutAchievedThisWeek)
    }
}
