package com.nyamnyam.feature.workout.ui.exercisesearch

import android.net.Uri
import com.nyamnyam.feature.workout.data.model.BodyPart

/**
 * 호출 화면은 자기 SavedStateHandle에서 Long ID를 한 번 소비하고 카탈로그를 조회한다.
 * [ROUTE]로 가면 지금처럼 전체 부위로 열린다. 추천 화면은 [routeFor]로 처음 부위와 부위 고정을 넘긴다(S15P31E101-490).
 * 루틴 편집은 [MULTI_ROUTE]로 열어 여러 종목을 고르고, 고른 순서의 ID 목록을 [RESULT_IDS_KEY]로 받는다(W4, S15P31E101-645).
 * 추천 화면의 "다른 종목으로 바꾸기"는 [swapRouteFor]로 열어 바꾸기 모드(W45)로 고른다. 결과는 [RESULT_KEY]의 ID 하나다.
 */
object ExerciseSearchNavigation {
    const val ROUTE = "exercise-search"
    const val RESULT_KEY = "workout.selectedExerciseId"

    /** 복수 선택 결과. 값은 고른 순서의 `LongArray`다 */
    const val RESULT_IDS_KEY = "workout.selectedExerciseIds"
    const val ARG_BODY_PART = "bodyPart"
    const val ARG_LOCK_BODY_PART = "lockBodyPart"
    const val ARG_MULTI_SELECT = "multiSelect"

    /** 바꾸기 모드(W45)의 루틴 이름. 없으면 맥락 줄에 루틴 이름을 적지 않는다 */
    const val ARG_ROUTINE_NAME = "routineName"

    /** 바꾸기 모드(W45)의 지금 종목 ID. [NO_EXERCISE_ID]가 아니면 바꾸기 모드다 */
    const val ARG_CURRENT_EXERCISE_ID = "currentExerciseId"

    /** 바꾸기 모드(W45)의 지금 종목 이름. 카탈로그에서 찾지 못할 때 맥락 줄에 쓴다 */
    const val ARG_CURRENT_EXERCISE_NAME = "currentExerciseName"
    const val NO_EXERCISE_ID = -1L

    /** :app이 등록하는 경로. 인자는 모두 선택이라 [ROUTE]만으로도 열린다 */
    const val PATTERN =
        "$ROUTE?$ARG_BODY_PART={$ARG_BODY_PART}&$ARG_LOCK_BODY_PART={$ARG_LOCK_BODY_PART}&$ARG_MULTI_SELECT={$ARG_MULTI_SELECT}" +
            "&$ARG_ROUTINE_NAME={$ARG_ROUTINE_NAME}&$ARG_CURRENT_EXERCISE_ID={$ARG_CURRENT_EXERCISE_ID}" +
            "&$ARG_CURRENT_EXERCISE_NAME={$ARG_CURRENT_EXERCISE_NAME}"

    /** 여러 종목을 골라 "N개 추가"로 한 번에 돌려준다 */
    const val MULTI_ROUTE = "$ROUTE?$ARG_MULTI_SELECT=true"

    fun routeFor(
        bodyPart: BodyPart,
        lockBodyPart: Boolean,
    ) = "$ROUTE?$ARG_BODY_PART=${bodyPart.name}&$ARG_LOCK_BODY_PART=$lockBodyPart"

    /**
     * 바꾸기 모드(W45). 지금 종목은 "지금"으로 표시하고 고를 수 없다. 하나를 고르고 "{이름}으로 바꾸기"를 눌러야 [RESULT_KEY]로 돌려준다.
     * [lockBodyPart]면 부위 칩을 [bodyPart]에 고정하고 다른 부위는 흐리게 막는다
     */
    fun swapRouteFor(
        bodyPart: BodyPart,
        lockBodyPart: Boolean,
        routineName: String?,
        currentExerciseId: Long,
        currentExerciseName: String?,
    ): String =
        buildString {
            append(routeFor(bodyPart, lockBodyPart))
            append("&$ARG_CURRENT_EXERCISE_ID=$currentExerciseId")
            if (routineName != null) append("&$ARG_ROUTINE_NAME=${Uri.encode(routineName)}")
            if (currentExerciseName != null) append("&$ARG_CURRENT_EXERCISE_NAME=${Uri.encode(currentExerciseName)}")
        }
}
