package com.nyamnyam.feature.workout.ui.routineeditor

import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import java.time.LocalDate

/**
 * [RoutineEditorScreen]이 그리는 불변 상태.
 *
 * @property routineId 사본에서 정상적으로 읽은 기존 루틴의 ID. 새 루틴이거나 아직 읽지 못했으면 null이다. 시작 진입점이 이 값을 넘긴다(리뷰 B)
 * @property catalog 카탈로그 사본에서 찾은 종목. 초안의 exerciseId가 여기 없으면 제공 중단 종목으로 표시한다(D33)
 * @property loadFailed 기존 루틴을 읽지 못했다. 빈 초안으로 전체 교체하지 않도록 편집·저장을 막고 재시도만 둔다(리뷰 D)
 * @property result 저장·삭제가 끝났거나 루틴이 없어졌다(GONE). Route가 한 번 소비해 목록으로 돌아간다
 * @property openedExerciseIndex 세트 목표를 고치려고 연 종목의 순번(W21). null이면 루틴 편집(W3′)을 보인다
 * @property savedDraft 마지막으로 읽거나 저장한 초안. [draft]와 다르면 저장하지 않은 수정이 있다
 * @property startRoutine 이 루틴으로 운동을 시작하라는 한 번짜리 이벤트. 값은 루틴 ID다. 수정이 있었으면 저장을 마친 뒤에 생긴다
 * @property showDiscardDialog 저장하지 않은 수정이 있는 채 뒤로 가려 해서 버릴지 묻는 중이다
 * @property showOfflineStartDialog "바로 시작" 전 저장이 연결 실패로 막혀, 저장된 루틴으로 시작할지 묻는 중이다
 * @property today 일정 줄과 날짜 고르기의 오늘(한국 날짜)
 * @property upcomingDates 이 루틴의 아직 하지 않은 일정 날짜(오늘 이후). "일정" 줄은 첫 날짜를, 삭제 확인은 전부를 적는다(W20)
 * @property dates 일정에 넣을 날짜를 고르는 시트(W22c). null이면 닫혀 있다
 * @property scheduledDates 일정을 넣었다는 한 번짜리 알림. 값은 넣은 날짜다
 * @property removed 방금 뺀 종목. 루틴 편집 아래 "되돌리기" 알림에 쓴다(W21 "종목 빼기")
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
    val savedDraft: RoutineDraft = RoutineDraft(),
    val startRoutine: Long? = null,
    val showDiscardDialog: Boolean = false,
    val showOfflineStartDialog: Boolean = false,
    val today: LocalDate? = null,
    val upcomingDates: List<LocalDate> = emptyList(),
    val dates: RoutineDatesState? = null,
    val scheduledDates: List<LocalDate>? = null,
    val removed: RemovedExercise? = null,
) {
    /**
     * 저장하지 않은 수정이 있다. 루틴을 읽지 못했으면 고칠 수 없으므로 수정이 없다고 본다.
     * "바로 시작"은 이때 먼저 저장하고, 뒤로 가기는 버릴지 묻는다. 고친 목표가 시작한 운동에서 빠지지 않게 하기 위해서다
     */
    val isDirty: Boolean get() = !isLoading && !loadFailed && draft != savedDraft

    fun error(
        field: DraftField,
        exerciseIndex: Int = -1,
        setIndex: Int = -1,
    ): Boolean = errors.any { it.field == field && it.exerciseIndex == exerciseIndex && it.setIndex == setIndex }
}

/** 뺀 종목과 원래 순번. 되돌리면 그 자리에 다시 넣는다 */
data class RemovedExercise(
    val index: Int,
    val exercise: RoutineExerciseDraft,
)

/**
 * CONNECTION 저장 중 연결 실패(D09 온라인 전용), REJECTED 서버가 입력을 거절(400), EXERCISE_UNAVAILABLE 새 종목이 중단·없음(400),
 * EXERCISE_MISSING 선택한 종목이 카탈로그 사본에 없음, LOAD_FAILED 사본을 읽지 못함, SAVE_FAILED 그 밖의 저장 실패,
 * DELETE_CONNECTION·DELETE_FAILED 삭제 실패(연결·그 밖), RECENT_LOADED 최근 기록으로 채움,
 * RECENT_NONE 불러올 최근 기록 없음, RECENT_FAILED 최근 기록 조회 실패, RECENT_PHONE_ONLY 서버를 못 읽어 폰 기록만 확인함(채웠든 없든)(D51, S15P31E101-491)
 */
enum class RoutineEditorNotice {
    CONNECTION,
    REJECTED,
    EXERCISE_UNAVAILABLE,
    EXERCISE_MISSING,
    LOAD_FAILED,
    SAVE_FAILED,
    DELETE_CONNECTION,
    DELETE_FAILED,
    RECENT_LOADED,
    RECENT_NONE,
    RECENT_FAILED,
    RECENT_PHONE_ONLY,
}

/** GONE은 서버가 `WORKOUT_ROUTINE_NOT_FOUND`로 답했거나 사본에 없는 루틴이다. 사본에서 지워졌고 목록이 안내한다(D50, 리뷰 E) */
enum class RoutineEditorResult { SAVED, DELETED, GONE }
