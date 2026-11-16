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
import com.nyamnyam.feature.workout.ui.routinerecommend.SwapRequest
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
 * @property savedCount 서버가 저장을 확인한 루틴 수. [result]와 함께 넘겨 연 화면이 "루틴 N개를 가져왔어요" 알림을 띄운다
 * @property openRoutineList [result]와 함께 내 루틴 목록을 열라는 표시(저장됐는지 모를 때의 "내 루틴 보기")
 * @property leaveConfirm 결과가 사라진다고 묻는 확인 창. 나가는 이유에 따라 문구가 다르다(S15P31E101-733)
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
    val result: RoutineRecommendResult? = null,
    val savedCount: Int = 0,
    val openRoutineList: Boolean = false,
    val leaveConfirm: AiResultLeave? = null,
) {
    val selectedCount: Int get() = routines.count { it.isSelected }
    val canSave: Boolean get() = !isLoading && !isSaving && !loadFailed && selectedCount > 0

    /** 나가면 잃는 추천 결과가 보이는 상태. 불러오는 중이거나 실패했으면 잃을 것이 없다 */
    val showsResult: Boolean get() = !isLoading && !loadFailed && routines.isNotEmpty()
}

/** 추천 결과에서 나가는 이유. 뒤로(시스템·위 뒤로)와 "다시 받기"는 확인 문구가 다르다 */
enum class AiResultLeave { BACK, RETAKE }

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

        /** 뺀 종목을 되돌린다. 회원의 선택은 바꾸지 않는다. 규칙 추천과 같다 */
        fun onRestoreExercise(
            routineIndex: Int,
            exerciseIndex: Int,
        ) = updateExercise(routineIndex, exerciseIndex) { it.copy(removed = false) }

        /**
         * 저장 중에는 나가지 않는다. 저장됐는지 모르면 UNKNOWN을 넘겨 내 루틴이 서버 목록을 새로 받게 한다.
         * 저장 실패 화면에서는 고르던 루틴으로 돌아간다. 결과가 보이면 바로 나가지 않고 나가기 확인 창을 연다(S15P31E101-733).
         * 확인 창이 열려 있으면 창만 닫는다. @return 그냥 나가도 되면 true
         */
        fun onBack(): Boolean = leave(AiResultLeave.BACK)

        /** "다시 받기". 결과가 보이면 설문 고치기 확인 창을 연다. 나머지는 [onBack]과 같다. @return 설문으로 돌아가도 되면 true */
        fun onRetakeSurvey(): Boolean = leave(AiResultLeave.RETAKE)

        /** 확인 창에서 "나가기"·"설문 고치기"를 눌렀다. 창을 닫고 설문으로 돌아가게 한다. @return 창이 열려 있었으면 true */
        fun onLeaveConfirmed(): Boolean {
            val opened = _uiState.value.leaveConfirm != null
            _uiState.update { it.copy(leaveConfirm = null) }
            return opened
        }

        /** 확인 창에서 "계속 보기"를 눌렀거나 창을 닫았다. 결과 화면에 머문다 */
        fun onLeaveDismissed() = _uiState.update { it.copy(leaveConfirm = null) }

        private fun leave(reason: AiResultLeave): Boolean {
            val state = _uiState.value
            return when {
                state.leaveConfirm != null -> {
                    onLeaveDismissed()
                    false
                }
                state.isSaving -> false
                state.notice == RecommendNotice.SAVE_UNKNOWN -> {
                    finish(RoutineRecommendResult.UNKNOWN, openRoutineList = false)
                    false
                }
                state.notice == RecommendNotice.SAVE_FAILED -> {
                    _uiState.update { it.copy(notice = null) }
                    false
                }
                state.showsResult -> {
                    _uiState.update { it.copy(leaveConfirm = reason, exerciseSheet = null) }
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

        /** 저장됐는지 모를 때의 "내 루틴 보기". UNKNOWN을 넘겨 내 루틴이 서버 목록을 새로 받게 한다 */
        fun onOpenRoutines() = finish(RoutineRecommendResult.UNKNOWN, openRoutineList = true)

        fun onResultConsumed() = _uiState.update { it.copy(result = null, savedCount = 0, openRoutineList = false) }

        private fun finish(
            result: RoutineRecommendResult,
            openRoutineList: Boolean,
        ) = _uiState.update { it.copy(result = result, openRoutineList = openRoutineList, savedCount = 0) }

        /**
         * 자동 재시도하지 않는다. 성공·실패·확인 불가 처리는 규칙 저장과 같다(결정 9).
         * 성공하면 저장 뒤 화면 없이 바로 닫고 가져온 수를 넘긴다. 사본을 새로 받지 못했으면 UNKNOWN으로 넘겨 내 루틴이 서버 목록을 새로 받게 한다
         */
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
                    val copyRefreshed = aiRepository.saveRoutines(recommendationId, choices)
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            result = if (copyRefreshed) RoutineRecommendResult.SAVED else RoutineRecommendResult.UNKNOWN,
                            savedCount = choices.size,
                            openRoutineList = false,
                        )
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
