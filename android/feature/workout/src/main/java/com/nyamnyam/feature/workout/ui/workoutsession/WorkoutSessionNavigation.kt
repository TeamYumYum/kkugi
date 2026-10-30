package com.nyamnyam.feature.workout.ui.workoutsession

/**
 * 운동 진행 화면 경로. :app이 등록한다(ADR-05). 루틴 ID가 있으면 그 루틴으로, 없으면 자유 운동으로 시작한다.
 * 일정 ID가 있으면 그 일정 사본의 루틴으로 시작하고 출처에 일정을 남긴다(S15P31E101-119).
 * [ARG_RESUME]가 true면 시작하지 않고 진행 중 세션만 연다. 어느 경우든 진행 중 세션이 있으면 그것을 연다(D19).
 * [ARG_ACTION]이 있으면 진행 중 세션만 열고 끝내기·취소 확인을 바로 띄운다(S15P31E101-365).
 * [ARG_SESSION_ID]는 사용자가 고른 세션이다. 열어 본 진행 중 세션이 다르면 확인을 띄우지 않는다(리뷰 F1).
 * 종목 추가 결과는 검색 화면의 키([com.nyamnyam.feature.workout.ui.exercisesearch.ExerciseSearchNavigation.RESULT_KEY])로 받는다.
 */
object WorkoutSessionNavigation {
    const val ARG_ROUTINE_ID = "routineId"
    const val ARG_RESUME = "resume"
    const val ARG_SCHEDULE_ID = "scheduleId"
    const val ARG_ACTION = "action"
    const val ACTION_FINISH = "finish"
    const val ACTION_CANCEL = "cancel"
    const val ARG_SESSION_ID = "sessionId"
    const val NO_ROUTINE_ID = -1L
    const val NO_SCHEDULE_ID = -1L
    const val ROUTE =
        "workout-session?$ARG_ROUTINE_ID={$ARG_ROUTINE_ID}&$ARG_RESUME={$ARG_RESUME}&$ARG_SCHEDULE_ID={$ARG_SCHEDULE_ID}&$ARG_ACTION={$ARG_ACTION}&$ARG_SESSION_ID={$ARG_SESSION_ID}"
    const val FREE_ROUTE = "workout-session?$ARG_ROUTINE_ID=$NO_ROUTINE_ID&$ARG_RESUME=false"
    const val RESUME_ROUTE = "workout-session?$ARG_ROUTINE_ID=$NO_ROUTINE_ID&$ARG_RESUME=true"

    fun routeForRoutine(routineId: Long) = "workout-session?$ARG_ROUTINE_ID=$routineId&$ARG_RESUME=false"

    fun finishRoute(clientId: String) = "$RESUME_ROUTE&$ARG_ACTION=$ACTION_FINISH&$ARG_SESSION_ID=$clientId"

    fun cancelRoute(clientId: String) = "$RESUME_ROUTE&$ARG_ACTION=$ACTION_CANCEL&$ARG_SESSION_ID=$clientId"

    fun routeForSchedule(scheduleId: Long) = "workout-session?$ARG_RESUME=false&$ARG_SCHEDULE_ID=$scheduleId"
}
