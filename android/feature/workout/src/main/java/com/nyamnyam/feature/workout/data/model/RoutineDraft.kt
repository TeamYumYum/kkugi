package com.nyamnyam.feature.workout.data.model

import com.nyamnyam.core.network.generated.model.RoutineExerciseRequest
import com.nyamnyam.core.network.generated.model.RoutineSaveRequest
import com.nyamnyam.core.network.generated.model.RoutineTargetRequest
import java.math.BigDecimal

/**
 * 루틴 편집 화면의 입력(REQ-WORKOUT-02). 저장되지 않는 값이며 서버에 보내는 전체 교체 요청의 재료다.
 * 숫자는 화면에 적은 문자열 그대로 두고 [validate]가 서버와 같은 규칙(D27, -113 승인 Q4)으로 확인한다.
 */
data class RoutineDraft(
    val name: String = "",
    val exercises: List<RoutineExerciseDraft> = emptyList(),
) {
    /** [setIndex] 세트와 같은 값을 바로 뒤에 새 세트로 넣는다(D15 목표 복사). 원본 세트는 그대로다 */
    fun copySet(
        exerciseIndex: Int,
        setIndex: Int,
    ): RoutineDraft =
        updateExercise(exerciseIndex) { exercise ->
            val targets = exercise.targets.toMutableList()
            targets.add(setIndex + 1, targets[setIndex])
            exercise.copy(targets = targets)
        }

    fun updateTarget(
        exerciseIndex: Int,
        setIndex: Int,
        transform: (SetTargetDraft) -> SetTargetDraft,
    ): RoutineDraft =
        updateExercise(exerciseIndex) { exercise ->
            exercise.copy(targets = exercise.targets.mapIndexed { index, target -> if (index == setIndex) transform(target) else target })
        }

    fun updateExercise(
        exerciseIndex: Int,
        transform: (RoutineExerciseDraft) -> RoutineExerciseDraft,
    ): RoutineDraft =
        copy(
            exercises =
                exercises.mapIndexed { index, exercise ->
                    if (index ==
                        exerciseIndex
                    ) {
                        transform(exercise)
                    } else {
                        exercise
                    }
                },
        )

    fun removeSet(
        exerciseIndex: Int,
        setIndex: Int,
    ): RoutineDraft = updateExercise(exerciseIndex) { it.copy(targets = it.targets.filterIndexed { index, _ -> index != setIndex }) }

    fun removeExercise(exerciseIndex: Int): RoutineDraft = copy(exercises = exercises.filterIndexed { index, _ -> index != exerciseIndex })
}

/**
 * 종목 항목 입력. [routineExerciseId]가 있으면 기존 항목을 유지하고, null이면 새 항목이다(-96 Q3).
 * [recordType]·[weightType]은 기존 항목은 루틴의 보존 값, 새 항목은 선택 당시 카탈로그 값이다(D24~D26·D33).
 */
data class RoutineExerciseDraft(
    val routineExerciseId: Long?,
    val exerciseId: Long,
    val recordType: RecordType,
    val weightType: WeightType,
    val restSeconds: String = DEFAULT_REST_SECONDS.toString(),
    val targets: List<SetTargetDraft> = listOf(SetTargetDraft()),
) {
    companion object {
        /** 휴식 기본값(D37). 비워 보내면 서버도 90초로 둔다 */
        const val DEFAULT_REST_SECONDS = 90
    }
}

/** 세트 목표 입력. 기록 방식에 맞는 칸만 쓰고 나머지는 비워 둔다 */
data class SetTargetDraft(
    val weightKg: String = "",
    val reps: String = "",
    val durationSeconds: String = "",
) {
    companion object {
        /** 새 종목의 첫 목표(S15P31E101-677): 횟수 10회, 시간 10분. 무게는 비워 두고 저장할 때 0kg으로 보낸다 */
        fun defaultFor(recordType: RecordType): SetTargetDraft =
            when (recordType) {
                RecordType.WEIGHT_REPS, RecordType.REPS -> SetTargetDraft(reps = DEFAULT_REPS.toString())
                RecordType.DURATION -> SetTargetDraft(durationSeconds = DEFAULT_DURATION_SECONDS.toString())
            }

        private const val DEFAULT_REPS = 10
        private const val DEFAULT_DURATION_SECONDS = 600
    }
}

