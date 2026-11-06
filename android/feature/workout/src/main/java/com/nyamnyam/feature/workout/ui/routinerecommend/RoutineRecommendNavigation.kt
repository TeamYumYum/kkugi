package com.nyamnyam.feature.workout.ui.routinerecommend

/** 루틴 추천 화면 경로(REQ-WORKOUT-32, S15P31E101-490). :app이 등록한다(ADR-05) */
object RoutineRecommendNavigation {
    const val ARG_TIMES_PER_WEEK = "timesPerWeek"
    const val ROUTE = "routine-recommend?$ARG_TIMES_PER_WEEK={$ARG_TIMES_PER_WEEK}"

    /** 추천 화면이 끝날 때 :app이 내 루틴 항목의 SavedStateHandle에 [RoutineRecommendResult] 이름을 둔다. 내 루틴이 한 번 소비한다 */
    const val RESULT_KEY = "workout.recommendResult"

    fun routeFor(timesPerWeek: Int) = "routine-recommend?$ARG_TIMES_PER_WEEK=$timesPerWeek"
}

/** SAVED 저장 성공, UNKNOWN 연결이 끊겨 저장됐는지 모름. 내 루틴은 UNKNOWN이면 서버 목록을 새로 받는다 */
enum class RoutineRecommendResult { SAVED, UNKNOWN }
