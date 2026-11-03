package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.workout.TodayWorkout
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 위젯이 읽는 오늘 운동(플랜 S15P31E101-449 T7). 오늘은 한국 날짜로 정한다 */
class DefaultTodayWorkoutReaderTest {
    /** UTC 15:30은 한국 시간 다음날 00:30이다 */
    private val clock = Clock.fixed(Instant.parse("2026-11-02T15:30:00Z"), ZoneOffset.UTC)

    /** T7: UTC로는 어제여도 한국 날짜의 일정을 오늘로 본다. 다른 날짜의 일정은 보지 않는다 */
    @Test
    fun readsTodayInKorea() =
        runTest {
            val schedules =
                FakeWorkoutScheduleRepository(
                    mutableListOf(
                        WorkoutSchedule(id = 1, routineId = 5, scheduledDate = LocalDate.parse("2026-11-02"), completedOnServer = false),
                        WorkoutSchedule(id = 2, routineId = 6, scheduledDate = LocalDate.parse("2026-11-03"), completedOnServer = false),
                    ),
                )
            val routines = FakeRoutineRepository(mutableListOf(Routine(5, "등", emptyList()), Routine(6, "어깨", emptyList())))
            val reader = DefaultTodayWorkoutReader(FakeWorkoutSessionRepository(), schedules, routines, clock)

            assertEquals(TodayWorkout.Planned("어깨"), reader.read())
        }

    /** 오늘 일정이 없으면 루틴을 읽지 않고 없음이다 */
    @Test
    fun noneWithoutSchedules() =
        runTest {
            val reader =
                DefaultTodayWorkoutReader(
                    FakeWorkoutSessionRepository(),
                    FakeWorkoutScheduleRepository(),
                    FakeRoutineRepository(readError = IllegalStateException("읽지 않아야 한다")),
                    clock,
                )

            assertEquals(TodayWorkout.None, reader.read())
        }
}
