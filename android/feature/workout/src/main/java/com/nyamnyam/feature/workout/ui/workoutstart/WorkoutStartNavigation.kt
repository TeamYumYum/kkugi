package com.nyamnyam.feature.workout.ui.workoutstart

/**
 * 운동 시작 화면 경로. :app이 등록한다(ADR-05). 운동 탭의 "다른 운동으로 시작"으로 들어와 루틴으로 시작할지 빈 운동으로 시작할지 고른다.
 * 고른 운동을 시작하면 :app이 이 화면을 백스택에서 빼므로, 운동 화면에서 뒤로 가면 운동 탭으로 돌아간다.
 */
object WorkoutStartNavigation {
    const val ROUTE = "workout-start"

    /** 운동 탭 백스택 항목에 남기는 "끝내거나 버린 뒤 시작할 운동"([PendingStart.encode]) 키 */
    const val PENDING_START_KEY = "workout-pending-start"
}