/** 검증에 실패한 칸. [exerciseIndex]·[setIndex]는 해당하지 않으면 -1이다 */
data class DraftError(
    val field: DraftField,
    val exerciseIndex: Int = -1,
    val setIndex: Int = -1,
)

enum class DraftField { NAME, EXERCISES, REST, TARGETS, WEIGHT, REPS, DURATION }

/**
 * 서버와 같은 예시로 즉시 검증한다(ADR-0016의 최종 기준은 서버다).
 * 이름 1-50 코드 포인트·공백만 금지, 종목·세트 1개 이상, 중량 0-1,000kg 소수 둘째 자리, 횟수 1-999, 시간 1-86,400초, 휴식 0-3,600초(빈 값 허용).
 * 기록 방식에 맞지 않는 칸에 값이 있으면 그 칸의 오류다. 무게·횟수 방식의 빈 무게는 0kg으로 보내므로 통과한다(S15P31E101-677).
 */
fun RoutineDraft.validate(): List<DraftError> {
    val errors = mutableListOf<DraftError>()
    if (name.isBlank() || name.codePointCount(0, name.length) > NAME_MAX_CODE_POINTS) errors += DraftError(DraftField.NAME)
    if (exercises.isEmpty()) errors += DraftError(DraftField.EXERCISES)
    exercises.forEachIndexed { i, exercise ->
        if (exercise.restSeconds.isNotBlank() && exercise.restSeconds.toIntOrNull() !in REST_RANGE) errors += DraftError(DraftField.REST, i)
        if (exercise.targets.isEmpty()) errors += DraftError(DraftField.TARGETS, i)
        exercise.targets.forEachIndexed { j, target ->
            val usesWeight = exercise.recordType == RecordType.WEIGHT_REPS
            val usesReps = exercise.recordType != RecordType.DURATION
            val usesDuration = exercise.recordType == RecordType.DURATION
            val blankWeight = usesWeight && target.weightKg.isBlank()
            if (!blankWeight && !validWeight(target.weightKg, required = usesWeight)) errors += DraftError(DraftField.WEIGHT, i, j)
            if (!validInt(target.reps, REPS_RANGE, required = usesReps)) errors += DraftError(DraftField.REPS, i, j)
            if (!validInt(target.durationSeconds, DURATION_RANGE, required = usesDuration)) errors += DraftError(DraftField.DURATION, i, j)
        }
    }
    return errors
}

/** [validate]를 통과한 입력을 계약 요청으로 바꾼다. 방식에 맞지 않는 칸은 보내지 않고, 빈 무게는 0kg으로 보낸다 */
fun RoutineDraft.toRequest(): RoutineSaveRequest =
    RoutineSaveRequest(
        name = name,
        exercises =
            exercises.map { exercise ->
                RoutineExerciseRequest(
                    exerciseId = exercise.exerciseId,
                    routineExerciseId = exercise.routineExerciseId,
                    restSeconds = exercise.restSeconds.toIntOrNull(),
                    targets =
                        exercise.targets.map { target ->
                            RoutineTargetRequest(
                                targetWeightKg =
                                    if (exercise.recordType ==
                                        RecordType.WEIGHT_REPS
                                    ) {
                                        target.weightKg.toBigDecimalOrNull() ?: BigDecimal.ZERO
                                    } else {
                                        null
                                    },
                                targetReps = if (exercise.recordType != RecordType.DURATION) target.reps.toIntOrNull() else null,
                                targetDurationSeconds =
                                    if (exercise.recordType ==
                                        RecordType.DURATION
                                    ) {
                                        target.durationSeconds.toIntOrNull()
                                    } else {
                                        null
                                    },
                            )
                        },
                )
            },
    )

