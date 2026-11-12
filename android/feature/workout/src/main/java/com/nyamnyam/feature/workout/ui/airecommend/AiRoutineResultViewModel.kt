package com.nyamnyam.feature.workout.ui.airecommend

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.AiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.SlotChoice
import com.nyamnyam.feature.workout.ui.routinerecommend.ExerciseChoiceUi
import com.nyamnyam.feature.workout.ui.routinerecommend.ExerciseSheetTarget
import com.nyamnyam.feature.workout.ui.routinerecommend.RecommendNotice
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineChoiceUi
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import com.nyamnyam.feature.workout.ui.routinerecommend.SavedRoutineUi
import com.nyamnyam.feature.workout.ui.routinerecommend.SwapRequest
import com.nyamnyam.feature.workout.ui.routinerecommend.toSavedUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * AI 추천 결과 화면 상태(결정 9). 루틴 카드·바꾸기·빼기·저장은 규칙 추천([RoutineChoiceUi])과 같다.
 *
 * @property comment 꾸기 말풍선. 이 앱이 방금 받은 추천에만 있다
 * @property saved 저장한 루틴(시안 W46). null이 아니면 저장 뒤 화면을 보인다
 * @property openRoutineList [result]와 함께 내 루틴 목록을 열라는 표시("내 루틴 보기")
 */
data class AiRoutineResultUiState(
    val routines: List<RoutineChoiceUi> = emptyList(),
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val needsMedicalNotice: Boolean = false,
    val comment: String? = null,
    val remainingCount: Int? = null,
    val isSaving: Boolean = false,
    val notice: RecommendNotice? = null,
    val exerciseSheet: ExerciseSheetTarget? = null,
    val swapRequest: SwapRequest? = null,
    val saved: List<SavedRoutineUi>? = null,
    val result: RoutineRecommendResult? = null,
    val openRoutineList: Boolean = false,
) {
    val selectedCount: Int get() = routines.count { it.isSelected }
    val canSave: Boolean get() = !isLoading && !isSaving && !loadFailed && selectedCount > 0
}

/**
 * AI 추천 결과(REQ-WORKOUT-01·32, 플랜 S15P31E101-575 결정 9). 다시 보기 API로 그리므로 프로세스가 끝나도 같은 추천을 다시 연다.
 * 바꾸기·빼기는 규칙 추천처럼 저장 전 임시 선택이라 ViewModel에만 둔다.
 */
