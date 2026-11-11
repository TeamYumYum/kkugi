package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.applyRecord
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
        private val sessionRepository: WorkoutSessionRepository,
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

        /** 종목을 빼면 열린 종목의 순번을 맞춘다. 연 종목을 뺐으면 목록으로 돌아간다 */
        fun onRemoveExercise(exerciseIndex: Int) =
            _uiState.update {
                val opened = it.openedExerciseIndex
                it.copy(
                    draft = it.draft.removeExercise(exerciseIndex),
                    openedExerciseIndex =
                        when {
                            opened == null || opened < exerciseIndex -> opened
                            opened == exerciseIndex -> null
                            else -> opened - 1
                        },
                )
            }

        /** 종목 줄을 눌러 세트를 고친다(W3). 없는 순번이면 무시한다 */
        fun onOpenExercise(exerciseIndex: Int) =
            _uiState.update {
                if (exerciseIndex in it.draft.exercises.indices) it.copy(openedExerciseIndex = exerciseIndex) else it
            }

        fun onCloseExercise() = _uiState.update { it.copy(openedExerciseIndex = null) }

        /** 검색 화면(-95)이 돌려준 종목 ID 하나. [onExercisesSelected]와 같다 */
        fun onExerciseSelected(id: Long) = onExercisesSelected(listOf(id))

        /**
         * 검색 화면이 돌려준 종목 ID들(W4 복수 선택, S15P31E101-645). 고른 순서대로 뒤에 더한다.
         * 카탈로그 사본의 기록 기준을 보존해 새 항목을 만든다(D24~D26). 사본에 없는 ID는 빼고 안내한다
         */
        fun onExercisesSelected(ids: List<Long>) {
            if (ids.isEmpty()) return
            viewModelScope.launch {
                val catalog =
                    try {
                        catalogRepository.searchExercises("", null).associateBy { it.id }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyMap()
                    }
                val found = ids.mapNotNull { catalog[it] }
                _uiState.update {
                    it.copy(
                        catalog = it.catalog + found.associateBy { exercise -> exercise.id },
                        draft =
                            it.draft.copy(
                                exercises =
                                    it.draft.exercises +
                                        found.map { exercise ->
                                            RoutineExerciseDraft(
                                                routineExerciseId = null,
                                                exerciseId = exercise.id,
                                                recordType = exercise.recordType,
                                                weightType = exercise.weightType,
                                            )
                                        },
                            ),
                        errors = if (found.isEmpty()) it.errors else it.errors.filter { error -> error.field != DraftField.EXERCISES },
                        notice = if (found.size < ids.size) RoutineEditorNotice.EXERCISE_MISSING else it.notice,
                    )
                }
            }
        }

        fun onSave() {
            val state = _uiState.value
            // 최근 기록을 불러오는 중이면 채우기 전 초안을 저장하지 않도록 막는다(S15P31E101-491)
            if (state.isLoading ||
                state.loadFailed ||
                state.isSaving ||
                state.isDeleting ||
                state.isLoadingRecent ||
                state.result != null
            ) {
                return
            }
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

        /**
         * 종목마다 마지막으로 수행한 세션(D30)의 기록으로 초안의 무게와 세트를 채운다(D51, S15P31E101-491 결정 12). 저장하지 않는다.
         * 세트는 그 세션의 세트 번호로 대응한다. 결과는 응답이 온 시점의 초안에 적용한다(결정 10)
         */
        fun onLoadRecent() {
            val state = _uiState.value
            if (state.isLoading ||
                state.loadFailed ||
                state.isSaving ||
                state.isDeleting ||
                state.isLoadingRecent ||
                state.result != null
            ) {
                return
            }
            val ids =
                state.draft.exercises
                    .map { it.exerciseId }
                    .toSet()
            _uiState.update { it.copy(isLoadingRecent = true, notice = null) }
            viewModelScope.launch {
                try {
                    val last = sessionRepository.getLastPerformed(ids)
                    // 건너뛴 종목의 기록은 쓰지 않는다(결정 2)
                    val records = last.exercises.filterValues { !it.skipped }
                    _uiState.update {
                        if (records.isEmpty()) {
                            // 서버를 못 읽었으면 서버에는 기록이 있을 수 있다. 오프라인 한계를 알린다(D30, 리뷰 F1)
                            it.copy(
                                notice = if (last.serverChecked) RoutineEditorNotice.RECENT_NONE else RoutineEditorNotice.RECENT_PHONE_ONLY,
                            )
                        } else {
                            it.copy(
                                draft =
                                    it.draft.copy(
                                        exercises =
                                            it.draft.exercises.map { exercise ->
                                                records[exercise.exerciseId]?.let { record ->
                                                    exercise.applyRecord(record) { set -> set.setNo }
                                                }
                                                    ?: exercise
                                            },
                                    ),
                                notice = if (last.serverChecked) null else RoutineEditorNotice.RECENT_PHONE_ONLY,
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 조회 중 회원이 바뀌었거나(MemberChangedException) 폰 기록을 읽지 못했다. 초안은 그대로 둔다(결정 11)
                    _uiState.update { it.copy(notice = RoutineEditorNotice.RECENT_FAILED) }
                } finally {
                    _uiState.update { it.copy(isLoadingRecent = false) }
                }
            }
        }

        fun onDeleteRequested() {
            val state = _uiState.value
            if (routineId != null &&
                !state.isLoading &&
                !state.loadFailed &&
                !state.isLoadingRecent &&
                state.result == null
            ) {
                _uiState.update { it.copy(showDeleteDialog = true) }
            }
        }

        fun onDeleteDismissed() = _uiState.update { it.copy(showDeleteDialog = false) }

        /** 삭제 확인 뒤 서버에 지운다. 이미 없다는 계약 404도 삭제된 것으로 본다(D50) */
        fun onDeleteConfirmed() {
            val id = routineId ?: return
            if (_uiState.value.isDeleting || _uiState.value.isLoadingRecent) return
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