/** 사본의 루틴을 편집 입력으로 바꾼다. 중량은 지수 표기와 뒤의 0 없이 적는다(서버의 60.00은 60) */
fun Routine.toDraft(): RoutineDraft =
    RoutineDraft(
        name = name,
        exercises =
            exercises.map { exercise ->
                RoutineExerciseDraft(
                    routineExerciseId = exercise.routineExerciseId,
                    exerciseId = exercise.exerciseId,
                    recordType = exercise.recordType,
                    weightType = exercise.weightType,
                    restSeconds = exercise.restSeconds.toString(),
                    targets =
                        exercise.targets.map { target ->
                            SetTargetDraft(
                                weightKg =
                                    target.weightKg
                                        ?.stripTrailingZeros()
                                        ?.toPlainString()
                                        .orEmpty(),
                                reps = target.reps?.toString().orEmpty(),
                                durationSeconds = target.durationSeconds?.toString().orEmpty(),
                            )
                        },
                )
            },
    )

/**
 * 수행한 종목의 기록을 이 종목 초안에 반영한다(D51, S15P31E101-491 결정 2-5). 무게만 바꾸고 횟수·시간·휴식은 그대로다.
 * 완료 세트는 [setKey]가 준 번호(1부터)가 목표 수 안이면 그 목표의 무게를 바꾼다. 완료 수가 목표 수를 넘는 만큼만
 * 대응되지 않은 완료 세트를 세트 번호 순으로 뒤에 더한다. 더한 세트는 마지막 목표를 복사하고 무게만 넣는다. 세트 수는 줄이지 않는다.
 * 건너뛴 종목(D40)과 기록 방식이 다른 기록은 반영하지 않는다.
 *
 * @param setKey 완료 화면은 시작 세트 번호(`originStartSetNo`), 최근 기록 불러오기는 그 세션의 세트 번호(`setNo`)
 */
fun RoutineExerciseDraft.applyRecord(
    performed: SessionExercise,
    setKey: (SessionSet) -> Int?,
): RoutineExerciseDraft {
    if (performed.skipped || performed.recordType != recordType) return this
    val completed = performed.sets.filter { it.status == SetStatus.COMPLETED }.sortedBy { it.setNo }
    val (matched, unmatched) = completed.partition { setKey(it) in 1..targets.size }
    val weightOf = { set: SessionSet, target: SetTargetDraft ->
        val weight = set.actual?.weightKg
        if (recordType == RecordType.WEIGHT_REPS &&
            weight != null
        ) {
            target.copy(weightKg = weight.stripTrailingZeros().toPlainString())
        } else {
            target
        }
    }
    val updated = targets.toMutableList()
    matched.forEach { set -> setKey(set)?.let { updated[it - 1] = weightOf(set, updated[it - 1]) } }
    val last = targets.lastOrNull() ?: SetTargetDraft()
    unmatched.take(maxOf(0, completed.size - targets.size)).forEach { updated += weightOf(it, last) }
    return copy(targets = updated)
}

/** 루틴 이름의 최대 글자 수(코드 포인트). 이름 칸의 글자 수 표시도 쓴다(S15P31E101-742) */
const val NAME_MAX_CODE_POINTS = 50
internal val REST_RANGE = 0..3600
internal val REPS_RANGE = 1..999
internal val DURATION_RANGE = 1..86400
internal val WEIGHT_MAX = BigDecimal(1000)

// 운동 세션 입력(-98)도 같은 범위 검증을 쓴다(D27)
internal fun validWeight(
    text: String,
    required: Boolean,
): Boolean {
    if (text.isBlank()) return !required
    if (!required) return false
    val value = text.toBigDecimalOrNull() ?: return false
    return value.signum() >= 0 && value <= WEIGHT_MAX && value.stripTrailingZeros().scale() <= 2
}

internal fun validInt(
    text: String,
    range: IntRange,
    required: Boolean,
): Boolean {
    if (text.isBlank()) return !required
    if (!required) return false
    return text.toIntOrNull() in range
}
