package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 운동 탭 테스트의 고정 날짜. 2026-11-11(수)이고 이번 주는 11-09(월)~11-15(일)다 */
internal val WEDNESDAY: LocalDate = LocalDate.parse("2026-11-11")
internal val MONDAY: LocalDate = LocalDate.parse("2026-11-09")
internal val SUNDAY: LocalDate = LocalDate.parse("2026-11-15")

/** 한국 시각 2026-11-11 12:00 */
internal val WEDNESDAY_CLOCK: Clock = Clock.fixed(Instant.parse("2026-11-11T03:00:00Z"), ZoneOffset.UTC)

/** 종목마다 3세트, 휴식 60초인 루틴 */
internal fun routine(
    id: Long,
    name: String,
    exercises: Int,
) = Routine(
    id,
    name,
    List(exercises) { index ->
        RoutineExercise(
            routineExerciseId = index + 1L,
            exerciseId = index + 1L,
            sortOrder = index + 1,
            restSeconds = 60,
            recordType = RecordType.REPS,
            weightType = WeightType.NONE,
            targets = List(3) { SetTarget(it + 1, null, 10, null) },
        )
    },
)

/**
 * 종목마다 세트 하나인 세션. [done]개 종목의 세트를 완료했다.
 * [scheduleId]가 있으면 그 일정에서 시작했고, [state]가 진행 중이 아니면 끝낸 세션이다.
 */
internal fun session(
    clientId: String,
    exercises: Int,
    done: Int,
    routineName: String? = "푸시 데이",
    scheduleId: Long? = null,
    state: WorkoutSessionState = WorkoutSessionState.IN_PROGRESS,
) = WorkoutSession(
    clientId = clientId,
    startedAt = Instant.EPOCH,
    source = routineName?.let { SessionSource(routineId = 1, routineName = it, scheduleId = scheduleId) },
    startExercises = emptyList(),
    performedExercises =
        List(exercises) { index ->
            SessionExercise(
                sortOrder = index + 1,
                originStartOrder = index + 1,
                exerciseId = index + 1L,
                exerciseName = "종목 ${index + 1}",
                recordType = RecordType.REPS,
                weightType = WeightType.NONE,
                restSeconds = 60,
                skipped = false,
                sets =
                    listOf(
                        SessionSet(
                            setNo = 1,
                            originStartSetNo = 1,
                            target = SetValues(reps = 10),
                            actual = if (index < done) SetValues(reps = 10) else null,
                            status = if (index < done) SetStatus.COMPLETED else SetStatus.PENDING,
                            completedAt = if (index < done) Instant.EPOCH else null,
                        ),
                    ),
            )
        },
    state = state,
)

/** 완료한 세트의 시각을 [at]으로 바꾼다 */
internal fun WorkoutSession.withSetsAt(at: Instant) =
    copy(
        performedExercises =
            performedExercises.map { exercise ->
                exercise.copy(sets = exercise.sets.map { if (it.completedAt != null) it.copy(completedAt = at) else it })
            },
    )
