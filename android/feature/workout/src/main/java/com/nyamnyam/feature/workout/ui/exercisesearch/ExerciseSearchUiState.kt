package com.nyamnyam.feature.workout.ui.exercisesearch

import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Exercise

data class ExerciseSearchUiState(
    val keyword: String = "",
    val bodyPart: BodyPart? = null,
    val exercises: List<Exercise> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val hasCatalog: Boolean = false,
    val notice: CatalogNotice? = null,
    val pendingSelectedExerciseId: Long? = null,
)

enum class CatalogNotice { FIRST_CONNECTION, CONNECTION, REFRESH_FAILED }
