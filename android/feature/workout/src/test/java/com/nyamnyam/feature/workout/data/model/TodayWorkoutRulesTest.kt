package com.nyamnyam.feature.workout.data.model

import com.nyamnyam.core.workout.TodayWorkout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** 위젯 운동 칸의 오늘 운동 고르기(플랜 S15P31E101-449 T1-T6) */
class TodayWorkoutRulesTest {
    private val today = LocalDate.parse("2026-11-03")
    private val start = Instant.parse("2026-11-03T01:00:00Z")
    private val names = mapOf(1L to "가슴", 2L to "하체")

    /** T1: 진행 중 세션이 오늘 일정보다 앞서고, 건너뛴 세트는 전체에서 뺀다 */
    @Test
    fun inProgressWins() {
        val active =
            session(
                source = SessionSource(routineId = 1L, routineName = "가슴"),
                exercise(1, SetStatus.COMPLETED, SetStatus.COMPLETED, SetStatus.PENDING),
                exercise(2, SetStatus.COMPLETED, SetStatus.SKIPPED, SetStatus.PENDING),
            )

        val result = TodayWorkoutRules.resolve(active, listOf(schedule(10, 2)), emptyList(), names, today)

        assertEquals(TodayWorkout.InProgress(name = "가슴", completedSets = 3, plannedSets = 5), result)
    }

    /** T2: 자유 운동은 이름이 없다 */
    @Test
    fun freeWorkoutHasNoName() {
        val active = session(source = null, exercise(1, SetStatus.PENDING))

        val result = TodayWorkoutRules.resolve(active, emptyList(), emptyList(), names, today)

        assertEquals(TodayWorkout.InProgress(name = null, completedSets = 0, plannedSets = 1), result)
    }

    /** T3: 오늘 일정 중 마치지 않은 첫 일정을 보인다. 이 폰에서 종료한 일정은 완료로 본다 */
    @Test
    fun firstUnfinishedScheduleToday() {
        val doneHere =
            session(
                SessionSource(1L, "가슴", scheduleId = 10L, scheduledDate = today),
            ).copy(state = WorkoutSessionState.PENDING_UPLOAD)

        val result =
            TodayWorkoutRules.resolve(
                active = null,
                todaySchedules = listOf(schedule(10, 1), schedule(11, 2)),
                scheduleSessions = listOf(doneHere),
                routineNames = names,
                today = today,
            )

        assertEquals(TodayWorkout.Planned("하체"), result)
    }

    /** T4: 오늘 일정을 모두 마쳤으면 첫 일정 이름으로 완료를 보인다 */
    @Test
    fun allDoneToday() {
        val result =
            TodayWorkoutRules.resolve(
                active = null,
                todaySchedules = listOf(schedule(10, 1, completedOnServer = true), schedule(11, 2, completedOnServer = true)),
                scheduleSessions = emptyList(),
                routineNames = names,
                today = today,
            )

        assertEquals(TodayWorkout.Done("가슴"), result)
    }

    /** T5: 어제 미수행 일정은 오늘 운동이 아니다 */
    @Test
    fun noScheduleToday() {
        val result =
            TodayWorkoutRules.resolve(
                active = null,
                todaySchedules = listOf(schedule(9, 1, date = today.minusDays(1))),
                scheduleSessions = emptyList(),
                routineNames = names,
                today = today,
            )

        assertEquals(TodayWorkout.None, result)
    }

    /** T6: 루틴 사본이 없거나 루틴이 지워진 일정은 이름 없이 보인다 */
    @Test
    fun deletedRoutineName() {
        val result =
            TodayWorkoutRules.resolve(
                active = null,
                todaySchedules = listOf(schedule(10, 99)),
                scheduleSessions = emptyList(),
                routineNames = names,
                today = today,
            )

        assertEquals(TodayWorkout.Planned(null), result)
    }

    private fun schedule(
        id: Long,
        routineId: Long?,
        date: LocalDate = today,
        completedOnServer: Boolean = false,
    ) = WorkoutSchedule(id = id, routineId = routineId, scheduledDate = date, completedOnServer = completedOnServer)

    private fun session(
        source: SessionSource?,
        vararg exercises: SessionExercise,
    ) = WorkoutSession(
        clientId = "c",
        startedAt = start,
        source = source,
        startExercises = exercises.toList(),
        performedExercises = exercises.toList(),
    )

    private fun exercise(
        order: Int,
        vararg statuses: SetStatus,
    ) = SessionExercise(
        sortOrder = order,
        originStartOrder = order,
        exerciseId = 40L + order,
        exerciseName = "종목 $order",
        recordType = RecordType.WEIGHT_REPS,
        weightType = WeightType.EXTERNAL,
        restSeconds = 90,
        skipped = false,
        sets =
            statuses.mapIndexed { index, status ->
                SessionSet(
                    setNo = index + 1,
                    originStartSetNo = index + 1,
                    target = SetValues(BigDecimal("60"), 8),
                    actual = if (status == SetStatus.COMPLETED) SetValues(BigDecimal("60"), 8) else null,
                    status = status,
                    completedAt = if (status == SetStatus.COMPLETED) start else null,
                )
            },
    )
}