@HiltViewModel
class AiRoutineResultViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val aiRepository: AiRoutineRecommendationRepository,
        private val routineRepository: RoutineRepository,
        private val catalogRepository: ExerciseCatalogRepository,
    ) : ViewModel() {
        private val recommendationId: Long = checkNotNull(savedStateHandle[AiRoutineResultNavigation.ARG_RECOMMENDATION_ID])

        private val _uiState = MutableStateFlow(AiRoutineResultUiState())
        val uiState: StateFlow<AiRoutineResultUiState> = _uiState.asStateFlow()

        private var swapTarget: Pair<Int, Int>? = null
        private var loadJob: Job? = null

        init {
            load()
        }

        fun onRetry() = load()

        fun onToggleRoutine(index: Int) =
            updateRoutine(index) { routine -> if (routine.canSelect) routine.copy(selected = !routine.selected) else routine }

        /** 종목 칩을 누르면 바꾸기·빼기 시트를 연다. 뺀 종목은 칩을 눌러 되돌린다. 규칙 추천과 같다(시안 W44·W52) */
        fun onExerciseClick(
            routineIndex: Int,
            exerciseIndex: Int,
        ) {
            val state = _uiState.value
            val exercise =
                state.routines
                    .getOrNull(routineIndex)
                    ?.exercises
                    ?.getOrNull(exerciseIndex) ?: return
            if (state.isSaving) return
            if (exercise.removed) {
                onRestoreExercise(routineIndex, exerciseIndex)
            } else {
                _uiState.update { it.copy(exerciseSheet = ExerciseSheetTarget(routineIndex, exerciseIndex)) }
            }
        }

        fun onSheetDismissed() = _uiState.update { it.copy(exerciseSheet = null) }

        fun onRemoveExercise(
            routineIndex: Int,
            exerciseIndex: Int,
        ) {
            _uiState.update { it.copy(exerciseSheet = null) }
            updateExercise(routineIndex, exerciseIndex) { it.copy(removed = true) }
        }

        /** 다 빼서 선택이 풀렸던 루틴만 되돌리면 다시 고른다. 규칙 추천과 같다 */
        fun onRestoreExercise(
            routineIndex: Int,
            exerciseIndex: Int,
        ) = updateRoutine(routineIndex) { routine ->
            if (exerciseIndex !in routine.exercises.indices) {
                routine
            } else {
                routine.copy(
                    exercises = routine.exercises.replaced(exerciseIndex) { it.copy(removed = false) },
                    selected = routine.selected || !routine.canSelect,
                )
            }
        }

        /**
         * 저장 중에는 나가지 않는다. 저장했으면 SAVED, 저장됐는지 모르면 UNKNOWN을 넘겨 내 루틴이 서버 목록을 새로 받게 한다.
         * 저장 실패 화면에서는 고르던 루틴으로 돌아간다. @return 그냥 나가도 되면 true
         */
        fun onBack(): Boolean {
            val state = _uiState.value
            return when {
                state.isSaving -> false
                state.saved != null -> {
                    finish(RoutineRecommendResult.SAVED, openRoutineList = false)
                    false
                }
                state.notice == RecommendNotice.SAVE_UNKNOWN -> {
                    finish(RoutineRecommendResult.UNKNOWN, openRoutineList = false)
                    false
                }
                state.notice == RecommendNotice.SAVE_FAILED -> {
                    _uiState.update { it.copy(notice = null) }
                    false
                }
                else -> true
            }
        }

        /** 근력 자리는 원래 부위로 열고, 유산소 자리는 유산소로 고정한다 */
        fun onSwapExercise(
            routineIndex: Int,
            exerciseIndex: Int,
        ) {
            val exercise =
                _uiState.value.routines
                    .getOrNull(routineIndex)
                    ?.exercises
                    ?.getOrNull(exerciseIndex) ?: return
            if (exercise.removed || _uiState.value.isSaving) return
            swapTarget = routineIndex to exerciseIndex
            _uiState.update {
                it.copy(
                    exerciseSheet = null,
                    swapRequest =
                        SwapRequest(
                            exercise.original.bodyPart,
                            lockBodyPart = exercise.isCardioSlot,
                            routineName = _uiState.value.routines[routineIndex].name,
                            currentExerciseId = exercise.exerciseId,
                            currentExerciseName = exercise.nameKo,
                        ),
                )
            }
        }

        fun onSwapRequestConsumed() = _uiState.update { it.copy(swapRequest = null) }

        fun onExerciseSelected(id: Long) {
            val (routineIndex, exerciseIndex) = swapTarget ?: return
            swapTarget = null
            viewModelScope.launch {
                val picked =
                    try {
                        catalogRepository.searchExercises("", null).find { it.id == id }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } ?: return@launch
                updateExercise(routineIndex, exerciseIndex) { current ->
                    if (current.isCardioSlot && picked.bodyPart != BodyPart.CARDIO) {
                        current
                    } else {
                        current.copy(exerciseId = picked.id, nameKo = picked.nameKo, bodyPart = picked.bodyPart)
                    }
                }
            }
        }

        /** "내 루틴 보기". 저장 뒤 화면이면 SAVED, 저장됐는지 모를 때면 UNKNOWN이다 */
        fun onOpenRoutines() =
            finish(
                if (_uiState.value.saved != null) RoutineRecommendResult.SAVED else RoutineRecommendResult.UNKNOWN,
                openRoutineList = true,
            )

        fun onResultConsumed() = _uiState.update { it.copy(result = null, openRoutineList = false) }

        private fun finish(
            result: RoutineRecommendResult,
            openRoutineList: Boolean,
        ) = _uiState.update { it.copy(result = result, openRoutineList = openRoutineList) }

        /** 자동 재시도하지 않는다. 성공·실패·확인 불가 처리는 규칙 저장과 같다(결정 9) */
        fun onSave() {
            val state = _uiState.value
            if (!state.canSave) return
            val choices =
                state.routines.filter { it.isSelected }.map { routine ->
                    RecommendedRoutineChoice(
                        key = routine.key,
                        exercises = routine.remaining.sortedBy { it.slot }.map { SlotChoice(it.slot, it.exerciseId) },
                    )
                }
            _uiState.update { it.copy(isSaving = true, notice = null, exerciseSheet = null) }
            viewModelScope.launch {
                try {
                    val before = routineIds()
                    val copyRefreshed = aiRepository.saveRoutines(recommendationId, choices)
                    // 저장 응답에는 만든 루틴이 없다. 새로 받은 사본에서 저장 전에 없던 루틴을 찾아 저장 뒤 화면(W46)을 보인다.
                    // 사본을 못 받았거나 찾지 못하면 저장 뒤 화면 없이 닫고, 사본을 못 받았으면 내 루틴이 서버 목록을 새로 받게 한다
                    val saved = if (copyRefreshed && before != null) newRoutines(before) else emptyList()
                    _uiState.update {
                        when {
                            saved.isNotEmpty() -> it.copy(isSaving = false, saved = saved)
                            copyRefreshed -> it.copy(isSaving = false, result = RoutineRecommendResult.SAVED)
                            else -> it.copy(isSaving = false, result = RoutineRecommendResult.UNKNOWN)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    when ((e as? ApiException)?.code) {
                        EXERCISE_UNAVAILABLE, ROUTINE_INVALID -> {
                            _uiState.update { it.copy(isSaving = false) }
                            load(notice = RecommendNotice.RELOADED)
                        }
                        ApiException.NETWORK -> _uiState.update { it.copy(isSaving = false, notice = RecommendNotice.SAVE_UNKNOWN) }
                        else -> _uiState.update { it.copy(isSaving = false, notice = RecommendNotice.SAVE_FAILED) }
                    }
                }
            }
        }

        private fun load(notice: RecommendNotice? = null) {
            loadJob?.cancel()
            swapTarget = null
            _uiState.update { it.copy(isLoading = true, loadFailed = false, notice = notice, routines = emptyList(), exerciseSheet = null) }
            loadJob =
                viewModelScope.launch {
                    try {
                        val recommendation = aiRepository.getRecommendation(recommendationId)
                        val taken = takenNames()
                        val routines =
                            recommendation.routines.filter { it.exercises.isNotEmpty() }.map { routine ->
                                RoutineChoiceUi(
                                    key = routine.key,
                                    name = routine.name,
                                    timesPerWeek = routine.timesPerWeek,
                                    exercises = routine.exercises.map { ExerciseChoiceUi(original = it) },
                                    nameTaken = routine.name in taken,
                                )
                            }
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                loadFailed = routines.isEmpty(),
                                routines = routines,
                                needsMedicalNotice = recommendation.needsMedicalNotice,
                                comment = recommendation.comment,
                                remainingCount = recommendation.remainingCount,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        _uiState.update { it.copy(isLoading = false, loadFailed = true) }
                    }
                }
        }

        /** 저장 전 사본의 루틴 ID. 읽지 못하면 null이라 저장 뒤 화면을 건너뛴다 */
        private suspend fun routineIds(): Set<Long>? =
            try {
                routineRepository.getRoutines().map { it.id }.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

        /** 저장 전에 없던 루틴. 사본은 ID 오름차순이라 만든 순서다 */
        private suspend fun newRoutines(before: Set<Long>): List<SavedRoutineUi> =
            try {
                routineRepository.getRoutines().filter { it.id !in before }.map { it.toSavedUi() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

        private suspend fun takenNames(): Set<String> =
            try {
                routineRepository.getRoutines().map { it.name }.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptySet()
            }

        private fun updateRoutine(
            index: Int,
            transform: (RoutineChoiceUi) -> RoutineChoiceUi,
        ) = _uiState.update { state ->
            if (state.isSaving ||
                index !in state.routines.indices
            ) {
                state
            } else {
                state.copy(routines = state.routines.replaced(index, transform))
            }
        }

        private fun updateExercise(
            routineIndex: Int,
            exerciseIndex: Int,
            transform: (ExerciseChoiceUi) -> ExerciseChoiceUi,
        ) = updateRoutine(routineIndex) { routine ->
            if (exerciseIndex !in
                routine.exercises.indices
            ) {
                routine
            } else {
                routine.copy(exercises = routine.exercises.replaced(exerciseIndex, transform))
            }
        }

        private companion object {
            const val EXERCISE_UNAVAILABLE = "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE"
            const val ROUTINE_INVALID = "WORKOUT_ROUTINE_INVALID"
        }
    }

private fun <T> List<T>.replaced(
    index: Int,
    transform: (T) -> T,
): List<T> = mapIndexed { i, item -> if (i == index) transform(item) else item }
