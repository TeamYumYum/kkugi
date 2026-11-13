package com.nyamnyam.feature.workout.ui.workoutstart

/**
 * 운동 시작 경로 상수. 운동 시작 화면은 지웠고(S15P31E101-670), 일정 화면의 W27이 고른 새 운동을
 * 운동 탭 백스택 항목에 남기는 키만 둔다. :app이 남기고 운동 탭이 꺼낸다.
 */
object WorkoutStartNavigation {
    /** 운동 탭 백스택 항목에 남기는 "끝내거나 버린 뒤 시작할 운동"([PendingStart.encode]) 키 */
    const val PENDING_START_KEY = "workout-pending-start"
}
