package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.workout.TodayWorkout

/**
 * 위젯을 눌렀을 때 앱에 넘기는 목적지 이름(플랜 S15P31E101-448 D10, ADR-0032 결정 5).
 * 위젯은 이 값만 런처 Intent의 extra에 싣는다. 토큰과 회원 정보는 싣지 않는다. `:app`이 이 값을 경로로 바꾼다.
 */
object HomeWidgetDestination {
    /** Intent extra 이름 */
    const val EXTRA = "com.nyamnyam.widget.DESTINATION"

    /** 앱 홈 */
    const val HOME = "home"

    /** 홈 위의 식사 사진 화면 */
    const val MEAL_PHOTO = "meal-photo"

    /** 운동 탭(S15P31E101-449 D7) */
    const val WORKOUT = "workout"

    /** 운동 탭 위의 진행 중 운동 화면(S15P31E101-449 D7) */
    const val WORKOUT_SESSION = "workout-session"

    /** 운동 칸을 눌렀을 때의 목적지. 진행 중이면 그 운동을 이어 하고, 아니면 운동 탭을 연다. 위젯은 운동을 시작하지 않는다 */
    fun forWorkout(workout: TodayWorkout?): String = if (workout is TodayWorkout.InProgress) WORKOUT_SESSION else WORKOUT
}
