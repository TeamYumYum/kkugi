package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.applyRecord
import com.nyamnyam.feature.workout.data.model.scheduleToday
import com.nyamnyam.feature.workout.data.model.toDraft
import com.nyamnyam.feature.workout.data.model.validate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * 루틴 생성·편집·삭제(REQ-WORKOUT-02). 입력은 [RoutineDraft]로 들고, 저장 전에 서버와 같은 규칙으로 검증한다(D27).
 * 쓰기는 온라인에서만 되며 연결 실패는 안내하고 입력을 보존한다(D09). 의존성은 Repository 인터페이스만 받는다.
 */
@HiltViewModel
class RoutineEditorViewModel
    internal constructor(
        private val routineRepository: RoutineRepository,
        private val catalogRepository: ExerciseCatalogRepository,
        private val sessionRepository: WorkoutSessionRepository,
        private val scheduleRepository: WorkoutScheduleRepository,
        savedStateHandle: SavedStateHandle,
        private val clock: Clock,
    ) : ViewModel() {
        @Inject
        constructor(
            routineRepository: RoutineRepository,
            catalogRepository: ExerciseCatalogRepository,
            sessionRepository: WorkoutSessionRepository,
            scheduleRepository: WorkoutScheduleRepository,
            savedStateHandle: SavedStateHandle,
        ) : this(routineRepository, catalogRepository, sessionRepository, scheduleRepository, savedStateHandle, Clock.systemUTC())

        private val routineId: Long? =
            savedStateHandle.get<Long>(RoutineEditorNavigation.ARG_ROUTINE_ID)?.takeIf { it != RoutineEditorNavigation.NEW_ROUTINE_ID }
        private val _uiState = MutableStateFlow(RoutineEditorUiState(isNew = routineId == null, today = clock.scheduleToday()))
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
                            else -> {
                                val draft = routine.toDraft()
                                it.copy(catalog = catalog, draft = draft, savedDraft = draft, routineId = routine.id, isLoading = false)
                            }
                        }
                    }
                    if (routine != null) loadUpcoming(routine.id)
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

        /**
         * 종목을 빼면 열린 종목의 순번을 맞춘다. 연 종목을 뺐으면 목록으로 돌아간다.
         * 뺀 종목은 "되돌리기"를 위해 남긴다. 루틴을 저장해야 반영된다(W21 "종목 빼기")
         */
        fun onRemoveExercise(exerciseIndex: Int) =
            _uiState.update {
                val opened = it.openedExerciseIndex
                val removed = it.draft.exercises.getOrNull(exerciseIndex) ?: return@update it
                it.copy(
                    removed = RemovedExercise(exerciseIndex, removed),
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

        /** 방금 뺀 종목을 원래 자리에 다시 넣는다 */
        fun onUndoRemove() =
            _uiState.update {
                val removed = it.removed ?: return@update it
                val exercises = it.draft.exercises.toMutableList()
                exercises.add(removed.index.coerceIn(0, exercises.size), removed.exercise)
                it.copy(draft = it.draft.copy(exercises = exercises), removed = null)
            }

        fun onRemovedDismissed() = _uiState.update { it.copy(removed = null) }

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

        fun onSave() = save(startAfter = false)

        /**
         * "이 루틴으로 시작". 저장하지 않은 수정이 있으면 먼저 저장하고, 저장이 끝나야 시작한다.
         * 운동은 사본의 루틴으로 시작하므로, 저장하지 않고 시작하면 고친 무게와 횟수가 운동에 빠진다
         */
        fun onStartRequested() {
            val state = _uiState.value
            val id = state.routineId ?: return
            if (state.isBusy()) return
            if (state.isDirty) save(startAfter = true) else _uiState.update { it.copy(startRoutine = id) }
        }

        fun onStartConsumed() = _uiState.update { it.copy(startRoutine = null) }

        /** 저장하지 않은 수정이 있는 채 목록 화면에서 뒤로 가려 한다. 버릴지 묻는다 */
        fun onDiscardRequested() = _uiState.update { it.copy(showDiscardDialog = true) }

        fun onDiscardDismissed() = _uiState.update { it.copy(showDiscardDialog = false) }

        // 최근 기록을 불러오는 중이면 채우기 전 초안을 저장하지 않도록 막는다(S15P31E101-491)
        private fun RoutineEditorUiState.isBusy() = isLoading || loadFailed || isSaving || isDeleting || isLoadingRecent || result != null

        /** 검증한 뒤 저장한다. [startAfter]면 저장한 초안을 기준으로 삼고 화면에 남아 시작 이벤트를 낸다 */
        private fun save(startAfter: Boolean) {
            val state = _uiState.value
            if (state.isBusy()) return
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
                    _uiState.update {
                        if (startAfter && routineId != null) {
                            it.copy(savedDraft = state.draft, startRoutine = routineId)
                        } else {
                            it.copy(result = RoutineEditorResult.SAVED)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 계약 404면 Repository가 사본을 지웠다. 승인된 흐름대로 목록으로 돌아가 안내한다(플랜 2.3장, 리뷰 E)
                    if (e.isNotFound()) {
                        _uiState.update { it.copy(result = RoutineEditorResult.GONE) }
                    } else {
                        val notice = noticeOf(e)
                        // 운동은 오프라인에서도 시작된다(REQ-WORKOUT-20). 연결이 없어 저장하지 못했으면 저장된 루틴으로 시작할지 묻는다
                        val offlineStart = startAfter && notice == RoutineEditorNotice.CONNECTION
                        _uiState.update { it.copy(notice = notice.takeUnless { offlineStart }, showOfflineStartDialog = offlineStart) }
                    }
                } finally {
                    _uiState.update { it.copy(isSaving = false) }
                }
            }
        }

        /** 연결이 없어 저장하지 못한 채 저장된 루틴으로 시작한다. 고친 내용은 이 화면에 그대로 남는다 */
        fun onOfflineStartConfirmed() =
            _uiState.update { state -> state.copy(showOfflineStartDialog = false, startRoutine = state.routineId) }

        fun onOfflineStartDismissed() = _uiState.update { it.copy(showOfflineStartDialog = false) }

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
                                notice =
                                    if (last.serverChecked) RoutineEditorNotice.RECENT_LOADED else RoutineEditorNotice.RECENT_PHONE_ONLY,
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
                    refreshSchedulesQuietly()
                    _uiState.update { it.copy(result = RoutineEditorResult.DELETED) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e.isNotFound()) {
                        _uiState.update { it.copy(result = RoutineEditorResult.DELETED) }
                    } else {
                        val notice =
                            if (e is ApiException && e.code == ApiException.NETWORK) {
                                RoutineEditorNotice.DELETE_CONNECTION
                            } else {
                                RoutineEditorNotice.DELETE_FAILED
                            }
                        _uiState.update { it.copy(notice = notice) }
                    }
                } finally {
                    _uiState.update { it.copy(isDeleting = false) }
                }
            }
        }

        fun onNoticeDismissed() = _uiState.update { it.copy(notice = null) }

        /** "일정" 줄(W3′-1 → W22c). 저장한 루틴만 날짜에 넣을 수 있다. 이 루틴이 이미 들어간 날을 표시한다 */
        fun onOpenDates() {
            val state = _uiState.value
            val id = state.routineId ?: return
            if (state.isLoading || state.loadFailed || state.dates != null) return
            val today = clock.scheduleToday()
            viewModelScope.launch {
                val existing =
                    readSchedules(today)
                        ?.filter { it.routineId == id }
                        ?.map { it.scheduledDate }
                        ?.toSet()
                        .orEmpty()
                _uiState.update {
                    it.copy(
                        today = today,
                        dates = RoutineDatesState(routineId = id, routineName = it.savedDraft.name, today = today, existing = existing),
                    )
                }
            }
        }

        fun onToggleDate(date: LocalDate) = _uiState.update { it.copy(dates = it.dates?.toggle(date)) }

        fun onDatesDismissed() = _uiState.update { if (it.dates?.isSaving == true) it else it.copy(dates = null) }

        /** 고른 날짜마다 일정을 만든다. 일부만 만들어졌으면 만든 날을 "이미 넣은 날"로 옮기고 나머지를 남긴다 */
        fun onConfirmDates() {
            val sheet = _uiState.value.dates ?: return
            if (sheet.isSaving || sheet.selected.isEmpty()) return
            _uiState.update { it.copy(dates = sheet.copy(isSaving = true, error = null)) }
            viewModelScope.launch {
                val result = scheduleRepository.createAll(sheet.routineId, sheet.selected)
                val error = result.error
                when {
                    error == null -> _uiState.update { it.copy(dates = null, scheduledDates = result.created) }
                    error.isRoutineNotFound() -> _uiState.update { it.copy(dates = null, result = RoutineEditorResult.GONE) }
                    else ->
                        _uiState.update {
                            it.copy(
                                dates =
                                    sheet.copy(
                                        existing = sheet.existing + result.created,
                                        selected = sheet.selected - result.created.toSet(),
                                        error = error.toDatesError(),
                                    ),
                                scheduledDates = result.created.takeIf { created -> created.isNotEmpty() },
                            )
                        }
                }
                loadUpcoming(sheet.routineId)
            }
        }

        fun onScheduledConsumed() = _uiState.update { it.copy(scheduledDates = null) }

        /** 이 루틴의 아직 하지 않은 일정을 사본에서 읽는다. 읽지 못하면 일정 줄을 그대로 둔다 */
        private fun loadUpcoming(id: Long) {
            viewModelScope.launch {
                val today = clock.scheduleToday()
                val upcoming = readSchedules(today)?.upcomingDatesOf(id, today) ?: return@launch
                _uiState.update { it.copy(today = today, upcomingDates = upcoming) }
            }
        }

        private suspend fun readSchedules(today: LocalDate) =
            try {
                scheduleRepository.getSchedules(today.minusDays(DATES_WEEKS * WEEK_DAYS), today.plusDays(UPCOMING_DAYS))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

        /** 루틴을 지우면 서버가 아직 하지 않은 일정도 지운다. 일정 사본이 지운 일정을 계속 보이지 않게 조용히 다시 받는다 */
        private suspend fun refreshSchedulesQuietly() {
            try {
                scheduleRepository.refreshSchedules()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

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
            const val WEEK_DAYS = 7L
            const val BAD_REQUEST = 400
            const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"
            const val EXERCISE_UNAVAILABLE = "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE"
        }
    }
