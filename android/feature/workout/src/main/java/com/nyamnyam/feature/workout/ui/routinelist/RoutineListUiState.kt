package com.nyamnyam.feature.workout.ui.routinelist

import com.nyamnyam.feature.workout.data.model.Routine

/** [RoutineListScreen]이 그리는 불변 상태. 목록은 폰 사본이며 루틴 ID 오름차순이다 */
data class RoutineListUiState(
    val routines: List<Routine> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val notice: RoutineListNotice? = null,
)

/** CONNECTION은 연결 실패(NETWORK), REFRESH_FAILED는 그 밖의 갱신 실패다. 둘 다 사본은 그대로다(D32). GONE은 편집 중 서버가 없다고 답해 돌아온 경우다(D50) */
enum class RoutineListNotice { CONNECTION, REFRESH_FAILED, GONE }
