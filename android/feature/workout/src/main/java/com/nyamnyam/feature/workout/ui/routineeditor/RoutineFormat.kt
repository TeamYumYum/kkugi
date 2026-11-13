package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import java.math.BigDecimal

private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600

/** "1분 30초", "45초", "1시간 5분". 0초는 "0초"다 */
@Composable
internal fun durationText(seconds: Int): String {
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val rest = seconds % SECONDS_PER_MINUTE
    val parts = mutableListOf<String>()
    if (hours > 0) parts += stringResource(R.string.w_routine_hours, hours)
    if (minutes > 0) parts += stringResource(R.string.w_routine_minutes, minutes)
    if (rest > 0 || parts.isEmpty()) parts += stringResource(R.string.w_routine_seconds, rest)
    return parts.joinToString(" ")
}

/** 휴식 칸의 글자. 비어 있으면 서버 기본값 90초다(D37). 숫자가 아니면 적은 그대로 둔다 */
@Composable
internal fun restText(rest: String): String {
    if (rest.isBlank()) return durationText(RoutineExerciseDraft.DEFAULT_REST_SECONDS)
    val seconds = rest.toIntOrNull() ?: return rest
    return durationText(seconds)
}

/** "80" 또는 "80–82.5". 값이 없으면 null이다 */
internal fun rangeText(values: List<String>): String? {
    val numbers = values.mapNotNull { it.trim().toBigDecimalOrNull() }
    if (numbers.isEmpty()) return null
    val min = numbers.min()
    val max = numbers.max()
    return if (min.compareTo(max) == 0) min.plain() else "${min.plain()}–${max.plain()}"
}

private fun BigDecimal.plain(): String = stripTrailingZeros().toPlainString()

/**
 * W3′-1 종목 줄의 요약. "5세트 · 80–82.5kg × 8", "3세트 · 10회", "3세트 · 45초". 세트마다 목표가 다르면 범위로 적는다.
 * 값이 비었으면 세트 수만 적는다
 */
@Composable
internal fun exerciseSummary(exercise: RoutineExerciseDraft): String {
    val sets = stringResource(R.string.w_routine_sets, exercise.targets.size)
    val reps = rangeText(exercise.targets.map { it.reps })
    val detail =
        when (exercise.recordType) {
            RecordType.WEIGHT_REPS -> {
                val weight = rangeText(exercise.targets.map { it.weightKg })
                when {
                    exercise.weightType == WeightType.NONE && reps != null -> stringResource(R.string.w_routine_bodyweight_reps, reps)
                    weight != null && reps != null ->
                        when (exercise.weightType) {
                            WeightType.ADDITIONAL -> stringResource(R.string.w_routine_additional_reps, weight, reps)
                            WeightType.ASSISTANCE -> stringResource(R.string.w_routine_assistance_reps, weight, reps)
                            else -> stringResource(R.string.w_routine_weight_reps, weight, reps)
                        }
                    reps != null -> stringResource(R.string.w_routine_reps, reps)
                    weight != null -> stringResource(R.string.w_routine_weight, weight)
                    else -> null
                }
            }
            RecordType.REPS -> reps?.let { stringResource(R.string.w_routine_reps, it) }
            RecordType.DURATION -> {
                val seconds = exercise.targets.mapNotNull { it.durationSeconds.toIntOrNull() }
                when {
                    seconds.isEmpty() -> null
                    seconds.min() == seconds.max() -> durationText(seconds.first())
                    else -> "${durationText(seconds.min())}–${durationText(seconds.max())}"
                }
            }
        }
    return if (detail == null) sets else stringResource(R.string.w_routine_join, sets, detail)
}

/** 기록 방식 칩 글자(W21): "무게 · 횟수", "횟수만", "시간만" */
@Composable
internal fun recordKindLabel(recordType: RecordType): String =
    stringResource(
        when (recordType) {
            RecordType.WEIGHT_REPS -> R.string.w_routine_kind_weight_reps
            RecordType.REPS -> R.string.w_routine_kind_reps
            RecordType.DURATION -> R.string.w_routine_kind_duration
        },
    )

@Composable
internal fun equipmentText(equipment: Equipment): String =
    stringResource(
        when (equipment) {
            Equipment.BARBELL -> R.string.exercise_equipment_barbell
            Equipment.DUMBBELL -> R.string.exercise_equipment_dumbbell
            Equipment.CABLE -> R.string.exercise_equipment_cable
            Equipment.MACHINE -> R.string.exercise_equipment_machine
            Equipment.SMITH_MACHINE -> R.string.exercise_equipment_smith
            Equipment.PLATE -> R.string.exercise_equipment_plate
            Equipment.BODYWEIGHT -> R.string.exercise_equipment_bodyweight
        },
    )
