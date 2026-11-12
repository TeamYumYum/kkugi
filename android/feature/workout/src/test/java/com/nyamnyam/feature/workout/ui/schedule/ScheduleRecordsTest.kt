package com.nyamnyam.feature.workout.ui.schedule

import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import com.nyamnyam.feature.workout.data.model.WorkoutRecordPage
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** 달력(W22b)에 기록을 더하는 규칙. 분홍 점은 그날 한 운동이고, 예정일과 다른 날 한 일정은 실제로 한 날에 보인다(REQ-WORKOUT-03) */
class ScheduleRecordsTest {
    private val d24 = LocalDate.of(2026, 10, 24)
    private val d26 = LocalDate.of(2026, 10, 26)

    // 한국 10월 26일 11시에 끝낸 기록
    private fun record(
        clientId: String,
        serverId: Long? = null,
        scheduledDate: LocalDate? = null,
    ) = DayRecord(
        clientId = clientId,
        serverId = serverId,
        routineName = "상체 A",
        startedAt = Instant.parse("2026-10-26T01:00:00Z"),
        endedAt = Instant.parse("2026-10-26T02:00:00Z"),
        exerciseCount = 3,
        date = d26,
        scheduledDate = scheduledDate,
    )

    /** 기록 Repository의 예정일(대소문자 무관)을 붙이고, 날짜는 종료 시각의 한국 날짜다 */
    @Test
    fun pageRecordsCarryScheduledDate() {
        val summary =
            WorkoutRecordSummary(
                "ABC",
                9,
                "상체 A",
                Instant.parse("2026-10-25T14:30:00Z"),
                Instant.parse("2026-10-25T15:10:00Z"),
                WorkoutSessionState.SAVED,
            )
        val page = WorkoutRecordPage(WorkoutRecordList(listOf(summary), ServerRecordStatus.LOADED), mapOf("abc" to d24))

        val record = page.dayRecords().single()
        assertEquals(d26, record.date)
        assertEquals(d24, record.scheduledDate)
    }

    @Test
    fun calendarShowsUnscheduledAndOffDateRecordsOnly() {
        val shown =
            listOf(
                record("free"),
                record("on-time", scheduledDate = d26),
                record("late", scheduledDate = d24),
                record("local-late"),
                record("local-unknown"),
                record("server-late", serverId = 77),
                record("server-on-time", serverId = 78),
            ).shownOnCalendar(
                localSchedules = mapOf("local-late" to d24, "local-unknown" to null),
                serverCompletions = mapOf(77L to d24, 78L to d26),
            )

        assertEquals(
            listOf("free" to null, "late" to d24, "local-late" to d24, "server-late" to d24),
            shown.map { it.clientId to it.scheduledDate },
        )
    }

    /** 다른 날 한 완료 일정은 예정일에 점이 없다. 실제로 한 날을 모르는 서버 완료 일정과 다른 상태는 그대로다 */
    @Test
    fun offDateCompletionLeavesNoDotOnScheduledDate() {
        val marks =
            listOf(
                ScheduleMark(d24, ScheduleStatus.COMPLETED, performedOn = d26, completedSessionId = null),
                ScheduleMark(d24, ScheduleStatus.MISSED, performedOn = null, completedSessionId = null),
                ScheduleMark(d26, ScheduleStatus.COMPLETED, performedOn = d26, completedSessionId = null),
                ScheduleMark(LocalDate.of(2026, 10, 25), ScheduleStatus.COMPLETED, performedOn = null, completedSessionId = 77),
                ScheduleMark(LocalDate.of(2026, 10, 27), ScheduleStatus.COMPLETED, performedOn = null, completedSessionId = 99),
            ).toMarks(listOf(record("srv", serverId = 77)))

        assertEquals(
            mapOf(
                d24 to listOf(ScheduleStatus.MISSED),
                d26 to listOf(ScheduleStatus.COMPLETED),
                LocalDate.of(2026, 10, 27) to listOf(ScheduleStatus.COMPLETED),
            ),
            marks,
        )
    }

    @Test
    fun serverCompletedItemOpensItsRecord() {
        val items =
            listOf(
                ScheduleItem(1, "상체 A", 2, 4, ScheduleStatus.COMPLETED, null, completedSessionId = 77),
                ScheduleItem(2, "상체 A", 2, 4, ScheduleStatus.COMPLETED, d26, sessionClientId = "local"),
            ).withServerRecords(listOf(record("srv", serverId = 77)))

        assertEquals(
            ScheduleItem(1, "상체 A", 2, 4, ScheduleStatus.COMPLETED, d26, "srv", sessionServerId = 77, completedSessionId = 77),
            items[0],
        )
        assertEquals("local", items[1].sessionClientId)
    }
}
