package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.WorkoutSession

/**
 * [WorkoutHomeScreen]이 그리는 불변 상태.
 *
 * @property activeSession 진행 중 세션. 있으면 "자유 운동 시작" 대신 이어 하기를 보인다(D19·D21)
 */
data class WorkoutHomeUiState(
    val isLoading: Boolean = false,
    val lastSelectedExerciseId: Long? = null,
    val selectedExercise: Exercise? = null,
    val activeSession: WorkoutSession? = null,
)
