package com.nyamnyam.feature.workout.ui.exercisesearch

import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Exercise

/**
 * @property bodyPartLocked 추천 화면의 유산소 자리처럼 부위를 바꿀 수 없다. 화면은 부위 칩을 숨긴다(S15P31E101-490)
 * @property multiSelect 줄을 누르면 고르기만 하고 "N개 추가"로 한 번에 돌려준다(W4, S15P31E101-645)
 * @property selectedIds 복수 선택에서 고른 순서의 ID. 검색어나 부위를 바꿔도 남는다
 * @property pendingSelectedExerciseIds 복수 선택 결과를 돌려주라는 한 번짜리 이벤트
 */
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
    val multiSelect: Boolean = false,
    val selectedIds: List<Long> = emptyList(),
    val pendingSelectedExerciseIds: List<Long>? = null,
)

enum class CatalogNotice { FIRST_CONNECTION, CONNECTION, REFRESH_FAILED }
