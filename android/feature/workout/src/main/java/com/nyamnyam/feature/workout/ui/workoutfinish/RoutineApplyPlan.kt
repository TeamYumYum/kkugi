package com.nyamnyam.feature.workout.ui.workoutfinish

import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.applyRecord
import com.nyamnyam.feature.workout.data.model.toDraft
import java.math.BigDecimal

/**
 * 루틴 반영으로 바뀌는 목표 하나(화면 설계 2 W40·W41). [fromKg]가 null이면 반영으로 새로 생긴 세트다.
 * 무게 글자는 "24", "82.5"처럼 끝의 0을 뺀 값이다
 */
data class RoutineChange(
    val exerciseName: String,
    val setNo: Int,
    val fromKg: String?,
    val toKg: String,
)

/**
 * 반영하지 않고 둔 세트나 종목(W40 아래 설명). [setNos]가 비면 종목을 통째로 건너뛰었다
 */
data class RoutineKept(
    val exerciseName: String,
    val setNos: List<Int>,
)

/**
 * 루틴 반영 계획(D51, S15P31E101-491 결정 6·9). 새로 받은 루틴 위에 (순서, 운동 ID)가 같은 수행 종목만 반영한다.
 *
 * @property matched 반영 대상이 된 종목 수. 0이면 반영할 종목이 없다
 * @property kept 건너뛰어 그대로 둔 세트와 종목
 * @property unchangedOthers 대응했지만 목표와 같은 무게를 들어 바뀌지 않은 종목이 있다
 * @property addedExercises 운동 중에 더한 종목이 있어 반영하지 않았다
 */
data class RoutineApplyPlan(
    val draft: RoutineDraft,
    val applied: RoutineDraft,
    val matched: Int,
    val changes: List<RoutineChange>,
    val kept: List<RoutineKept>,
    val unchangedOthers: Boolean,
    val addedExercises: Boolean,
) {
    /** 반영 결과가 지금 루틴과 같은가. 반영은 무게와 세트 추가만 바꾸므로 세트 수와 무게 값(40 = 40.0)을 본다(결정 8) */
    val same: Boolean get() = changes.isEmpty()
}

/** [routine]에 [session]의 끝낸 무게를 반영할 계획을 세운다. 쓰지는 않는다 */
internal fun planRoutineApply(
    routine: Routine,
    session: WorkoutSession,
): RoutineApplyPlan {
    val draft = routine.toDraft()
    var matched = 0
    val changes = mutableListOf<RoutineChange>()
    val kept = mutableListOf<RoutineKept>()
    var unchangedOthers = false
    val applied =
        draft.copy(
            exercises =
                routine.exercises.zip(draft.exercises) { exercise, target ->
                    // 운동 중 추가한 종목은 originStartOrder가 null이라 대응하지 않는다
                    val performed =
                        session.performedExercises.find {
                            it.originStartOrder == exercise.sortOrder && it.exerciseId == exercise.exerciseId
                        } ?: return@zip target
                    val notDone =
                        performed.sets
                            .filter { it.status != SetStatus.COMPLETED }
                            .mapNotNull { it.originStartSetNo ?: it.setNo }
                            .sorted()
                    val anyDone = performed.sets.any { it.status == SetStatus.COMPLETED }
                    when {
                        !anyDone -> kept += RoutineKept(performed.exerciseName, emptyList())
                        notDone.isNotEmpty() -> kept += RoutineKept(performed.exerciseName, notDone)
                    }
                    // 건너뛴 종목은 반영하지 않으므로 대응 종목으로 세지 않는다(D51)
                    if (performed.skipped) return@zip target
                    matched++
                    val result = target.applyRecord(performed) { it.originStartSetNo }
                    val before = changes.size
                    result.targets.forEachIndexed { index, new ->
                        val old = target.targets.getOrNull(index)
                        val newKg = new.weightKg.weightValue() ?: return@forEachIndexed
                        if (old == null) {
                            changes += RoutineChange(performed.exerciseName, index + 1, null, newKg.toPlainString())
                        } else if (old.weightKg.weightValue() != newKg) {
                            changes +=
                                RoutineChange(
                                    performed.exerciseName,
                                    index + 1,
                                    old.weightKg.weightValue()?.toPlainString(),
                                    newKg.toPlainString(),
                                )
                        }
                    }
                    if (changes.size == before) unchangedOthers = true
                    result
                },
        )
    val addedExercises =
        session.performedExercises.any { exercise ->
            exercise.originStartOrder == null && exercise.sets.any { it.status == SetStatus.COMPLETED }
        }
    return RoutineApplyPlan(draft, applied, matched, changes, kept, unchangedOthers, addedExercises)
}

private fun String.weightValue(): BigDecimal? = toBigDecimalOrNull()?.stripTrailingZeros()
