package com.nyamnyam.feature.workout.ui.exercisesearch

import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Exercise

/** @property bodyPartLocked 추천 화면의 유산소 자리처럼 부위를 바꿀 수 없다. 화면은 부위 칩을 숨긴다(S15P31E101-490) */
data class ExerciseSearchUiState(
    val keyword: String = "",
    val bodyPart: BodyPart? = null,
    val bodyPartLocked: Boolean = false,
    val exercises: List<Exercise> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val hasCatalog: Boolean = false,
    val notice: CatalogNotice? = null,
    val pendingSelectedExerciseId: Long? = null,
)

enum class CatalogNotice { FIRST_CONNECTION, CONNECTION, REFRESH_FAILED }
