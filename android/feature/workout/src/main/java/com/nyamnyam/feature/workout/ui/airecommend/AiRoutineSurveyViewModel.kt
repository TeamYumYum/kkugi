package com.nyamnyam.feature.workout.ui.airecommend

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.AiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.AiRecommendOutcome
import com.nyamnyam.feature.workout.data.model.AiRoutineSurvey
import com.nyamnyam.feature.workout.data.model.AiStyle
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.SessionLength
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * AI 추천 설문(REQ-WORKOUT-01, 플랜 S15P31E101-575 결정 7·8·10·11).
 * 입력은 SavedStateHandle에 두어 회전과 프로세스 종료 뒤에도 남고, 결과 화면에서 "설문 고쳐서 다시 받기"로 돌아와도 그대로다.
 * Repository 초안에도 두어 설문을 나갔다 다시 열어도 남는다(S15P31E101-735).
 * 추천 받기는 자동으로 다시 보내지 않는다. 다시 시도는 회원이 누른다.
 */
@HiltViewModel
class AiRoutineSurveyViewModel
    @Inject
    constructor(
        private val savedStateHandle: SavedStateHandle,
        private val repository: AiRoutineRecommendationRepository,
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                AiRoutineSurveyUiState(
                    input = startingInput(),
                    weeklyTimes = savedStateHandle.get<Int>(AiRoutineSurveyNavigation.ARG_TIMES_PER_WEEK)?.coerceIn(MIN_TIMES, MAX_TIMES),
                    profileGoal = profileGoal(),
                ),
            )
        val uiState: StateFlow<AiRoutineSurveyUiState> = _uiState.asStateFlow()

        init {
            loadUsage()
            // 만드는 중에 나갔거나 프로세스가 끝났다가 다시 들어왔다. 서버가 그사이 만든 추천을 먼저 찾는다(결정 8, 리뷰 F1)
            pendingKnownIds()?.let { known ->
                _uiState.update { it.copy(phase = SurveyPhase.SUBMITTING) }
                viewModelScope.launch {
                    val found = findPending(known)
                    _uiState.update { state ->
                        if (found is AiRecommendOutcome.Success) state.applied(found) else state.copy(phase = SurveyPhase.EDITING)
                    }
                }
            }
        }

        fun onTimesSelected(times: Int) = edit { it.copy(timesPerWeek = times.coerceIn(MIN_TIMES, MAX_TIMES)) }

        fun onStyleSelected(style: AiStyle) = edit { it.copy(style = style) }

        fun onGoalSelected(goal: AiGoal) = edit { it.copy(goal = goal) }

        fun onGoalNoteChanged(note: String) = edit { it.copy(goalNote = note.take(NOTE_MAX)) }

        fun onPartToggled(
            group: PartGroup,
            part: BodyPart,
        ) = editParts(group) { if (part in it) it - part else it + part }

        /** 상체 전체. 넷이 다 골라져 있으면 모두 풀고, 아니면 모두 고른다 */
        fun onUpperBodyToggled(group: PartGroup) = editParts(group) { if (it.containsAll(UPPER_BODY)) it - UPPER_BODY else it + UPPER_BODY }

        fun onPartsCleared(group: PartGroup) = editParts(group) { emptySet() }

        fun onDiscomfortToggled(area: DiscomfortArea) =
            edit { it.copy(discomfort = if (area in it.discomfort) it.discomfort - area else it.discomfort + area) }

        /** "없음". 고른 곳과 직접 입력을 모두 푼다 */
        fun onDiscomfortCleared() = edit { it.copy(discomfort = emptySet(), discomfortNote = "") }

        fun onDiscomfortNoteChanged(note: String) = edit { it.copy(discomfortNote = note.take(NOTE_MAX)) }

        fun onSessionLengthSelected(length: SessionLength) = edit { it.copy(sessionLength = length) }

        fun onExperienceSelected(experience: Experience) = edit { it.copy(experience = experience) }

        fun onFreeTextChanged(text: String) = edit { it.copy(freeText = text.take(FREE_TEXT_MAX)) }

        fun onSubmit(times: Int = _uiState.value.input.timesPerWeek) {
            val state = _uiState.value
            if (!state.canSubmit) return
            val input = state.input.copy(timesPerWeek = times.coerceIn(MIN_TIMES, MAX_TIMES))
            val survey = input.toSurvey() ?: return
            _uiState.update { it.copy(input = input, phase = SurveyPhase.SUBMITTING, invalid = false) }
            if (input != state.input) persist(input)
            viewModelScope.launch {
                val outcome = send(survey)
                // 결과가 확정되면 표시를 지운다. 409와 확인하지 못한 실패는 서버가 아직 만들 수 있어 남긴다
                if (outcome !is AiRecommendOutcome.InProgress && outcome != AiRecommendOutcome.Failed(notCounted = false)) {
                    setPendingKnownIds(null)
                }
                _uiState.update { it.applied(outcome) }
            }
        }

        /** 실패 화면의 다시 시도. 회원이 눌렀을 때만 보낸다(결정 11). 응답을 기다리던 요청이 있으면 먼저 그 결과를 찾는다 */
        fun onRetry() {
            if (_uiState.value.phase != SurveyPhase.FAILED) return
            _uiState.update { it.copy(phase = SurveyPhase.EDITING) }
            onSubmit()
        }

        fun onResultOpened() = _uiState.update { it.copy(openRecommendationId = null) }

        /** 실패 화면(시안 W51)에서 뒤로 가면 설문으로 돌아간다. 입력은 그대로다 */
        fun onFailureDismissed() {
            if (_uiState.value.phase == SurveyPhase.FAILED) _uiState.update { it.copy(phase = SurveyPhase.EDITING) }
        }

        /**
         * 이전 요청의 결과를 먼저 찾고, 없을 때만 새로 보낸다. 보내기 직전의 사용 현황으로 알던 추천 ID를 남겨
         * 응답을 잃어도 그 뒤에 생긴 추천을 찾는다(리뷰 F1·F2)
         */
        private suspend fun send(survey: AiRoutineSurvey): AiRecommendOutcome {
            pendingKnownIds()?.let { known ->
                val found = findPending(known)
                if (found != null) return found
            }
            val usage =
                try {
                    repository.getUsage()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return AiRecommendOutcome.Failed(notCounted = true) // 아직 보내지 않았다
                }
            if (usage.remainingCount <= 0) return AiRecommendOutcome.LimitExceeded(usage.resetsAt)
            setPendingKnownIds(usage.recommendationIds)
            return repository.recommend(survey, usage.recommendationIds)
        }

        /**
         * 보내기 전에 없던 추천이 있으면 성공이다. 없으면 null이라 새로 보낼 수 있다.
         * 사용 현황을 못 읽으면 확인하지 못한 실패다. 두 번 쓰지 않도록 새로 보내지 않는다
         */
        private suspend fun findPending(known: Set<Long>): AiRecommendOutcome? =
            try {
                repository.findNewRecommendation(known)?.also { setPendingKnownIds(null) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AiRecommendOutcome.Failed(notCounted = false)
            }

        private fun AiRoutineSurveyUiState.applied(outcome: AiRecommendOutcome): AiRoutineSurveyUiState =
            when (outcome) {
                is AiRecommendOutcome.Success ->
                    copy(
                        phase = SurveyPhase.EDITING,
                        remainingCount = outcome.remainingCount,
                        openRecommendationId = outcome.recommendationId,
                    )
                is AiRecommendOutcome.LimitExceeded ->
                    copy(phase = SurveyPhase.EDITING, remainingCount = 0, limitReached = true, resetsOn = outcome.resetsAt?.toLocalDate())
                AiRecommendOutcome.Invalid -> copy(phase = SurveyPhase.EDITING, invalid = true)
                AiRecommendOutcome.InProgress -> copy(phase = SurveyPhase.FAILED, failure = SurveyFailure.IN_PROGRESS)
                is AiRecommendOutcome.Failed ->
                    copy(
                        phase = SurveyPhase.FAILED,
                        failure = if (outcome.notCounted) SurveyFailure.NOT_COUNTED else SurveyFailure.UNCONFIRMED,
                    )
            }

        /** 화면을 나가도 남도록 Repository에, 프로세스가 끝나도 남도록 SavedStateHandle에 함께 둔다 */
        private fun pendingKnownIds(): Set<Long>? = savedStateHandle.get<LongArray>(KEY_PENDING)?.toSet() ?: repository.pendingKnownIds

        private fun setPendingKnownIds(ids: Set<Long>?) {
            savedStateHandle[KEY_PENDING] = ids?.toLongArray()
            repository.pendingKnownIds = ids
        }

        /** 남은 횟수 안내. 못 읽으면 안내만 빠지고 서버가 429로 막는다 */
        private fun loadUsage() {
            viewModelScope.launch {
                val usage =
                    try {
                        repository.getUsage()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        return@launch
                    }
                _uiState.update {
                    it.copy(
                        remainingCount = usage.remainingCount,
                        limitReached = usage.remainingCount <= 0,
                        resetsOn = usage.resetsAt.toLocalDate(),
                    )
                }
            }
        }

        /** 한쪽에 고른 부위는 반대쪽에서 푼다(결정 7, T6) */
        private fun editParts(
            group: PartGroup,
            transform: (Set<BodyPart>) -> Set<BodyPart>,
        ) = edit { input ->
            val own = transform(input.parts(group))
            val other = input.parts(group.other) - own
            if (group == PartGroup.FOCUS) input.copy(focus = own, excluded = other) else input.copy(excluded = own, focus = other)
        }

        /** 만드는 중에는 입력을 바꾸지 않는다 */
        private fun edit(transform: (AiSurveyInput) -> AiSurveyInput) {
            if (_uiState.value.phase == SurveyPhase.SUBMITTING) return
            _uiState.update { it.copy(input = transform(it.input), invalid = false) }
            persist(_uiState.value.input)
        }

        /**
         * 회전·프로세스 복원 값, 없으면 이 앱에서 전에 쓰던 초안, 그것도 없으면 처음 값으로 시작한다(S15P31E101-735).
         * 초안에서 시작했으면 SavedStateHandle에도 옮겨 프로세스가 끝나도 남게 한다
         */
        private fun startingInput(): AiSurveyInput {
            restore()?.let { return it }
            val draft = repository.surveyDraft?.toInput() ?: return initialInput()
            persist(draft)
            return draft
        }

        /** SavedStateHandle과 Repository 초안에 함께 남긴다. 초안은 설문을 나갔다 다시 열어도, 추천을 받은 뒤에도 남는다(S15P31E101-735) */
        private fun persist(input: AiSurveyInput) {
            repository.surveyDraft = input.toDraft()
            savedStateHandle[KEY_TIMES] = input.timesPerWeek
            savedStateHandle[KEY_STYLE] = input.style.name
            savedStateHandle[KEY_GOAL] = input.goal?.name
            savedStateHandle[KEY_GOAL_NOTE] = input.goalNote
            savedStateHandle[KEY_FOCUS] = ArrayList(input.focus.map { it.name })
            savedStateHandle[KEY_EXCLUDED] = ArrayList(input.excluded.map { it.name })
            savedStateHandle[KEY_DISCOMFORT] = ArrayList(input.discomfort.map { it.name })
            savedStateHandle[KEY_DISCOMFORT_NOTE] = input.discomfortNote
            savedStateHandle[KEY_SESSION] = input.sessionLength.name
            savedStateHandle[KEY_EXPERIENCE] = input.experience?.name
            savedStateHandle[KEY_FREE_TEXT] = input.freeText
        }

        private fun restore(): AiSurveyInput? {
            val h = savedStateHandle
            val times = h.get<Int>(KEY_TIMES) ?: return null
            return AiSurveyInput(
                timesPerWeek = times,
                style = h.get<String>(KEY_STYLE).toEnum<AiStyle>() ?: AiStyle.ANY,
                goal = h.get<String>(KEY_GOAL).toEnum<AiGoal>(),
                goalNote = h[KEY_GOAL_NOTE] ?: "",
                focus = h.enumSet<BodyPart>(KEY_FOCUS),
                excluded = h.enumSet<BodyPart>(KEY_EXCLUDED),
                discomfort = h.enumSet<DiscomfortArea>(KEY_DISCOMFORT),
                discomfortNote = h[KEY_DISCOMFORT_NOTE] ?: "",
                sessionLength = h.get<String>(KEY_SESSION).toEnum<SessionLength>() ?: SessionLength.FROM_45_TO_60,
                experience = h.get<String>(KEY_EXPERIENCE).toEnum<Experience>(),
                freeText = h[KEY_FREE_TEXT] ?: "",
            )
        }

        /** 주 횟수는 규칙 추천 화면의 값(없으면 3회), 목표는 건강 목표에서 정한다(결정 7) */
        private fun initialInput() =
            AiSurveyInput(
                timesPerWeek =
                    (savedStateHandle.get<Int>(AiRoutineSurveyNavigation.ARG_TIMES_PER_WEEK) ?: DEFAULT_TIMES)
                        .coerceIn(MIN_TIMES, MAX_TIMES),
                goal = profileGoal(),
            )

        /** 건강 목표를 설문 목표로 옮긴다. 감량은 체중 감량, 증량은 근력 키우기, 유지는 건강 유지다(REQ-WORKOUT-01) */
        private fun profileGoal(): AiGoal? =
            when (savedStateHandle.get<String>(AiRoutineSurveyNavigation.ARG_HEALTH_GOAL).toEnum<HealthGoal>()) {
                HealthGoal.LOSE -> AiGoal.WEIGHT_LOSS
                HealthGoal.GAIN -> AiGoal.STRENGTH
                HealthGoal.MAINTAIN -> AiGoal.HEALTH
                null -> null
            }

        private companion object {
            const val MIN_TIMES = 1
            const val MAX_TIMES = 7
            const val DEFAULT_TIMES = 3
            const val KEY_TIMES = "survey.times"
            const val KEY_STYLE = "survey.style"
            const val KEY_GOAL = "survey.goal"
            const val KEY_GOAL_NOTE = "survey.goalNote"
            const val KEY_FOCUS = "survey.focus"
            const val KEY_EXCLUDED = "survey.excluded"
            const val KEY_DISCOMFORT = "survey.discomfort"
            const val KEY_DISCOMFORT_NOTE = "survey.discomfortNote"
            const val KEY_SESSION = "survey.session"
            const val KEY_EXPERIENCE = "survey.experience"
            const val KEY_FREE_TEXT = "survey.freeText"
            const val KEY_PENDING = "survey.pendingKnownIds"
        }
    }

private inline fun <reified E : Enum<E>> String?.toEnum(): E? = enumValues<E>().find { it.name == this }

private inline fun <reified E : Enum<E>> SavedStateHandle.enumSet(key: String): Set<E> =
    get<ArrayList<String>>(key).orEmpty().mapNotNull { it.toEnum<E>() }.toSet()
