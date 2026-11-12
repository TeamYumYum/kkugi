package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType

// 세트 값 문구. 운동 진행 화면과 기록 상세 화면이 함께 쓴다

@Composable
private fun weightPrefix(weightType: WeightType): String =
    when (weightType) {
        WeightType.ADDITIONAL -> stringResource(R.string.session_weight_prefix_additional)
        WeightType.ASSISTANCE -> stringResource(R.string.session_weight_prefix_assistance)
        WeightType.EXTERNAL, WeightType.NONE -> ""
    }

/** 목표 문구. 예: 목표 60kg × 8회, 목표 보조 20kg × 8회, 목표 15회, 목표 30초 */
@Composable
internal fun targetText(
    exercise: SessionExercise,
    values: SetValues,
): String =
    when (exercise.recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.session_target_weight_reps,
                weightPrefix(exercise.weightType),
                values.weightKg?.toWeightText().orEmpty(),
                values.reps ?: 0,
            )
        RecordType.REPS -> stringResource(R.string.session_target_reps, values.reps ?: 0)
        RecordType.DURATION -> stringResource(R.string.session_target_duration, values.durationSeconds ?: 0)
    }

/** 값 문구. 예: 60kg × 8회, 보조 20kg × 8회, 15회, 30초 */
@Composable
internal fun actualText(
    exercise: SessionExercise,
    values: SetValues,
): String =
    when (exercise.recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.session_actual_weight_reps,
                weightPrefix(exercise.weightType),
                values.weightKg?.toWeightText().orEmpty(),
                values.reps ?: 0,
            )
        RecordType.REPS -> stringResource(R.string.session_actual_reps, values.reps ?: 0)
        RecordType.DURATION -> stringResource(R.string.session_actual_duration, values.durationSeconds ?: 0)
    }
