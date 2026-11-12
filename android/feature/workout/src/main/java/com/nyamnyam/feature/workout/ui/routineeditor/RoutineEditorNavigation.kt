package com.nyamnyam.feature.workout.ui.routineeditor

/**
 * 루틴 편집 화면 경로. :app이 등록한다(ADR-05). 루틴 ID가 없거나 음수면 새 루틴이다.
 * 종목 추가는 검색 화면을 복수 선택([com.nyamnyam.feature.workout.ui.exercisesearch.ExerciseSearchNavigation.MULTI_ROUTE])으로 열고,
 * 고른 순서의 ID 목록(`LongArray`)을 [com.nyamnyam.feature.workout.ui.exercisesearch.ExerciseSearchNavigation.RESULT_IDS_KEY]로 받는다(S15P31E101-645).
 */
object RoutineEditorNavigation {
    const val ARG_ROUTINE_ID = "routineId"
    const val NEW_ROUTINE_ID = -1L
    const val ROUTE = "routine-editor?$ARG_ROUTINE_ID={$ARG_ROUTINE_ID}"

    fun routeFor(routineId: Long?) = "routine-editor?$ARG_ROUTINE_ID=${routineId ?: NEW_ROUTINE_ID}"
}
