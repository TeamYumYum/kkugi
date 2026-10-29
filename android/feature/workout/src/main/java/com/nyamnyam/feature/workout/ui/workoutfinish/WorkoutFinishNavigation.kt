package com.nyamnyam.feature.workout.ui.workoutfinish

/** 운동 완료 화면 경로. :app이 등록한다(ADR-05). 끝낸 세션의 clientId를 받는다(S15P31E101-102) */
object WorkoutFinishNavigation {
    const val ARG_CLIENT_ID = "clientId"
    const val ROUTE = "workout-finish/{$ARG_CLIENT_ID}"

    fun route(clientId: String) = "workout-finish/$clientId"
}
