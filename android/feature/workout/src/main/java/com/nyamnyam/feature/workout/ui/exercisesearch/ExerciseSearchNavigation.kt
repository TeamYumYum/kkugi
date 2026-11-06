package com.nyamnyam.feature.workout.ui.exercisesearch

import com.nyamnyam.feature.workout.data.model.BodyPart

/**
 * 호출 화면은 자기 SavedStateHandle에서 Long ID를 한 번 소비하고 카탈로그를 조회한다.
 * [ROUTE]로 가면 지금처럼 전체 부위로 열린다. 추천 화면은 [routeFor]로 처음 부위와 부위 고정을 넘긴다(S15P31E101-490).
 */
object ExerciseSearchNavigation {
    const val ROUTE = "exercise-search"
    const val RESULT_KEY = "workout.selectedExerciseId"
    const val ARG_BODY_PART = "bodyPart"
    const val ARG_LOCK_BODY_PART = "lockBodyPart"

    /** :app이 등록하는 경로. 두 인자는 선택이라 [ROUTE]만으로도 열린다 */
    const val PATTERN = "$ROUTE?$ARG_BODY_PART={$ARG_BODY_PART}&$ARG_LOCK_BODY_PART={$ARG_LOCK_BODY_PART}"

    fun routeFor(
        bodyPart: BodyPart,
        lockBodyPart: Boolean,
    ) = "$ROUTE?$ARG_BODY_PART=${bodyPart.name}&$ARG_LOCK_BODY_PART=$lockBodyPart"
}
