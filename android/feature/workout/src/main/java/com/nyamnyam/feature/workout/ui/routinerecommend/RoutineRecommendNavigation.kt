package com.nyamnyam.feature.workout.ui.routinerecommend

/** 루틴 추천 화면 경로(REQ-WORKOUT-32, S15P31E101-490). :app이 등록한다(ADR-05) */
object RoutineRecommendNavigation {
    const val ARG_TIMES_PER_WEEK = "timesPerWeek"
    const val ROUTE = "routine-recommend?$ARG_TIMES_PER_WEEK={$ARG_TIMES_PER_WEEK}"

    /** 추천 화면이 끝날 때 :app이 추천을 연 항목의 SavedStateHandle에 [RoutineRecommendResult] 이름을 둔다. 연 화면이 한 번 소비한다 */
    const val RESULT_KEY = "workout.recommendResult"

    /**
     * [RESULT_KEY]와 함께 두는 가져온 루틴 수(Int). 서버가 저장을 확인했을 때만 둔다.
     * 연 화면은 이 값을 한 번 꺼내 [recommendImportedMessage]로 "루틴 N개를 가져왔어요" 알림을 띄운다
     */
    const val RESULT_COUNT_KEY = "workout.recommendSavedCount"

    fun routeFor(timesPerWeek: Int) = "routine-recommend?$ARG_TIMES_PER_WEEK=$timesPerWeek"
}

/** SAVED 저장 성공, UNKNOWN 저장됐는지 모르거나 사본을 새로 받아야 함. 내 루틴은 UNKNOWN이면 서버 목록을 새로 받는다 */
enum class RoutineRecommendResult { SAVED, UNKNOWN }
