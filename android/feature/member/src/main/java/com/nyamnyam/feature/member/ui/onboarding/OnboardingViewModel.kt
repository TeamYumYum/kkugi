package com.nyamnyam.feature.member.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.MemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDate
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.HeightCm
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.Nickname
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.OnboardingResult
import com.nyamnyam.feature.member.data.model.WeightKg
import com.nyamnyam.feature.member.data.model.errorOrNull
import com.nyamnyam.feature.member.data.model.valueOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * 온보딩 네 단계의 입력과 현재 단계를 들고, "다음"을 누를 때 그 단계의 규칙을 확인한다(REQ-MEMBER-05·09).
 * 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 *
 * 단계와 입력은 [SavedStateHandle]에 남겨 화면 회전과 프로세스 복원 뒤에도 이어 쓴다. 앱을 완전히 끄면 처음부터 다시
 * 입력한다. feature 모듈은 Room을 쓰지 않고, REQ-MEMBER-07은 온보딩 화면이 다시 나오는 것까지만 요구한다.
 */
@HiltViewModel
class OnboardingViewModel internal constructor(
    private val repository: MemberRepository,
    private val savedStateHandle: SavedStateHandle,
    private val today: () -> LocalDate,
) : ViewModel() {
    @Inject
    constructor(
        repository: MemberRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(repository, savedStateHandle, { LocalDate.now(KOREA) })

    private val _uiState = MutableStateFlow(restore())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val _events = Channel<OnboardingEvent>(Channel.BUFFERED)
    val events: Flow<OnboardingEvent> = _events.receiveAsFlow()

    /** G 전용 진입. 이미 저장한 단계는 화면 재생성과 프로세스 복원에서 유지한다. */
    fun onGEntered() {
        if (savedStateHandle.get<Boolean>("onboarding.gFlow") == true) return
        savedStateHandle["onboarding.gFlow"] = true
        if (_uiState.value.step != OnboardingStep.MEET) {
            update { it.copy(step = OnboardingStep.NICKNAME, errors = OnboardingErrors()) }
        }
    }

    /** 기존 이동 함수는 보존하고 G 화면에서만 세 입력 단계를 사용한다. */
    fun onGNext() {
        val state = _uiState.value
        if (state.isSubmitting || state.loginRequired) return
        when (state.step) {
            OnboardingStep.NICKNAME ->
                nextIfValid(
                    OnboardingErrors(nickname = Nickname.check(state.nickname).errorOrNull()),
                    OnboardingStep.GOAL,
                )
            OnboardingStep.GOAL -> nextIfValid(OnboardingErrors(healthGoalMissing = state.healthGoal == null), OnboardingStep.BODY)
            OnboardingStep.BODY, OnboardingStep.ACTIVITY -> {
                val errors = bodyErrors(state).copy(activityLevelMissing = state.activityLevel == null)
                if (errors == OnboardingErrors()) submit() else update { it.copy(step = OnboardingStep.BODY, errors = errors) }
            }
            OnboardingStep.MEET -> finish()
        }
    }

    fun onGBack() {
        val state = _uiState.value
        if (state.isSubmitting || state.loginRequired) return
        val previous =
            when (state.step) {
                OnboardingStep.NICKNAME -> return
                OnboardingStep.GOAL -> OnboardingStep.NICKNAME
                OnboardingStep.BODY, OnboardingStep.ACTIVITY -> OnboardingStep.GOAL
                OnboardingStep.MEET -> return finish()
            }
        update { it.copy(step = previous, errors = OnboardingErrors()) }
    }

    fun onGRetry() {
        if (_uiState.value.step == OnboardingStep.BODY || _uiState.value.step == OnboardingStep.ACTIVITY) onGNext()
    }

    init {
        if (!savedStateHandle.contains(KEY_STEP)) {
            fillSuggestedNickname()
        }
        // 프로세스 복원으로 마지막 단계에서 다시 시작해도 하루 목표를 읽는다. 서버 값이라 저장하지 않았다
        if (_uiState.value.step == OnboardingStep.MEET) loadDailyTarget()
    }

    fun onHealthGoalSelect(goal: HealthGoal) {
        update { it.copy(healthGoal = goal, errors = it.errors.copy(healthGoalMissing = false)) }
    }

    fun onGenderSelect(gender: Gender) {
        update { it.copy(gender = gender, errors = it.errors.copy(genderMissing = false)) }
    }

    /** 숫자만 남기고 8자리까지 받는다. 점은 화면이 넣어 보여 준다. */
    fun onBirthDateChange(text: String) {
        val digits = birthDateInput(text)
        update { it.copy(birthDate = digits, errors = it.errors.copy(birthDate = null)) }
    }

    fun onHeightChange(text: String) {
        update { it.copy(height = decimalInput(text), errors = it.errors.copy(height = null)) }
    }

    fun onWeightChange(text: String) {
        update { it.copy(weight = decimalInput(text), errors = it.errors.copy(weight = null)) }
    }

    fun onActivityLevelSelect(level: ActivityLevel) {
        update { it.copy(activityLevel = level, errors = it.errors.copy(activityLevelMissing = false)) }
    }

    fun onNicknameChange(text: String) {
        update { it.copy(nickname = text, errors = it.errors.copy(nickname = null)) }
    }

    /** 지금 단계의 입력을 확인한다. 맞으면 다음 단계로 가고, 닉네임 단계면 온보딩을 낸다. 틀리면 그 항목을 표시하고 머문다. */
    fun onNext() {
        val state = _uiState.value
        when (state.step) {
            OnboardingStep.GOAL -> nextIfValid(OnboardingErrors(healthGoalMissing = state.healthGoal == null), OnboardingStep.BODY)
            OnboardingStep.BODY -> nextIfValid(bodyErrors(state), OnboardingStep.ACTIVITY)
            OnboardingStep.ACTIVITY ->
                nextIfValid(OnboardingErrors(activityLevelMissing = state.activityLevel == null), OnboardingStep.NICKNAME)
            OnboardingStep.NICKNAME -> submit()
            OnboardingStep.MEET -> finish()
        }
    }

    /** 저장에 실패한 뒤 스낵바의 "다시 시도". */
    fun onRetry() {
        if (_uiState.value.step == OnboardingStep.NICKNAME) submit()
    }

    /** 이전 단계로 간다. 첫 만남에서는 제출을 되돌리지 않고 홈으로 간다. 내는 중에는 움직이지 않는다. */
    fun onBack() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val previous =
            when (state.step) {
                OnboardingStep.GOAL -> return
                OnboardingStep.BODY -> OnboardingStep.GOAL
                OnboardingStep.ACTIVITY -> OnboardingStep.BODY
                OnboardingStep.NICKNAME -> OnboardingStep.ACTIVITY
                OnboardingStep.MEET -> return finish()
            }
        update { it.copy(step = previous, errors = OnboardingErrors()) }
    }

    /** 첫 만남의 "홈으로 가기". */
    fun onFinish() {
        finish()
    }

    private fun nextIfValid(
        errors: OnboardingErrors,
        next: OnboardingStep,
    ) {
        if (errors == OnboardingErrors()) {
            update { it.copy(step = next, errors = OnboardingErrors()) }
        } else {
            update { it.copy(errors = errors) }
        }
    }

    private fun bodyErrors(state: OnboardingUiState): OnboardingErrors =
        OnboardingErrors(
            genderMissing = state.gender == null,
            birthDate = BirthDate.check(state.birthDate, today()).errorOrNull(),
            height = HeightCm.check(state.height).errorOrNull(),
            weight = WeightKg.check(state.weight).errorOrNull(),
        )

    private fun submit() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val nickname = Nickname.check(state.nickname)
        val nicknameValue = nickname.valueOrNull()
        if (nicknameValue == null) {
            update { it.copy(errors = OnboardingErrors(nickname = nickname.errorOrNull())) }
            return
        }
        val profile = profileOf(state, nicknameValue) ?: return
        update { it.copy(isSubmitting = true, errors = OnboardingErrors()) }
        viewModelScope.launch {
            val result =
                try {
                    repository.completeOnboarding(profile)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    OnboardingResult.Failure
                }
            when (result) {
                is OnboardingResult.Completed -> {
                    update { it.copy(step = OnboardingStep.MEET, nickname = result.nickname, isSubmitting = false) }
                    loadDailyTarget()
                }
                OnboardingResult.AlreadyOnboarded -> {
                    update { it.copy(isSubmitting = false) }
                    finish()
                }
                is OnboardingResult.Rejected -> update { showRejection(it.copy(isSubmitting = false), result.reason) }
                OnboardingResult.LoginRequired -> update { it.copy(isSubmitting = false, loginRequired = true) }
                OnboardingResult.Failure -> {
                    update { it.copy(isSubmitting = false) }
                    _events.send(OnboardingEvent.SubmitFailed)
                }
            }
        }
    }

    /** 서버가 거절한 항목을 그 단계에 표시한다. 닉네임은 지금 단계에 머물고, 신체 정보는 그 단계로 돌아간다 */
    private fun showRejection(
        state: OnboardingUiState,
        reason: OnboardingRejection,
    ): OnboardingUiState {
        val nicknameLength =
            if (Nickname.length(state.nickname) < Nickname.MIN_LENGTH) NicknameError.TOO_SHORT else NicknameError.TOO_LONG
        val body = state.copy(step = OnboardingStep.BODY)
        return when (reason) {
            OnboardingRejection.NICKNAME_LENGTH -> state.copy(errors = OnboardingErrors(nickname = nicknameLength))
            OnboardingRejection.NICKNAME_CHARACTER ->
                state.copy(errors = OnboardingErrors(nickname = NicknameError.INVALID_CHARACTER))
            OnboardingRejection.HEIGHT_OUT_OF_RANGE -> body.copy(errors = OnboardingErrors(height = MeasureError.OUT_OF_RANGE))
            OnboardingRejection.WEIGHT_OUT_OF_RANGE -> body.copy(errors = OnboardingErrors(weight = MeasureError.OUT_OF_RANGE))
            OnboardingRejection.BIRTH_DATE_IN_FUTURE -> body.copy(errors = OnboardingErrors(birthDate = BirthDateError.FUTURE))
            OnboardingRejection.UNDER_MIN_AGE -> body.copy(errors = OnboardingErrors(birthDate = BirthDateError.TOO_YOUNG))
        }
    }

    /**
     * 앞 단계에서 확인을 마친 값으로 보낼 값을 만든다. 복원된 상태처럼 앞 단계 값이 비어 있으면 그 단계로 돌려보낸다.
     */
    private fun profileOf(
        state: OnboardingUiState,
        nickname: String,
    ): OnboardingProfile? {
        val healthGoal = state.healthGoal
        val gender = state.gender
        val birthDate = BirthDate.check(state.birthDate, today()).valueOrNull()
        val height = HeightCm.check(state.height).valueOrNull()
        val weight = WeightKg.check(state.weight).valueOrNull()
        val activityLevel = state.activityLevel
        val invalidStep =
            when {
                healthGoal == null -> OnboardingStep.GOAL
                gender == null || birthDate == null || height == null || weight == null -> OnboardingStep.BODY
                activityLevel == null -> OnboardingStep.ACTIVITY
                else -> null
            }
        if (invalidStep != null) {
            update { it.copy(step = invalidStep) }
            onNext()
            return null
        }
        return OnboardingProfile(
            nickname = nickname,
            healthGoal = healthGoal!!,
            gender = gender!!,
            birthDate = birthDate!!,
            heightCm = height!!,
            weightKg = weight!!,
            activityLevel = activityLevel!!,
        )
    }

    private fun finish() {
        viewModelScope.launch { _events.send(OnboardingEvent.Finished) }
    }

    private fun fillSuggestedNickname() {
        viewModelScope.launch {
            val suggested =
                try {
                    repository.suggestedNickname()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            if (!suggested.isNullOrBlank()) {
                update { if (it.nickname.isEmpty()) it.copy(nickname = suggested, hasSuggestedNickname = true) else it }
            }
        }
    }

    private fun update(transform: (OnboardingUiState) -> OnboardingUiState) {
        _uiState.update(transform)
        save(_uiState.value)
    }

    /** 마지막 단계의 하루 목표를 읽는다. 실패하면 "계산 중"으로 둔다(S15P31E101-333 플랜 D3) */
    private fun loadDailyTarget() {
        viewModelScope.launch {
            val kcal =
                try {
                    repository.loadDailyTargetKcal()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            if (kcal != null) update { it.copy(dailyTargetKcal = kcal) }
        }
    }

    private fun save(state: OnboardingUiState) {
        savedStateHandle[KEY_STEP] = state.step.name
        savedStateHandle[KEY_HEALTH_GOAL] = state.healthGoal?.name
        savedStateHandle[KEY_GENDER] = state.gender?.name
        savedStateHandle[KEY_BIRTH_DATE] = state.birthDate
        savedStateHandle[KEY_HEIGHT] = state.height
        savedStateHandle[KEY_WEIGHT] = state.weight
        savedStateHandle[KEY_ACTIVITY_LEVEL] = state.activityLevel?.name
        savedStateHandle[KEY_NICKNAME] = state.nickname
        savedStateHandle[KEY_HAS_SUGGESTED_NICKNAME] = state.hasSuggestedNickname
    }

    private fun restore(): OnboardingUiState =
        OnboardingUiState(
            step = savedStateHandle.get<String>(KEY_STEP)?.let(OnboardingStep::valueOf) ?: OnboardingStep.GOAL,
            healthGoal = savedStateHandle.get<String>(KEY_HEALTH_GOAL)?.let(HealthGoal::valueOf),
            gender = savedStateHandle.get<String>(KEY_GENDER)?.let(Gender::valueOf),
            birthDate = savedStateHandle[KEY_BIRTH_DATE] ?: "",
            height = savedStateHandle[KEY_HEIGHT] ?: "",
            weight = savedStateHandle[KEY_WEIGHT] ?: "",
            activityLevel = savedStateHandle.get<String>(KEY_ACTIVITY_LEVEL)?.let(ActivityLevel::valueOf),
            nickname = savedStateHandle[KEY_NICKNAME] ?: "",
            hasSuggestedNickname = savedStateHandle[KEY_HAS_SUGGESTED_NICKNAME] ?: false,
        )

    private companion object {
        val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

        const val KEY_STEP = "onboarding.step"
        const val KEY_HEALTH_GOAL = "onboarding.healthGoal"
        const val KEY_GENDER = "onboarding.gender"
        const val KEY_BIRTH_DATE = "onboarding.birthDate"
        const val KEY_HEIGHT = "onboarding.height"
        const val KEY_WEIGHT = "onboarding.weight"
        const val KEY_ACTIVITY_LEVEL = "onboarding.activityLevel"
        const val KEY_NICKNAME = "onboarding.nickname"
        const val KEY_HAS_SUGGESTED_NICKNAME = "onboarding.hasSuggestedNickname"
    }
}
