package com.nyamnyam.feature.workout.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 플랜 S15P31E101-119 T7. 일정 상태는 완료 > 진행 중 > 미수행 > 예정 순이다(결정 6, D04·D48) */
class ScheduleStatusTest {
    private val today = LocalDate.of(2026, 10, 28)

    private fun schedule(
        date: LocalDate,
        completedOnServer: Boolean = false,
    ) = WorkoutSchedule(1, 7, date, completedOnServer)

    private fun local(state: WorkoutSessionState) =
        WorkoutSession(
            clientId = "a",
            startedAt = Instant.parse("2026-10-27T10:00:00Z"),
            source = SessionSource(7, "상체 A", 1, today.minusDays(1)),
            startExercises = emptyList(),
            performedExercises = emptyList(),
            state = state,
        )

    @Test
    fun statusByPriority() {
        assertEquals(ScheduleStatus.COMPLETED, schedule(today, completedOnServer = true).status(null, today))
        assertEquals(ScheduleStatus.COMPLETED, schedule(today.minusDays(1)).status(local(WorkoutSessionState.PENDING_UPLOAD), today))
        assertEquals(ScheduleStatus.COMPLETED, schedule(today).status(local(WorkoutSessionState.NEEDS_ATTENTION), today))
        assertEquals(ScheduleStatus.IN_PROGRESS, schedule(today.minusDays(1)).status(local(WorkoutSessionState.IN_PROGRESS), today))
        assertEquals(ScheduleStatus.MISSED, schedule(today.minusDays(1)).status(null, today))
        assertEquals(ScheduleStatus.PLANNED, schedule(today).status(null, today))
        assertEquals(ScheduleStatus.PLANNED, schedule(today.plusDays(3)).status(null, today))
    }

    @Test
    fun windowStaysWithinServerLimit() {
        val window = scheduleWindow(today)
        assertEquals(LocalDate.of(2026, 9, 30), window.start)
        assertEquals(365L, ChronoUnit.DAYS.between(window.start, window.endInclusive))
    }
}
