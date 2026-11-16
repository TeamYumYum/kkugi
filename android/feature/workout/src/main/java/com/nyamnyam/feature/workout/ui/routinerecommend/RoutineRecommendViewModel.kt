package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.AiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.RoutineRecommendation
import com.nyamnyam.feature.workout.data.model.SlotChoice
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

/**
 * 주간 목표에 맞춘 루틴 추천(REQ-WORKOUT-32, 플랜 S15P31E101-490).
 * 전신과 분할 추천을 함께 받아 두 묶음으로 보이고, 회원이 고른 루틴만 가져온다. 횟수는 SavedStateHandle에 있어
 * 구성 변경과 프로세스 종료 뒤에도 같은 추천을 다시 받는다. 고르기·바꾸기·빼기는 저장 전 임시 선택이라 ViewModel에만 둔다(플랜 결정 11).
 *
 * @param random "다른 종목 보기"가 운동을 고를 때 쓴다. 테스트는 시드를 넘긴다(S15P31E101-738)
 */
@HiltViewModel
class RoutineRecommendViewModel
    internal constructor(
        savedStateHandle: SavedStateHandle,
        private val routineRepository: RoutineRepository,
        private val catalogRepository: ExerciseCatalogRepository,
        private val aiRepository: AiRoutineRecommendationRepository,
        private val random: Random,
    ) : ViewModel() {
        @Inject
        constructor(
            savedStateHandle: SavedStateHandle,
            routineRepository: RoutineRepository,
            catalogRepository: ExerciseCatalogRepository,
            aiRepository: AiRoutineRecommendationRepository,
        ) : this(savedStateHandle, routineRepository, catalogRepository, aiRepository, Random.Default)

        private val timesPerWeek: Int =
            (savedStateHandle.get<Int>(RoutineRecommendNavigation.ARG_TIMES_PER_WEEK) ?: 1).coerceIn(MIN_TIMES, MAX_TIMES)

        private val _uiState = MutableStateFlow(RoutineRecommendUiState(timesPerWeek = timesPerWeek))
        val uiState: StateFlow<RoutineRecommendUiState> = _uiState.asStateFlow()

        /** 검색 화면에서 돌아올 결과를 받을 자리(루틴 순번, 종목 순번) */
        private var swapTarget: Pair<Int, Int>? = null
        private var loadJob: Job? = null
        private val sectionJobs = mutableMapOf<WorkoutStyle, Job>()
        private var aiUsageJob: Job? = null
        private var shuffleJob: Job? = null

        init {
            load()
        }

        /** 실패 화면의 "다시 시도". 두 묶음을 모두 다시 받는다 */
        fun onRetry() = load()

        /** 한 묶음만 불러오지 못했을 때 그 묶음만 다시 받는다. 다른 묶음의 선택과 바꾸기·빼기는 그대로 둔다 */
        fun onRetrySection(style: WorkoutStyle) {
            val state = _uiState.value
            if (state.isSaving || loadJob?.isActive == true || sectionJobs[style]?.isActive == true) return
            if (state.sections.none { it.style == style && it.status == SectionStatus.FAILED }) return
            _uiState.update { it.withSection(style, SectionStatus.LOADING) }
            sectionJobs[style] =
                viewModelScope.launch {
                    val response = fetch(style)
                    val taken = if (response != null) takenNames() else emptySet()
                    _uiState.update { current ->
                        if (response == null) {
                            current.withSection(style, SectionStatus.FAILED)
                        } else {
                            val routines = current.routines.claimedBy(style, response, current.sections.map { it.style })
                            val keys = routines.map { it.key }.toSet()
                            current
                                .copy(
                                    routines = routines + response.toChoices(style, taken, keys),
                                    healthGoal = current.healthGoal ?: response.healthGoal,
                                ).withSection(style, SectionStatus.LOADED)
                        }
                    }
                }
        }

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

        /** 카드를 누르면 고르거나 푼다. 종목을 모두 뺀 루틴은 고를 수 없다 */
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

        /**
         * 뺀 종목을 되돌린다. 회원의 선택은 바꾸지 않는다. 골랐던 루틴의 종목을 다 뺐다가 되돌리면 다시 고른 상태가 되고,
         * 고르지 않은 루틴은 그대로 고르지 않은 상태다(리뷰 F2)
         */
        fun onRestoreExercise(
            routineIndex: Int,
            exerciseIndex: Int,
        ) = updateExercise(routineIndex, exerciseIndex) { it.copy(removed = false) }

        /**
         * 뒤로가기. 저장 중에는 나가지 않는다. 나가면 요청이 취소돼 결과를 알 수 없기 때문이다.
         * 저장됐는지 모르는 상태면 UNKNOWN을 넘겨 내 루틴이 서버 목록을 새로 받게 한다(리뷰 F1).
         * 저장 실패 화면(시안 W47)에서는 고르던 묶음으로 돌아간다.
         *
         * @return 그냥 나가도 되면 true
         */
        fun onBack(): Boolean {
            val state = _uiState.value
            return when {
                state.isSaving -> false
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
         * "다른 종목 보기"(S15P31E101-738). 뺀 종목을 뺀 모든 자리를 그 자리 부위의 다른 운동으로 다시 고른다.
         * 자리 부위는 처음 추천의 부위라서 손으로 바꾼 자리도 원래 부위로 돌아가고, 유산소 자리는 유산소로 남는다.
         * 서버 추천은 다시 받지 않는다. 뺀 종목과 회원이 고른 루틴은 그대로 둔다
         */
        fun onShuffle() {
            if (!_uiState.value.canShuffle) return
            _uiState.update { it.copy(isShuffling = true, shuffleNotice = null, exerciseSheet = null) }
            shuffleJob =
                viewModelScope.launch {
                    val catalog = loadCatalog().groupBy { it.bodyPart }
                    val state = _uiState.value
                    if (catalog.isEmpty() || state.isSaving) {
                        val notice = if (catalog.isEmpty()) ShuffleNotice.CATALOG_FAILED else null
                        _uiState.update { it.copy(isShuffling = false, shuffleNotice = notice) }
                        return@launch
                    }
                    val shuffled = state.routines.map { it.shuffled(catalog) }
                    val changed = shuffled != state.routines
                    _uiState.update {
                        it.copy(
                            routines = shuffled,
                            isShuffling = false,
                            shuffleNotice = if (changed) ShuffleNotice.SHUFFLED else ShuffleNotice.NO_ALTERNATIVE,
                        )
                    }
                }
        }

        fun onShuffleNoticeShown() = _uiState.update { it.copy(shuffleNotice = null) }

        /** 저장됐는지 모를 때의 "내 루틴 보기". UNKNOWN을 넘겨 내 루틴이 서버 목록을 새로 받게 한다(플랜 결정 9) */
        fun onOpenRoutines() = finish(RoutineRecommendResult.UNKNOWN, openRoutineList = true)

        fun onResultConsumed() = _uiState.update { it.copy(result = null, savedCount = 0, openRoutineList = false) }

        private fun finish(
            result: RoutineRecommendResult,
            openRoutineList: Boolean,
        ) = _uiState.update { it.copy(result = result, openRoutineList = openRoutineList, savedCount = 0) }

        /**
         * 고른 루틴을 한 번에 저장한다. 서버는 키만으로 루틴을 찾으므로 전신과 분할을 한 요청에 섞어도 된다.
         * 같은 키는 한 요청에 한 번만 보낼 수 있어 묶음을 받을 때 겹치는 키를 뺐다([toChoices]).
         * 저장은 전부 아니면 전무다. 성공하면 저장 뒤 화면 없이 바로 닫고, 연 화면이 가져온 수로 알림을 띄운다.
         * 자동 재시도하지 않는다(API 규약 7장). 저장 중에는 다시 보내지 않는다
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
                    routineRepository.saveRecommendedRoutines(choices)
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            result = RoutineRecommendResult.SAVED,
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

        /** 두 묶음을 함께 받는다. 다시 받으면 고르기·바꾸기·빼기를 처음으로 돌린다. 하나만 실패하면 다른 묶음은 그대로 보인다 */
        private fun load(notice: RecommendNotice? = null) {
            loadJob?.cancel()
            shuffleJob?.cancel()
            sectionJobs.values.forEach { it.cancel() }
            sectionJobs.clear()
            swapTarget = null
            val sections = sectionsFor(timesPerWeek)
            _uiState.update {
                it.copy(notice = notice, routines = emptyList(), sections = sections, exerciseSheet = null, isShuffling = false)
            }
            loadJob =
                viewModelScope.launch {
                    val styles = sections.map { it.style }
                    val responses = coroutineScope { styles.map { style -> async { fetch(style) } }.map { it.await() } }
                    val taken = if (responses.any { it != null }) takenNames() else emptySet()
                    var routines = emptyList<RoutineChoiceUi>()
                    val loaded =
                        styles.zip(responses).map { (style, response) ->
                            if (response == null) {
                                RecommendSection(style, SectionStatus.FAILED)
                            } else {
                                routines = routines + response.toChoices(style, taken, routines.map { it.key }.toSet())
                                RecommendSection(style, SectionStatus.LOADED)
                            }
                        }
                    val goal = responses.firstNotNullOfOrNull { it?.healthGoal }
                    _uiState.update { it.copy(routines = routines, sections = loaded, healthGoal = goal ?: it.healthGoal) }
                }
        }

        /** 바꾸기와 같은 사본 전체. 사본이 비었으면 한 번 새로 받는다. 읽지 못하면 빈 목록이다 */
        private suspend fun loadCatalog(): List<Exercise> =
            try {
                catalogRepository.searchExercises("", null).ifEmpty {
                    catalogRepository.refreshCatalog()
                    catalogRepository.searchExercises("", null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

        /**
         * 루틴 안에서 자리마다 운동을 다시 고른다. 같은 루틴에 같은 운동이 두 번 나오지 않게 한다.
         * 후보는 ① 지금 이 루틴에 보이는 운동과 앞 자리에서 고른 운동을 뺀 같은 부위 운동, ② 없으면 지금 운동,
         * ③ 지금 운동이 앞 자리와 겹치면 앞 자리에서 고른 것만 뺀 같은 부위 운동 순서다. 그래도 없으면 지금 운동을 둔다
         */
        private fun RoutineChoiceUi.shuffled(catalog: Map<BodyPart, List<Exercise>>): RoutineChoiceUi {
            val shown = exercises.map { it.exerciseId }.toSet()
            val picked = mutableSetOf<Long>()
            val next =
                exercises.map { exercise ->
                    if (exercise.removed) return@map exercise
                    val candidates = catalog[exercise.original.bodyPart].orEmpty()
                    val choice =
                        candidates.filter { it.id !in shown && it.id !in picked }.randomOrNull(random)
                            ?: candidates.find { it.id == exercise.exerciseId && it.id !in picked }
                            ?: candidates.filter { it.id !in picked }.randomOrNull(random)
                    if (choice == null) {
                        picked += exercise.exerciseId
                        exercise
                    } else {
                        picked += choice.id
                        exercise.copy(exerciseId = choice.id, nameKo = choice.nameKo, bodyPart = choice.bodyPart)
                    }
                }
            return copy(exercises = next)
        }

        private suspend fun fetch(style: WorkoutStyle): RoutineRecommendation? =
            try {
                routineRepository.getRecommendation(timesPerWeek, style)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

        /**
         * 이 묶음에 보일 루틴. 서버가 방식을 바꿨으면(분할 1·2회는 전신으로 온다, D53) 다른 묶음과 같으므로 비운다.
         * 앞 묶음에 이미 있는 키(분할 3회의 전신 A, 7회의 유산소·코어)는 빼서 한 루틴을 한 번만 보이고 저장 요청에 키가 겹치지 않게 한다
         */
        private fun RoutineRecommendation.toChoices(
            requested: WorkoutStyle,
            taken: Set<String>,
            existingKeys: Set<String>,
        ): List<RoutineChoiceUi> {
            if (style != requested) return emptyList()
            return routines
                .filter { it.exercises.isNotEmpty() && it.key !in existingKeys }
                .distinctBy { it.key }
                .map { routine ->
                    RoutineChoiceUi(
                        key = routine.key,
                        name = routine.name,
                        timesPerWeek = routine.timesPerWeek,
                        exercises = routine.exercises.map { ExerciseChoiceUi(original = it) },
                        nameTaken = routine.name in taken,
                        style = requested,
                    )
                }
        }

        /**
         * 처음 불러올 때는 앞 묶음이 겹친 루틴을 갖는다. 앞 묶음만 실패했다가 다시 받으면, 뒤 묶음에 들어가 있던 겹친 루틴을 앞 묶음으로 옮긴다.
         * 옮겨도 고른 상태와 바꾸기·빼기는 그대로다
         */
        private fun List<RoutineChoiceUi>.claimedBy(
            style: WorkoutStyle,
            response: RoutineRecommendation,
            order: List<WorkoutStyle>,
        ): List<RoutineChoiceUi> {
            if (response.style != style) return this
            val keys = response.routines.map { it.key }.toSet()
            val rank = order.indexOf(style)
            return map { routine ->
                val owner = routine.style
                if (owner != null && routine.key in keys && order.indexOf(owner) > rank) routine.copy(style = style) else routine
            }
        }

        private fun RoutineRecommendUiState.withSection(
            style: WorkoutStyle,
            status: SectionStatus,
        ) = copy(sections = sections.map { if (it.style == style) it.copy(status = status) else it })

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
                    exercises = routine.exercises.mapIndexed { i, exercise -> if (i == exerciseIndex) transform(exercise) else exercise },
                )
            }
        }

        private companion object {
            const val MIN_TIMES = 1
            const val MAX_TIMES = 7
            const val EXERCISE_UNAVAILABLE = "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE"
            const val ROUTINE_INVALID = "WORKOUT_ROUTINE_INVALID"
        }
    }
