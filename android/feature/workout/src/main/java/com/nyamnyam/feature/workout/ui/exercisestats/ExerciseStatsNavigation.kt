package com.nyamnyam.feature.workout.ui.exercisestats

/**
 * 운동별 기록 화면 경로(화면 설계 2 W53-W57). :app이 등록한다(ADR-05).
 * [PICK_ROUTE]는 운동 고르기(W53, 기록 목록 "운동별"), [ROUTE]는 한 운동의 변화와 현재 PR(W54-W57)이다
 */
object ExerciseStatsNavigation {
    const val PICK_ROUTE = "workout-exercise-stats"
    const val ARG_EXERCISE_ID = "exerciseId"
    const val ROUTE = "workout-exercise-stats/{$ARG_EXERCISE_ID}"

    fun route(exerciseId: Long) = "workout-exercise-stats/$exerciseId"
}
