package com.nyamnyam.feature.workout.ui.routinerecommend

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
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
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
 * 주간 목표에 맞춘 루틴 추천(REQ-WORKOUT-32, 플랜 S15P31E101-490).
 * 횟수와 방식은 SavedStateHandle에 있어 구성 변경과 프로세스 종료 뒤에도 같은 추천을 다시 받는다.
 * 바꾸기·빼기는 저장 전 임시 선택이라 ViewModel에만 둔다(플랜 결정 11).
 */
@HiltViewModel
class RoutineRecommendViewModel
    @Inject
    constructor(
        private val savedStateHandle: SavedStateHandle,
        private val routineRepository: RoutineRepository,
        private val catalogRepository: ExerciseCatalogRepository,
        private val aiRepository: AiRoutineRecommendationRepository,
    ) : ViewModel() {
        private val timesPerWeek: Int =
            (savedStateHandle.get<Int>(RoutineRecommendNavigation.ARG_TIMES_PER_WEEK) ?: 1).coerceIn(MIN_TIMES, MAX_TIMES)

        private val _uiState =
            MutableStateFlow(
                RoutineRecommendUiState(
                    timesPerWeek = timesPerWeek,
                    requestedStyle =
                        savedStateHandle.get<String>(KEY_STYLE)?.let { name -> WorkoutStyle.entries.find { it.name == name } }
                            ?: defaultStyle(timesPerWeek),
                ),
            )
        val uiState: StateFlow<RoutineRecommendUiState> = _uiState.asStateFlow()

        /** 검색 화면에서 돌아올 결과를 받을 자리(루틴 순번, 종목 순번) */
        private var swapTarget: Pair<Int, Int>? = null
        private var loadJob: Job? = null
        private var aiUsageJob: Job? = null

        init {
            load()
        }

        fun onStyleSelected(style: WorkoutStyle) {
            val state = _uiState.value
            if (state.isSaving || (style == state.shownStyle && !state.isLoading)) return
            savedStateHandle[KEY_STYLE] = style.name
            _uiState.update { it.copy(requestedStyle = style) }
            load()
        }

        fun onRetry() = load()

        /**
         * AI 카드의 남은 횟수를 읽는다. 화면에 돌아올 때마다(Route의 ON_RESUME) 다시 읽어 설문에서 쓴 횟수를 반영한다.
         * 실패해도 규칙 추천은 그대로 둔다(S15P31E101-575 결정 6)
         */
        fun loadAiUsage() {
            aiUsageJob?.cancel()
            if (_uiState.value.aiCard is AiCardState.Failed) _uiState.update { it.copy(aiCard = AiCardState.Loading) }
            aiUsageJob =
                viewModelScope.launch {
                    val card =
                        try {
                            val usage = aiRepository.getUsage()
                            if (usage.remainingCount > 0) {
                                AiCardState.Available(usage.remainingCount)
                            } else {
                                AiCardState.Exhausted(usage.resetsAt.toLocalDate())
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            AiCardState.Failed
                        }
                    _uiState.update { it.copy(aiCard = card) }
                }
        }

        fun onToggleRoutine(index: Int) =
            updateRoutine(index) { routine -> if (routine.canSelect) routine.copy(selected = !routine.selected) else routine }

        /** 종목 칩을 누르면 바꾸기·빼기 시트를 연다(시안 W44). 뺀 종목은 시트 없이 칩을 눌러 되돌린다 */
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

        /** 확인 창 없이 바로 뺀다. 저장 전이라 칩을 다시 눌러 되돌릴 수 있다(시안 W44) */
        fun onRemoveExercise(
            routineIndex: Int,
            exerciseIndex: Int,
        ) {
            _uiState.update { it.copy(exerciseSheet = null) }
            updateExercise(routineIndex, exerciseIndex) { it.copy(removed = true) }
        }

        /** 다 빼서 선택이 풀렸던 루틴만 되돌리면 다시 고른다. 회원이 직접 끈 선택은 그대로 둔다(리뷰 F2) */
        fun onRestoreExercise(
            routineIndex: Int,
            exerciseIndex: Int,
        ) = updateRoutine(routineIndex) { routine ->
            if (exerciseIndex !in routine.exercises.indices) {
                routine
            } else {
                routine.copy(
                    exercises =
                        routine.exercises.mapIndexed { i, exercise ->
                            if (i ==
                                exerciseIndex
                            ) {
                                exercise.copy(removed = false)
                            } else {
                                exercise
                            }
                        },
                    selected = routine.selected || !routine.canSelect,
                )
            }
        }

        /**
         * 뒤로가기. 저장 중에는 나가지 않는다. 나가면 요청이 취소돼 결과를 알 수 없기 때문이다.
         * 저장했으면 SAVED, 저장됐는지 모르는 상태면 UNKNOWN을 넘겨 내 루틴이 서버 목록을 새로 받게 한다(리뷰 F1).
         * 저장 실패 화면(시안 W47)에서는 고르던 묶음으로 돌아간다.
         *
         * @return 그냥 나가도 되면 true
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
                    onNoticeDismissed()
                    false
                }
                else -> true
            }
        }

        /** 근력 자리는 원래 부위로 열고 다른 부위도 고를 수 있다. 유산소 자리는 유산소로 고정한다(플랜 결정 6) */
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

        /** 검색 화면이 돌려준 운동. 카탈로그에 없거나, 유산소 자리에 유산소가 아닌 운동이면 바꾸지 않는다 */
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

        fun onNoticeDismissed() = _uiState.update { it.copy(notice = null) }

        /**
         * "내 루틴 보기". 저장 뒤 화면(시안 W46)이면 SAVED, 저장됐는지 모를 때면 UNKNOWN이다.
         * UNKNOWN이면 내 루틴이 서버 목록을 새로 받는다(플랜 결정 9)
         */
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

        /** 자동 재시도하지 않는다(API 규약 7장). 저장 중에는 다시 보내지 않는다 */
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
                    val saved = routineRepository.saveRecommendedRoutines(choices).map { it.toSavedUi() }
                    // 저장 뒤 화면(W46)을 보인다. 응답에 루틴이 없으면 보일 것이 없어 바로 닫는다
                    _uiState.update {
                        if (saved.isEmpty()) {
                            it.copy(isSaving = false, result = RoutineRecommendResult.SAVED)
                        } else {
                            it.copy(isSaving = false, saved = saved)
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

        /** 다시 받으면 바꾸기·빼기를 처음으로 돌린다 */
        private fun load(notice: RecommendNotice? = null) {
            loadJob?.cancel()
            swapTarget = null
            val style = _uiState.value.requestedStyle
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadError = null,
                    notice = notice,
                    routines = emptyList(),
                    appliedStyle = null,
                    exerciseSheet = null,
                )
            }
            loadJob =
                viewModelScope.launch {
                    try {
                        val recommendation = routineRepository.getRecommendation(timesPerWeek, style)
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
                                appliedStyle = recommendation.style,
                                healthGoal = recommendation.healthGoal,
                                routines = routines,
                                loadError = if (routines.isEmpty()) RecommendLoadError.EMPTY else null,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        _uiState.update { it.copy(isLoading = false, loadError = RecommendLoadError.FAILED) }
                    }
                }
        }

        /** 사본을 읽지 못하면 표시만 빠진다 */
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
            if (state.isSaving || index !in state.routines.indices) {
                state
            } else {
                state.copy(routines = state.routines.mapIndexed { i, routine -> if (i == index) transform(routine) else routine })
            }
        }

        private fun updateExercise(
            routineIndex: Int,
            exerciseIndex: Int,
            transform: (ExerciseChoiceUi) -> ExerciseChoiceUi,
        ) = updateRoutine(routineIndex) { routine ->
            if (exerciseIndex !in routine.exercises.indices) {
                routine
            } else {
                routine.copy(
                    exercises =
                        routine.exercises.mapIndexed { i, exercise ->
                            if (i ==
                                exerciseIndex
                            ) {
                                transform(exercise)
                            } else {
                                exercise
                            }
                        },
                )
            }
        }

        private companion object {
            const val KEY_STYLE = "style"
            const val MIN_TIMES = 1
            const val MAX_TIMES = 7

            /** 서버가 바꾸는 경우(분할 1·2회)는 응답 방식으로 안내하므로 앱에 복제하지 않는다(플랜 결정 3) */
            const val SPLIT_FROM = 4
            const val EXERCISE_UNAVAILABLE = "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE"
            const val ROUTINE_INVALID = "WORKOUT_ROUTINE_INVALID"

            fun defaultStyle(timesPerWeek: Int) = if (timesPerWeek >= SPLIT_FROM) WorkoutStyle.SPLIT else WorkoutStyle.FULL_BODY
        }
    }
