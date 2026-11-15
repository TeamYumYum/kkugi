package com.nyamnyam.feature.workout.ui.recordlist

import com.nyamnyam.feature.workout.data.model.GoalHistoryWeek
import com.nyamnyam.feature.workout.data.model.GoalProgress
import com.nyamnyam.feature.workout.data.model.GoalWeek
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

/** 플랜 S15P31E101-644 T1-T4. 오늘은 2026-10-28(수, 한국)이다 */
class RecordWeeksTest {
    private val today = LocalDate.parse("2026-10-28")

    /** T1. 일요일 밤과 월요일 새벽은 한국 날짜로 서로 다른 주다(UTC로는 같은 날이어도) */
    @Test
    fun groupsByKoreanWeekMondayToSunday() {
        val sunday = record("sun", "2026-10-25T23:30:00+09:00")
        val monday = record("mon", "2026-10-26T00:10:00+09:00")

        val weeks = listOf(monday, sunday).groupByWeek(today, emptyMap())

        assertEquals(listOf(LocalDate.parse("2026-10-26"), LocalDate.parse("2026-10-19")), weeks.map { it.weekStartDate })
        assertEquals(listOf("mon"), weeks[0].records.map { it.clientId })
        assertEquals(listOf("sun"), weeks[1].records.map { it.clientId })
        assertEquals(LocalDate.parse("2026-11-01"), weeks[0].weekEndDate)
    }

    /** T2. 이번 주 0, 지난주 1, 3주 전 3이고 기록이 없는 주는 만들지 않는다. 범위 글은 달이 같으면 끝 달을 줄인다 */
    @Test
    fun labelsThisWeekLastWeekAndWeeksAgo() {
        val weeks =
            listOf(
                record("now", "2026-10-27T19:54:00+09:00"),
                record("last", "2026-10-21T19:00:00+09:00"),
                record("ago", "2026-10-06T19:00:00+09:00"),
            ).groupByWeek(today, emptyMap())

        assertEquals(listOf(0, 1, 3), weeks.map { it.weeksAgo })
        assertEquals("10월 26일 ~ 11월 1일", recordWeekRange(weeks[0].weekStartDate, weeks[0].weekEndDate))
        assertEquals("10월 19일 ~ 25일", recordWeekRange(weeks[1].weekStartDate, weeks[1].weekEndDate))
    }

    /**
     * T3(리뷰 R1 F1로 바뀜). 횟수는 목록의 그 주 기록 수다. 달성은 서버 판정만 따라, 기록 수가 목표 이상이어도
     * 판정이 미달성이면 달성이 아니다. 목표를 모르면 null이고 달성이 아니다
     */
    @Test
    fun countsSessionsAndUsesTargetOrNull() {
        val weeks =
            listOf(
                record("a", "2026-10-23T19:00:00+09:00"),
                record("b", "2026-10-21T19:00:00+09:00"),
                record("c", "2026-10-19T19:00:00+09:00"),
                record("d", "2026-10-16T19:00:00+09:00"),
            ).groupByWeek(today, mapOf(LocalDate.parse("2026-10-19") to RecordWeekGoal(3, achieved = false)))

        assertEquals(3, weeks[0].count)
        assertEquals(3, weeks[0].target)
        assertFalse(weeks[0].achieved)
        val judged = weeks[0].copy(goal = RecordWeekGoal(3, achieved = true))
        assertTrue(judged.achieved)
        assertEquals(listOf("a", "b", "c"), weeks[0].records.map { it.clientId })
        assertNull(weeks[1].target)
        assertFalse(weeks[1].achieved)
    }

    /** T4. 이번 주 목표와 판정은 목표 조회가, 지난 주 목표와 판정은 판정 이력이 정한다. 목표도 판정도 없는 주는 넣지 않는다 */
    @Test
    fun currentWeekTargetComesFromGoal() {
        val history =
            WeeklyGoalHistory(
                today,
                listOf(
                    GoalHistoryWeek(LocalDate.parse("2026-10-12"), achieved = null, targetCount = null),
                    GoalHistoryWeek(LocalDate.parse("2026-10-19"), achieved = false, targetCount = 3),
                    GoalHistoryWeek(LocalDate.parse("2026-10-26"), achieved = null, targetCount = null),
                ),
            )
        val goal = WeeklyGoal(true, GoalWeek(LocalDate.parse("2026-10-26"), 4, false), null, GoalProgress(4, achieved = true))

        assertEquals(
            mapOf(
                LocalDate.parse("2026-10-19") to RecordWeekGoal(3, achieved = false),
                LocalDate.parse("2026-10-26") to RecordWeekGoal(4, achieved = true, counted = 4),
            ),
            recordGoals(history, goal),
        )
        assertEquals(mapOf(LocalDate.parse("2026-10-19") to RecordWeekGoal(3, false)), recordGoals(history, null))
        assertEquals(emptyMap<LocalDate, RecordWeekGoal>(), recordGoals(null, null))
    }

    private fun record(
        id: String,
        endedAt: String,
    ): WorkoutRecordSummary {
        val end: Instant = OffsetDateTime.parse(endedAt).toInstant()
        return WorkoutRecordSummary(id, null, "푸시 데이", end.minusSeconds(3000), end, WorkoutSessionState.SAVED)
    }
}
