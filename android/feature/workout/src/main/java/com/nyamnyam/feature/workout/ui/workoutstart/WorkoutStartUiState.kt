package com.nyamnyam.feature.workout.ui.workoutstart

import com.nyamnyam.feature.workout.ui.workouthome.TodayTile

/**
 * [WorkoutStartScreen]이 그리는 불변 상태. 모두 폰 사본에서 읽으므로 오프라인에서도 보인다(ADR-0014·0023).
 *
 * @property isLoading 사본을 아직 한 번도 읽지 못했다
 * @property loadFailed 사본을 한 번도 읽지 못하고 읽기가 실패했다. 다시 시도를 보인다
 * @property active 진행 중 세션. 있으면 맨 위에 진행 중 줄을 두고, 다른 운동의 시작은 W27 시트를 연다(한 폰에 진행 중 운동 하나)
 * @property todaySchedule 오늘 예정했고 아직 하지 않은 일정. 맨 위에 "오늘 일정"으로 보인다
 * @property routines 사본의 루틴 전부. 루틴 ID 오름차순이다
 */
data class WorkoutStartUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val active: TodayTile.Active? = null,
    val todaySchedule: TodayTile.Scheduled? = null,
    val routines: List<RoutineChoice> = emptyList(),
)

/** 루틴 목록의 한 줄. "N종목 · M세트"를 적는다 */
data class RoutineChoice(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val setCount: Int,
)
