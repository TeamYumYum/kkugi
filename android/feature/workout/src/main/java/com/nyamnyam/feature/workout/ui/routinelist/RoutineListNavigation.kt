package com.nyamnyam.feature.workout.ui.routinelist

/** 루틴 목록 화면 경로. :app이 등록한다(ADR-05) */
object RoutineListNavigation {
    const val ROUTE = "routine-list"

    /** 편집 화면이 계약 404로 돌아올 때 :app이 목록 항목의 SavedStateHandle에 true로 둔다. 목록이 한 번 소비한다 */
    const val GONE_KEY = "workout.routineGone"

    /** 편집 화면이 새 루틴을 저장하고 돌아올 때 :app이 true로 둔다. 목록이 한 번 소비해 주간 목표가 없으면 선택 시트를 연다 */
    const val CREATED_KEY = "workout.routineCreated"
}
