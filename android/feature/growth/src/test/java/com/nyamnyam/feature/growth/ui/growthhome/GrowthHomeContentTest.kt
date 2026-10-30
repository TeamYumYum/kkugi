package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthPath
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 플랜 S15P31E101-253 T6~T10. 지금 받는 값으로 블럭 길을 만드는 규칙(설계 결정 8·9).
 * 플랜 S15P31E101-245 T3~T7. 가장 늦게 판정된 운동 주로 이번 주 운동 달성을 정하는 규칙(REQ-GROWTH-13).
 * 날짜는 2026년이고 10/19가 월요일이다.
 */
class GrowthHomeContentTest {
    @Test
    fun existingSummaryDoesNotInventWorkoutDates() {
        assertTrue(GrowthSamples.workoutAchievedThisWeek.toContent().workoutAchievedThisWeek)
        assertTrue(
            GrowthSamples.workoutAchievedThisWeek
                .toContent()
                .path
                .all { it.workout == WorkoutBlockMark.NONE },
        )
    }

    private fun d(day: Int): LocalDate = LocalDate.of(2026, 10, day)

    private fun summary(
        today: LocalDate,
        run: Int = 0,
        thisWeek: Map<LocalDate, DayResult> = emptyMap(),
        judged: Map<LocalDate, DayResult> = achievedRun(today, run),
        started: Boolean = true,
        startedOn: LocalDate? = LocalDate.of(2026, 9, 28),
        lastJudgedWeekStart: LocalDate? = null,
    ) = GrowthSummary(
        started = started,
        startedOn = startedOn,
        today = today,
        dietStreak = DietStreak(days = run, longestDays = run, thisWeek = thisWeek),
        workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 0, lastJudgedWeekStart = lastJudgedWeekStart),
        path =
            GrowthPath(
                from = judged.keys.minOrNull(),
                to = today,
                days = judged,
            ),
    )

    /** 서버가 오늘 직전 [run]일을 달성으로 판정해 둔 상태. 길의 판정은 이 값만 쓴다(S15P31E101-300 설계 결정 3) */
    private fun achievedRun(
        today: LocalDate,
        run: Int,
    ): Map<LocalDate, DayResult> = (1..run).associate { back -> today.minusDays(back.toLong()) to DayResult.ACHIEVED }

    private fun kinds(content: GrowthHomeContent) = content.path.map { it.date to it.kind }

    @Test
    fun pathUsesServerJudgments() {
        // T6. 연속 2일(화·수)이면 월요일은 연속 시작 하루 전이고, 서버 판정대로 못 지킨 날이다
        val content =
            summary(
                today = d(22),
                run = 2,
                thisWeek = mapOf(d(19) to DayResult.MISSED, d(20) to DayResult.ACHIEVED, d(21) to DayResult.ACHIEVED),
                judged = mapOf(d(19) to DayResult.MISSED, d(20) to DayResult.ACHIEVED, d(21) to DayResult.ACHIEVED),
            ).toContent()

        assertEquals(
            listOf(d(19) to BlockKind.MISSED, d(20) to BlockKind.DONE, d(21) to BlockKind.DONE, d(22) to BlockKind.TODAY),
            kinds(content),
        )
        assertFalse(content.pathStartsAtBeginning)
    }

    @Test
    fun longRunReachesBeforeMonday() {
        // T7. 연속 7일이면 지난주까지 이어진다. 연속 시작 하루 전(10/13)은 판정 결과를 몰라 단정하지 않는다
        val content =
            summary(
                today = d(21),
                run = 7,
                thisWeek = mapOf(d(19) to DayResult.ACHIEVED, d(20) to DayResult.ACHIEVED),
                startedOn = LocalDate.of(2026, 9, 1),
            ).toContent()

        assertEquals(d(13) to BlockKind.UNKNOWN, kinds(content).first())
        assertEquals(
            List(7) { BlockKind.DONE },
            content.path
                .drop(1)
                .dropLast(1)
                .map { it.kind },
        )
        assertEquals(d(21) to BlockKind.TODAY, kinds(content).last())
    }

    @Test
    fun pathStartsAtStartedOn() {
        // T8. 성장 시작일보다 앞으로 가지 않고, 시작일에서 시작하면 시작 깃발을 둔다
        val content = summary(today = d(21), run = 1, startedOn = d(20)).toContent()

        assertEquals(listOf(d(20) to BlockKind.DONE, d(21) to BlockKind.TODAY), kinds(content))
        assertTrue(content.pathStartsAtBeginning)
    }

    @Test
    fun veryLongRunShowsRecent30Days() {
        // T9. 연속이 아주 길면 최근 30일만 그린다
        val content = summary(today = d(21), run = 100, startedOn = LocalDate.of(2026, 1, 1)).toContent()

        assertEquals(MAX_PATH_DAYS + 1, content.path.size)
        assertEquals(List(MAX_PATH_DAYS) { BlockKind.DONE }, content.path.dropLast(1).map { it.kind })
        assertFalse(content.pathStartsAtBeginning)
    }

    @Test
    fun notStartedShowsOnlyToday() {
        // T10. 꾸기를 받기 전에는 보관된 판정이 와도 오늘 블럭 하나만 그린다(S15P31E101-148 리뷰 F1)
        val content =
            summary(
                today = d(21),
                thisWeek = mapOf(d(19) to DayResult.ACHIEVED, d(20) to DayResult.MISSED),
                judged = mapOf(d(19) to DayResult.ACHIEVED, d(20) to DayResult.MISSED),
                started = false,
                startedOn = null,
            ).toContent()

        assertEquals(listOf(d(21) to BlockKind.TODAY), kinds(content))
        assertTrue(content.pathStartsAtBeginning)
    }

    @Test
    fun notStartedLooksLikeJustStarted() {
        // 플랜 S15P31E101-148 D3. 꾸기를 받기 전(started=false)은 따로 그리지 않고 시작 직후 화면과 같다
        assertEquals(GrowthSamples.justStarted.toContent(), GrowthSamples.notStarted.toContent())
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
        assertFalse(
            summary(today = d(21), started = false, startedOn = null, lastJudgedWeekStart = d(19)).toContent().workoutAchievedThisWeek,
        )
    }

    /**
     * S15P31E101-300. 연속 일수가 길어도 서버 판정이 없는 날은 달성으로 단정하지 않는다.
     * 판정을 서버가 지우거나 정정했을 때 화면이 옛 추측을 유지하지 않게 하는 경계다.
     */
    @Test
    fun runWithoutServerJudgmentStaysUnknown() {
        val content = summary(today = d(22), run = 3, judged = mapOf(d(21) to DayResult.ACHIEVED)).toContent()

        assertEquals(
            listOf(
                d(18) to BlockKind.UNKNOWN,
                d(19) to BlockKind.UNKNOWN,
                d(20) to BlockKind.UNKNOWN,
                d(21) to BlockKind.DONE,
                d(22) to BlockKind.TODAY,
            ),
            kinds(content),
        )
    }

    // 플랜 S15P31E101-260 T20. 최고 기록을 화면 값에 실어 보낸다. 새 소식 판단과 뱃지 계산이 쓴다(설계 결정 5·7)
    @Test
    fun contentCarriesDietLongestDays() {
        assertEquals(7, GrowthSamples.ongoing.toContent().dietLongestDays)
        // 스트릭이 끊겨 1일이어도 최고 기록은 줄지 않는다(모델 문서 규칙 4)
        assertEquals(5, GrowthSamples.afterMiss.toContent().dietLongestDays)
        // 꾸기를 받기 전에도 값이 빠지지 않는다
        assertEquals(0, GrowthSamples.notStarted.toContent().dietLongestDays)
    }
}
