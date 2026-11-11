package com.nyamnyam.feature.workout.ui.exercisesearch

import com.nyamnyam.feature.workout.data.model.BodyPart

/**
 * 호출 화면은 자기 SavedStateHandle에서 Long ID를 한 번 소비하고 카탈로그를 조회한다.
 * [ROUTE]로 가면 지금처럼 전체 부위로 열린다. 추천 화면은 [routeFor]로 처음 부위와 부위 고정을 넘긴다(S15P31E101-490).
 * 루틴 편집은 [MULTI_ROUTE]로 열어 여러 종목을 고르고, 고른 순서의 ID 목록을 [RESULT_IDS_KEY]로 받는다(W4, S15P31E101-645).
 */
object ExerciseSearchNavigation {
    const val ROUTE = "exercise-search"
    const val RESULT_KEY = "workout.selectedExerciseId"

    /** 복수 선택 결과. 값은 고른 순서의 `LongArray`다 */
    const val RESULT_IDS_KEY = "workout.selectedExerciseIds"
    const val ARG_BODY_PART = "bodyPart"
    const val ARG_LOCK_BODY_PART = "lockBodyPart"
    const val ARG_MULTI_SELECT = "multiSelect"

    /** :app이 등록하는 경로. 인자는 모두 선택이라 [ROUTE]만으로도 열린다 */
    const val PATTERN =
        "$ROUTE?$ARG_BODY_PART={$ARG_BODY_PART}&$ARG_LOCK_BODY_PART={$ARG_LOCK_BODY_PART}&$ARG_MULTI_SELECT={$ARG_MULTI_SELECT}"

    /** 여러 종목을 골라 "N개 추가"로 한 번에 돌려준다 */
    const val MULTI_ROUTE = "$ROUTE?$ARG_MULTI_SELECT=true"

    fun routeFor(
        bodyPart: BodyPart,
        lockBodyPart: Boolean,
    ) = "$ROUTE?$ARG_BODY_PART=${bodyPart.name}&$ARG_LOCK_BODY_PART=$lockBodyPart"
}
