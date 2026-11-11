package com.nyamnyam.feature.workout.ui.routineeditor

import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RoutineDraft

/**
 * [RoutineEditorScreen]이 그리는 불변 상태.
 *
 * @property routineId 사본에서 정상적으로 읽은 기존 루틴의 ID. 새 루틴이거나 아직 읽지 못했으면 null이다. 시작 진입점이 이 값을 넘긴다(리뷰 B)
 * @property catalog 카탈로그 사본에서 찾은 종목. 초안의 exerciseId가 여기 없으면 제공 중단 종목으로 표시한다(D33)
 * @property loadFailed 기존 루틴을 읽지 못했다. 빈 초안으로 전체 교체하지 않도록 편집·저장을 막고 재시도만 둔다(리뷰 D)
 * @property result 저장·삭제가 끝났거나 루틴이 없어졌다(GONE). Route가 한 번 소비해 목록으로 돌아간다
 * @property openedExerciseIndex 세트를 고치려고 연 종목의 순번. null이면 종목 목록을 보인다(W3, S15P31E101-645)
 */
data class RoutineEditorUiState(
    val isNew: Boolean = true,
    val routineId: Long? = null,
    val draft: RoutineDraft = RoutineDraft(),
    val catalog: Map<Long, Exercise> = emptyMap(),
    val errors: List<DraftError> = emptyList(),
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val isLoadingRecent: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val notice: RoutineEditorNotice? = null,
    val result: RoutineEditorResult? = null,
    val openedExerciseIndex: Int? = null,
) {
    fun error(
        field: DraftField,
        exerciseIndex: Int = -1,
        setIndex: Int = -1,
    ): Boolean = errors.any { it.field == field && it.exerciseIndex == exerciseIndex && it.setIndex == setIndex }
}

/**
 * CONNECTION 연결 실패(D09 온라인 전용), REJECTED 서버가 입력을 거절(400), EXERCISE_UNAVAILABLE 새 종목이 중단·없음(400),
 * EXERCISE_MISSING 선택한 종목이 카탈로그 사본에 없음, LOAD_FAILED 사본을 읽지 못함, SAVE_FAILED 그 밖의 실패,
 * RECENT_NONE 불러올 최근 기록 없음, RECENT_FAILED 최근 기록 조회 실패, RECENT_PHONE_ONLY 서버를 못 읽어 폰 기록만 확인함(채웠든 없든)(D51, S15P31E101-491)
 */
enum class RoutineEditorNotice {
    CONNECTION,
    REJECTED,
    EXERCISE_UNAVAILABLE,
    EXERCISE_MISSING,
    LOAD_FAILED,
    SAVE_FAILED,
    RECENT_NONE,
    RECENT_FAILED,
    RECENT_PHONE_ONLY,
}

/** GONE은 서버가 `WORKOUT_ROUTINE_NOT_FOUND`로 답했거나 사본에 없는 루틴이다. 사본에서 지워졌고 목록이 안내한다(D50, 리뷰 E) */
enum class RoutineEditorResult { SAVED, DELETED, GONE }
