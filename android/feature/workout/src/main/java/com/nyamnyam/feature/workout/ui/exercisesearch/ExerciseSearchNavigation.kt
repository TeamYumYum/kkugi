package com.nyamnyam.feature.workout.ui.exercisesearch

/** 호출 화면은 자기 SavedStateHandle에서 Long ID를 한 번 소비하고 카탈로그를 조회한다. */
object ExerciseSearchNavigation {
    const val ROUTE = "exercise-search"
    const val RESULT_KEY = "workout.selectedExerciseId"
}
