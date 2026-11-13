package com.nyamnyam.feature.workout.ui.workoutstart

/** 운동 탭 "오늘" 카드의 루틴 한 줄. "N종목 · M세트"를 적는다 */
data class RoutineChoice(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val setCount: Int,
)
