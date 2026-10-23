package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SetTarget

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 루틴 Repository 대역(Hilt 없이, ADR-06).
 * 쓰기는 [writeError]가 없으면 성공으로 보고 사본 목록을 바꾼다.
 */
class FakeRoutineRepository(
    var routines: MutableList<Routine> = mutableListOf(),
    var refreshError: Exception? = null,
    var writeError: Exception? = null,
    var readError: Exception? = null,
) : RoutineRepository {
    var refreshCount = 0
    var createCount = 0
    var replaceCount = 0
    var deleteCount = 0
    var refreshedRoutines: List<Routine>? = null
    var beforeRefresh: suspend () -> Unit = {}
    var beforeWrite: suspend () -> Unit = {}
    private var nextId = 100L

    override suspend fun getRoutines(): List<Routine> {
        readError?.let { throw it }
        return routines.sortedBy { it.id }
    }

    override suspend fun getRoutine(id: Long): Routine? {
        readError?.let { throw it }
        return routines.find { it.id == id }
    }

    override suspend fun refreshRoutines() {
        refreshCount++
        beforeRefresh()
        refreshError?.let { throw it }
        refreshedRoutines?.let { routines = it.toMutableList() }
    }

    override suspend fun createRoutine(draft: RoutineDraft): Routine {
        createCount++
        beforeWrite()
        writeError?.let { throw it }
        val routine = draft.toRoutine(id = nextId++)
        routines += routine
        return routine
    }

    override suspend fun replaceRoutine(
        id: Long,
        draft: RoutineDraft,
    ): Routine {
        replaceCount++
        beforeWrite()
        writeError?.let { throw it }
        val routine = draft.toRoutine(id)
        routines.removeAll { it.id == id }
        routines += routine
        return routine
    }

    override suspend fun deleteRoutine(id: Long) {
        deleteCount++
        beforeWrite()
        writeError?.let { throw it }
        routines.removeAll { it.id == id }
    }

    private fun RoutineDraft.toRoutine(id: Long) =
        Routine(
            id = id,
            name = name,
            exercises =
                exercises.mapIndexed { index, exercise ->
                    RoutineExercise(
                        routineExerciseId = exercise.routineExerciseId ?: (id * 100 + index),
                        exerciseId = exercise.exerciseId,
                        sortOrder = index + 1,
                        restSeconds = exercise.restSeconds.toIntOrNull() ?: 90,
                        recordType = exercise.recordType,
                        weightType = exercise.weightType,
                        targets =
                            exercise.targets.mapIndexed { setIndex, target ->
                                SetTarget(
                                    setNo = setIndex + 1,
                                    weightKg = target.weightKg.toBigDecimalOrNull(),
                                    reps = target.reps.toIntOrNull(),
                                    durationSeconds = target.durationSeconds.toIntOrNull(),
                                )
                            },
                    )
                },
        )
}
