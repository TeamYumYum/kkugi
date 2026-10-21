package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.model.Exercise

/**
 * [WorkoutHomeScreen]이 그리는 불변 상태.
 */
data class WorkoutHomeUiState(
    val isLoading: Boolean = false,
    val lastSelectedExerciseId: Long? = null,
    val selectedExercise: Exercise? = null,
)
