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
    // 서버가 날짜를 주지 않으면 주간 달성 응답만 보고 운동한 날을 만들어 내지 않는다
    @Test
    fun existingSummaryDoesNotInventWorkoutDates() {
        assertTrue(GrowthSamples.workoutAchievedThisWeek.toContent().workoutAchievedThisWeek)
        assertTrue(
            GrowthSamples.workoutAchievedThisWeek
                .copy(workoutDates = emptySet(), weeklyGoalDates = emptySet())
                .toContent()
                .path
                .all { it.workout == WorkoutBlockMark.NONE },
        )
    }

    private fun marks(content: GrowthHomeContent) = content.path.map { it.date to it.workout }

    // T9. 운동을 기록한 날에만 덤벨이 붙는다
    @Test
    fun recordedDayGetsDumbbell() {
        val content = summary(today = d(22), run = 3, workoutDates = setOf(d(20))).toContent()

        // 길 기간은 스트릭과 무관하게 정해지므로(S15P31E101-441) 최근 닷새만 떼어 표시를 본다
        assertEquals(
            listOf(
                d(18) to WorkoutBlockMark.NONE,
                d(19) to WorkoutBlockMark.NONE,
                d(20) to WorkoutBlockMark.RECORDED,
                d(21) to WorkoutBlockMark.NONE,
                d(22) to WorkoutBlockMark.NONE,
            ),
            marks(content).takeLast(5),
        )
        assertTrue(content.path.none { it.date < d(20) && it.workout != WorkoutBlockMark.NONE })
    }

    // T10. 목표를 채운 날만 황금이고, 같은 주의 다른 운동일은 일반 덤벨로 남는다
    @Test
    fun weeklyGoalDayIsGold() {
        val content =
            summary(
                today = d(22),
                run = 3,
                workoutDates = setOf(d(19), d(21)),
                weeklyGoalDates = setOf(d(21)),
            ).toContent()

        assertEquals(WorkoutBlockMark.RECORDED, content.path.first { it.date == d(19) }.workout)
        assertEquals(WorkoutBlockMark.WEEKLY_GOAL, content.path.first { it.date == d(21) }.workout)
    }

    // T11. 식단 판정과 운동 표시는 서로 독립이다(요구사항 growth 3.2)
    @Test
    fun workoutMarkIsIndependentOfDietJudgment() {
        val content =
            summary(
                today = d(22),
                run = 1,
                judged = mapOf(d(20) to DayResult.MISSED, d(21) to DayResult.ACHIEVED),
                workoutDates = setOf(d(20)),
            ).toContent()

        val missedDay = content.path.first { it.date == d(20) }
        assertEquals(BlockKind.MISSED, missedDay.kind)
        assertEquals(WorkoutBlockMark.RECORDED, missedDay.workout)
    }

    // T12. 길 기간 밖 날짜는 블럭을 만들지 않는다
    @Test
    fun datesOutsidePathAreDropped() {
        val content = summary(today = d(21), run = 1, startedOn = d(20), workoutDates = setOf(d(5))).toContent()

        assertEquals(listOf(d(20), d(21)), content.path.map { it.date })
        assertTrue(content.path.all { it.workout == WorkoutBlockMark.NONE })
    }

    // T13. 꾸기를 받기 전에는 오늘 블럭 하나뿐이고 운동 표시도 붙지 않는다
    @Test
    fun notStartedHasNoWorkoutMark() {
        val content =
            summary(
                today = d(21),
                workoutDates = setOf(d(21)),
                weeklyGoalDates = setOf(d(21)),
                started = false,
                startedOn = null,
            ).toContent()

        assertEquals(listOf(d(21) to WorkoutBlockMark.NONE), marks(content))
    }

    // T14. 오늘 운동했으면 오늘 블럭에도 덤벨이 붙는다. 서버가 주는 길 기간이 오늘까지이기 때문이다(리뷰 F1)
    @Test
    fun todayGetsDumbbell() {
        val content = summary(today = d(22), run = 2, workoutDates = setOf(d(22))).toContent()

        assertEquals(WorkoutBlockMark.RECORDED, content.path.last().workout)
        assertEquals(d(22), content.path.last().date)
        assertEquals(BlockKind.TODAY, content.path.last().kind)
    }

    // T15. 오늘 주간 목표를 채웠으면 오늘 블럭이 황금이다. 식단 판정 전이라는 것과 운동 기록은 무관하다(요구사항 growth 3.2)
    @Test
    fun todayCanBeGold() {
        val content =
            summary(
                today = d(22),
                run = 2,
                workoutDates = setOf(d(22)),
                weeklyGoalDates = setOf(d(22)),
            ).toContent()

        assertEquals(WorkoutBlockMark.WEEKLY_GOAL, content.path.last().workout)
        assertEquals(BlockKind.TODAY, content.path.last().kind)
    }

    private fun d(day: Int): LocalDate = LocalDate.of(2026, 10, day)

    /** [summary] 기본 성장 시작일. 10/22의 30일 전(9/22)보다 늦어 길의 첫날이 된다 */
    private val defaultStartedOn = LocalDate.of(2026, 9, 28)

    private fun summary(
        today: LocalDate,
        run: Int = 0,
        thisWeek: Map<LocalDate, DayResult> = emptyMap(),
        judged: Map<LocalDate, DayResult> = achievedRun(today, run),
        workoutDates: Set<LocalDate> = emptySet(),
        weeklyGoalDates: Set<LocalDate> = emptySet(),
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
        workoutDates = workoutDates,
        weeklyGoalDates = weeklyGoalDates,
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
            kinds(content).takeLast(4),
        )
        // 길이 30일 창 안의 성장 시작일에서 시작하므로 시작 깃발이 선다(S15P31E101-441). 창에 걸리는 경우는 veryLongRunShowsRecent30Days가 본다
        assertTrue(content.pathStartsAtBeginning)
    }

    @Test
    fun longRunReachesBeforeMonday() {
        // T7. 연속 7일은 지난주까지 이어진다. 연속 시작 하루 전(10/13)은 판정 결과를 몰라 단정하지 않는다
        val content =
            summary(
                today = d(21),
                run = 7,
                thisWeek = mapOf(d(19) to DayResult.ACHIEVED, d(20) to DayResult.ACHIEVED),
                startedOn = LocalDate.of(2026, 9, 1),
            ).toContent()

        assertEquals(
            List(7) { BlockKind.DONE },
            content.path.filter { it.date >= d(14) && it.date <= d(20) }.map { it.kind },
        )
        assertEquals(BlockKind.UNKNOWN, content.path.first { it.date == d(13) }.kind)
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

    // T1. 식단 스트릭이 끊겨도 길이 줄지 않는다. 걸어온 길을 그대로 둔다(S15P31E101-441)
    @Test
    fun brokenStreakKeepsPathLength() {
        val content = summary(today = d(22), run = 0, startedOn = defaultStartedOn).toContent()

        assertEquals(defaultStartedOn, content.path.first().date)
        assertEquals(d(22) to BlockKind.TODAY, kinds(content).last())
        assertEquals(25, content.path.size)
    }

    // T2. 길의 날짜는 스트릭 일수와 무관하다. 끊긴 날과 이어 가는 날의 길이 같다(S15P31E101-441 설계 결정 1)
    @Test
    fun pathLengthDoesNotDependOnStreak() {
        val broken = summary(today = d(22), run = 0, startedOn = defaultStartedOn).toContent()
        val running = summary(today = d(22), run = 7, startedOn = defaultStartedOn).toContent()

        assertEquals(broken.path.map { it.date }, running.path.map { it.date })
    }

    // T5. 연속이 딱 30일이어도 서버가 판정을 주지 않는 31일 전 블럭을 만들지 않는다(설계 모델 6.1)
    @Test
    fun exactly30DayRunStaysInServerRange() {
        val content = summary(today = d(21), run = MAX_PATH_DAYS, startedOn = LocalDate.of(2026, 1, 1)).toContent()

        assertEquals(d(21).minusDays(MAX_PATH_DAYS.toLong()), content.path.first().date)
        assertEquals(MAX_PATH_DAYS + 1, content.path.size)
    }

    // T6. 스트릭이 끊겨도 과거 운동 표시가 살아 있다. 식단 판정과 운동 기록은 독립이다(요구사항 growth 3.2)
    @Test
    fun workoutMarkSurvivesBrokenStreak() {
        val content =
            summary(
                today = d(22),
                run = 0,
                startedOn = defaultStartedOn,
                workoutDates = setOf(d(13), d(14)),
                weeklyGoalDates = setOf(d(14)),
            ).toContent()

        assertEquals(WorkoutBlockMark.RECORDED, content.path.first { it.date == d(13) }.workout)
        assertEquals(WorkoutBlockMark.WEEKLY_GOAL, content.path.first { it.date == d(14) }.workout)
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
            kinds(content).takeLast(5),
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

    @Test
    fun keepsWorkoutLongestWeeksForNews() {
        val sample = GrowthSamples.ongoing
        val summary = sample.copy(workoutStreak = sample.workoutStreak.copy(longestWeeks = 12))
        assertEquals(12, summary.toContent().workoutLongestWeeks)
        assertEquals(12, summary.copy(started = false).toContent().workoutLongestWeeks)
    }
}
