package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.toDraft
import com.nyamnyam.feature.workout.data.model.validate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 루틴 생성·편집·삭제(REQ-WORKOUT-02). 입력은 [RoutineDraft]로 들고, 저장 전에 서버와 같은 규칙으로 검증한다(D27).
 * 쓰기는 온라인에서만 되며 연결 실패는 안내하고 입력을 보존한다(D09). 의존성은 Repository 인터페이스만 받는다.
 */
@HiltViewModel
class RoutineEditorViewModel
    @Inject
    constructor(
        private val routineRepository: RoutineRepository,
        private val catalogRepository: ExerciseCatalogRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val routineId: Long? =
            savedStateHandle.get<Long>(RoutineEditorNavigation.ARG_ROUTINE_ID)?.takeIf { it != RoutineEditorNavigation.NEW_ROUTINE_ID }
        private val _uiState = MutableStateFlow(RoutineEditorUiState(isNew = routineId == null))
        val uiState: StateFlow<RoutineEditorUiState> = _uiState.asStateFlow()

        init {
            load()
        }

        /** 기존 루틴을 읽지 못했을 때 다시 읽는다(리뷰 D) */
        fun onRetryLoad() {
            if (_uiState.value.isLoading) return
            load()
        }

        private fun load() {
            _uiState.update { it.copy(isLoading = true, loadFailed = false, notice = null) }
            viewModelScope.launch {
                try {
                    val catalog = catalogRepository.searchExercises("", null).associateBy { it.id }
                    val routine = routineId?.let { routineRepository.getRoutine(it) }
                    _uiState.update {
                        when {
                            routineId == null -> it.copy(catalog = catalog, isLoading = false)
                            // 사본에 없는 루틴은 이 기기에서 이미 삭제가 확인된 것이다(D50). 목록으로 돌아가 안내한다
                            routine == null -> it.copy(catalog = catalog, isLoading = false, result = RoutineEditorResult.GONE)
                            else -> it.copy(catalog = catalog, draft = routine.toDraft(), routineId = routine.id, isLoading = false)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 기존 루틴을 읽지 못했으면 빈 초안으로 전체 교체(PUT)하지 않도록 편집을 막는다(리뷰 D)
                    _uiState.update { it.copy(isLoading = false, loadFailed = routineId != null, notice = RoutineEditorNotice.LOAD_FAILED) }
                }
            }
        }

        fun onNameChanged(name: String) = updateDraft { it.copy(name = name) }

        fun onRestChanged(
            exerciseIndex: Int,
            rest: String,
        ) = updateDraft { it.updateExercise(exerciseIndex) { exercise -> exercise.copy(restSeconds = rest) } }

        fun onTargetChanged(
            exerciseIndex: Int,
            setIndex: Int,
            field: DraftField,
            value: String,
        ) = updateDraft {
            it.updateTarget(exerciseIndex, setIndex) { target ->
                when (field) {
                    DraftField.WEIGHT -> target.copy(weightKg = value)
                    DraftField.REPS -> target.copy(reps = value)
                    DraftField.DURATION -> target.copy(durationSeconds = value)
                    else -> target
                }
            }
        }

        fun onAddSet(exerciseIndex: Int) =
            updateDraft { it.updateExercise(exerciseIndex) { exercise -> exercise.copy(targets = exercise.targets + SetTargetDraft()) } }

        /** 같은 목표의 세트를 바로 뒤에 추가한다(D15). 이후 수정은 그 세트에만 적용된다 */
        fun onCopySet(
            exerciseIndex: Int,
            setIndex: Int,
        ) = updateDraft { it.copySet(exerciseIndex, setIndex) }

        fun onRemoveSet(
            exerciseIndex: Int,
            setIndex: Int,
        ) = updateDraft { it.removeSet(exerciseIndex, setIndex) }

        fun onRemoveExercise(exerciseIndex: Int) = updateDraft { it.removeExercise(exerciseIndex) }

        /** 검색 화면(-95)이 돌려준 종목 ID. 카탈로그 사본의 기록 기준을 보존해 새 항목을 만든다(D24~D26). 사본에 없으면 추가하지 않는다 */
        fun onExerciseSelected(id: Long) {
            viewModelScope.launch {
                val exercise =
                    try {
                        catalogRepository.searchExercises("", null).find { it.id == id }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                if (exercise == null) {
                    _uiState.update { it.copy(notice = RoutineEditorNotice.EXERCISE_MISSING) }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        catalog = it.catalog + (exercise.id to exercise),
                        draft =
                            it.draft.copy(
                                exercises =
                                    it.draft.exercises +
                                        RoutineExerciseDraft(
                                            routineExerciseId = null,
                                            exerciseId = exercise.id,
                                            recordType = exercise.recordType,
                                            weightType = exercise.weightType,
                                        ),
                            ),
                        errors = it.errors.filter { error -> error.field != DraftField.EXERCISES },
                    )
                }
            }
        }

        fun onSave() {
            val state = _uiState.value
            if (state.isLoading || state.loadFailed || state.isSaving || state.isDeleting || state.result != null) return
            val errors = state.draft.validate()
            if (errors.isNotEmpty()) {
                _uiState.update { it.copy(errors = errors) }
                return
            }
            _uiState.update { it.copy(isSaving = true, errors = emptyList(), notice = null) }
            viewModelScope.launch {
                try {
                    if (routineId ==
                        null
                    ) {
                        routineRepository.createRoutine(state.draft)
                    } else {
                        routineRepository.replaceRoutine(routineId, state.draft)
                    }
                    _uiState.update { it.copy(result = RoutineEditorResult.SAVED) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 계약 404면 Repository가 사본을 지웠다. 승인된 흐름대로 목록으로 돌아가 안내한다(플랜 2.3장, 리뷰 E)
                    if (e.isNotFound()) {
                        _uiState.update { it.copy(result = RoutineEditorResult.GONE) }
                    } else {
                        _uiState.update { it.copy(notice = noticeOf(e)) }
                    }
                } finally {
                    _uiState.update { it.copy(isSaving = false) }
                }
            }
        }

        fun onDeleteRequested() {
            val state = _uiState.value
            if (routineId != null &&
                !state.isLoading &&
                !state.loadFailed &&
                state.result == null
            ) {
                _uiState.update { it.copy(showDeleteDialog = true) }
            }
        }

        fun onDeleteDismissed() = _uiState.update { it.copy(showDeleteDialog = false) }

        /** 삭제 확인 뒤 서버에 지운다. 이미 없다는 계약 404도 삭제된 것으로 본다(D50) */
        fun onDeleteConfirmed() {
            val id = routineId ?: return
            if (_uiState.value.isDeleting) return
            _uiState.update { it.copy(showDeleteDialog = false, isDeleting = true, notice = null) }
            viewModelScope.launch {
                try {
                    routineRepository.deleteRoutine(id)
                    _uiState.update { it.copy(result = RoutineEditorResult.DELETED) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e.isNotFound()) {
                        _uiState.update { it.copy(result = RoutineEditorResult.DELETED) }
                    } else {
                        _uiState.update { it.copy(notice = noticeOf(e)) }
                    }
                } finally {
                    _uiState.update { it.copy(isDeleting = false) }
                }
            }
        }

        fun onNoticeDismissed() = _uiState.update { it.copy(notice = null) }

        fun onResultConsumed() = _uiState.update { it.copy(result = null) }

        private fun updateDraft(transform: (RoutineDraft) -> RoutineDraft) = _uiState.update { it.copy(draft = transform(it.draft)) }

        /** 계약의 "없는 루틴" 코드만 삭제로 본다. 경로가 없는 서버의 맨 404는 일반 실패다 */
        private fun Exception.isNotFound() = this is ApiException && code == ROUTINE_NOT_FOUND

        private fun noticeOf(e: Exception): RoutineEditorNotice =
            when {
                e !is ApiException -> RoutineEditorNotice.SAVE_FAILED
                e.code == ApiException.NETWORK -> RoutineEditorNotice.CONNECTION
                e.code == EXERCISE_UNAVAILABLE -> RoutineEditorNotice.EXERCISE_UNAVAILABLE
                e.status == BAD_REQUEST -> RoutineEditorNotice.REJECTED
                else -> RoutineEditorNotice.SAVE_FAILED
            }

        private companion object {
            const val BAD_REQUEST = 400
            const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"
            const val EXERCISE_UNAVAILABLE = "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE"
        }
    }
