package com.nyamnyam.feature.member.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.MemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.AvatarChangeResult
import com.nyamnyam.feature.member.data.model.BirthDate
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.HeightCm
import com.nyamnyam.feature.member.data.model.LatestWeightResult
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.Nickname
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.data.model.ProfileUpdateResult
import com.nyamnyam.feature.member.data.model.errorOrNull
import com.nyamnyam.feature.member.data.model.valueOrNull
import com.nyamnyam.feature.member.ui.onboarding.birthDateInput
import com.nyamnyam.feature.member.ui.onboarding.decimalInput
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
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * 프로필을 서버에서 읽어 입력란에 채우고, "저장하기"를 누르면 온보딩과 같은 규칙으로 확인한 뒤 통째로 저장한다(REQ-MEMBER-08·09).
 * 몸무게는 화면에 두지 않는다. 몸무게는 마이의 체중 기록에서 보고 바꾼다(S15P31E101-334). 수정 요청은 몸무게를 보내지 않지만
 * 프로필 모델이 시작 체중을 가지므로, 불러온 시작 체중을 폼 밖에 들고 있다가 저장할 때 그대로 넘긴다.
 * 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 *
 * 그림도 고르기만 하고 "저장"을 눌러야 반영한다(S15P31E101-701). 수정 API가 그림을 받지 않아, 저장하면 프로필을 저장한 뒤 그림 변경 API를 이어 부른다.
 * 저장하지 않고 나가면 그림도 버려진다.
 *
 * 고치던 입력은 [SavedStateHandle]에 남겨 화면 회전과 프로세스 복원 뒤에도 이어 쓴다. 복원했으면 서버를 다시 부르지 않는다.
 * 화면을 다시 열면 새 ViewModel이 서버에서 다시 읽으므로 저장한 값이 보인다.
 */
@HiltViewModel
class ProfileViewModel internal constructor(
    private val repository: MemberRepository,
    private val savedStateHandle: SavedStateHandle,
    private val today: () -> LocalDate,
) : ViewModel() {
    @Inject
    constructor(
        repository: MemberRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(repository, savedStateHandle, { LocalDate.now(KOREA) })

    /** 불러온 시작 체중. 화면에 보이지 않고 고치지 않는다. 읽기 전에는 null이다 */
    private var startWeightKg: BigDecimal? = savedStateHandle.get<String>(KEY_START_WEIGHT)?.let(::BigDecimal)

    private val _uiState = MutableStateFlow(restore())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private val _events = Channel<ProfileEvent>(Channel.BUFFERED)
    val events: Flow<ProfileEvent> = _events.receiveAsFlow()

    private val _gLatestWeight = MutableStateFlow<BigDecimal?>(null)
    val gLatestWeight: StateFlow<BigDecimal?> = _gLatestWeight.asStateFlow()

    /** G 프로필의 읽기 전용 몸무게. 화면에 돌아오면 현재 기록을 다시 읽는다. */
    fun onGResumed() {
        viewModelScope.launch {
            val result =
                try {
                    repository.loadLatestWeight()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LatestWeightResult.Failure
                }
            when (result) {
                is LatestWeightResult.Loaded -> _gLatestWeight.value = result.weightKg
                LatestWeightResult.LoginRequired -> update { it.copy(exit = ProfileExit.LOGIN) }
                LatestWeightResult.Failure -> _gLatestWeight.value = null
            }
        }
    }

    init {
        if (_uiState.value.form == null) load()
    }

    /** 불러오기에 실패한 뒤의 "다시 시도". */
    fun onRetryLoad() {
        if (_uiState.value.status == ProfileStatus.LOAD_FAILED) load()
    }

    fun onNicknameChange(text: String) {
        updateForm({ it.copy(nickname = text) }) { it.copy(nickname = null) }
    }

    fun onHealthGoalSelect(goal: HealthGoal) {
        updateForm({ it.copy(healthGoal = goal) }) { it }
    }

    fun onGenderSelect(gender: Gender) {
        updateForm({ it.copy(gender = gender) }) { it }
    }

    fun onBirthDateChange(text: String) {
        updateForm({ it.copy(birthDate = birthDateInput(text)) }) { it.copy(birthDate = null) }
    }

    fun onHeightChange(text: String) {
        updateForm({ it.copy(height = decimalInput(text)) }) { it.copy(height = null) }
    }

    fun onActivityLevelSelect(level: ActivityLevel) {
        updateForm({ it.copy(activityLevel = level) }) { it }
    }

    /** 입력을 규칙으로 확인하고, 모두 맞으면 저장한다. 틀리면 그 항목을 표시하고 저장하지 않는다. 저장 중에는 무시한다. */
    fun onSave() {
        val state = _uiState.value
        val form = state.form ?: return
        val startWeightKg = startWeightKg ?: return
        if (state.isSaving) return
        val nickname = Nickname.check(form.nickname)
        val birthDate = BirthDate.check(form.birthDate, today())
        val height = HeightCm.check(form.height)
        val errors =
            ProfileErrors(
                nickname = nickname.errorOrNull(),
                birthDate = birthDate.errorOrNull(),
                height = height.errorOrNull(),
            )
        if (errors != ProfileErrors()) {
            update { it.copy(errors = errors) }
            return
        }
        val profile =
            MemberProfile(
                nickname = nickname.valueOrNull()!!,
                healthGoal = form.healthGoal,
                gender = form.gender,
                birthDate = birthDate.valueOrNull()!!,
                heightCm = height.valueOrNull()!!,
                startWeightKg = startWeightKg,
                activityLevel = form.activityLevel,
            )
        val pickedAvatar = state.avatar
        update { it.copy(isSaving = true, errors = ProfileErrors()) }
        viewModelScope.launch {
            val result =
                try {
                    repository.updateProfile(profile)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ProfileUpdateResult.Failure
                }
            when (result) {
                is ProfileUpdateResult.Updated -> {
                    keep(result.profile)
                    val saved = formOf(result.profile)
                    // 화면의 그림은 고른 그대로 두고, 서버가 아는 그림만 맞춘다
                    update { it.copy(form = saved, savedForm = saved, savedAvatar = result.profile.avatar) }
                    saveAvatar(pickedAvatar, result.profile.avatar)
                }
                is ProfileUpdateResult.Rejected ->
                    update { it.copy(isSaving = false, errors = rejectionErrors(form, result.reason)) }
                ProfileUpdateResult.LoginRequired -> update { it.copy(isSaving = false, exit = ProfileExit.LOGIN) }
                ProfileUpdateResult.OnboardingRequired -> update { it.copy(isSaving = false, exit = ProfileExit.ONBOARDING) }
                ProfileUpdateResult.Failure -> {
                    update { it.copy(isSaving = false) }
                    _events.send(ProfileEvent.SaveFailed)
                }
            }
        }
    }

    /**
     * 고른 그림을 화면에 보인다. 서버에는 "저장"을 누를 때 보낸다. 읽기 전이거나 저장 중이거나 지금 그림과 같으면 무시한다.
     */
    fun onAvatarSelect(avatar: ProfileAvatar) {
        val state = _uiState.value
        if (state.form == null || state.isSaving || state.avatar == avatar) return
        update { it.copy(avatar = avatar) }
    }

    /**
     * 프로필 저장을 마친 뒤 고른 그림이 서버 그림과 다르면 그림을 바꾼다. 그림까지 바뀌어야 저장을 마친 것이다.
     * 실패하면 고른 그림을 그대로 둔 채 저장 실패로 알려, 다시 시도하면 그림만 다시 보낸다.
     */
    private suspend fun saveAvatar(
        picked: ProfileAvatar,
        serverAvatar: ProfileAvatar,
    ) {
        if (picked == serverAvatar) {
            update { it.copy(isSaving = false) }
            _events.send(ProfileEvent.Saved)
            return
        }
        val result =
            try {
                repository.changeAvatar(picked)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AvatarChangeResult.Failure
            }
        when (result) {
            is AvatarChangeResult.Changed -> {
                update { it.copy(isSaving = false, avatar = result.profile.avatar, savedAvatar = result.profile.avatar) }
                _events.send(ProfileEvent.Saved)
            }
            AvatarChangeResult.LoginRequired -> update { it.copy(isSaving = false, exit = ProfileExit.LOGIN) }
            AvatarChangeResult.OnboardingRequired -> update { it.copy(isSaving = false, exit = ProfileExit.ONBOARDING) }
            AvatarChangeResult.Failure -> {
                update { it.copy(isSaving = false) }
                _events.send(ProfileEvent.SaveFailed)
            }
        }
    }

    /** 저장에 실패한 뒤 스낵바의 "다시 시도". */
    fun onRetrySave() {
        onSave()
    }

    private fun load() {
        update { it.copy(status = ProfileStatus.LOADING) }
        viewModelScope.launch {
            val result =
                try {
                    repository.loadProfile()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ProfileLoadResult.Failure
                }
            when (result) {
                is ProfileLoadResult.Loaded -> {
                    keep(result.profile)
                    update {
                        it.copy(
                            status = ProfileStatus.READY,
                            form = formOf(result.profile),
                            savedForm = formOf(result.profile),
                            errors = ProfileErrors(),
                            avatar = result.profile.avatar,
                            savedAvatar = result.profile.avatar,
                        )
                    }
                }
                ProfileLoadResult.LoginRequired -> update { it.copy(exit = ProfileExit.LOGIN) }
                ProfileLoadResult.OnboardingRequired -> update { it.copy(exit = ProfileExit.ONBOARDING) }
                ProfileLoadResult.Failure -> update { it.copy(status = ProfileStatus.LOAD_FAILED) }
            }
        }
    }

    /** 서버가 거절한 항목을 그 입력란에 표시한다. 닉네임 길이는 지금 길이로 짧은지 긴지 가른다. */
    private fun rejectionErrors(
        form: ProfileForm,
        reason: OnboardingRejection,
    ): ProfileErrors =
        when (reason) {
            OnboardingRejection.NICKNAME_LENGTH ->
                ProfileErrors(
                    nickname =
                        if (Nickname.length(form.nickname) < Nickname.MIN_LENGTH) NicknameError.TOO_SHORT else NicknameError.TOO_LONG,
                )
            OnboardingRejection.NICKNAME_CHARACTER -> ProfileErrors(nickname = NicknameError.INVALID_CHARACTER)
            OnboardingRejection.HEIGHT_OUT_OF_RANGE -> ProfileErrors(height = MeasureError.OUT_OF_RANGE)
            // 수정 요청에는 몸무게가 없어 서버가 이 이유로 거절하지 않는다. 표시할 입력란도 없다
            OnboardingRejection.WEIGHT_OUT_OF_RANGE -> ProfileErrors()
            OnboardingRejection.BIRTH_DATE_IN_FUTURE -> ProfileErrors(birthDate = BirthDateError.FUTURE)
            OnboardingRejection.UNDER_MIN_AGE -> ProfileErrors(birthDate = BirthDateError.TOO_YOUNG)
        }

    /** 입력 하나를 바꾸고 그 항목의 오류를 지운다. 읽기 전이나 저장 중에는 바꾸지 않는다. */
    private fun updateForm(
        transform: (ProfileForm) -> ProfileForm,
        clearError: (ProfileErrors) -> ProfileErrors,
    ) {
        update { state ->
            val form = state.form
            if (form == null || state.isSaving) state else state.copy(form = transform(form), errors = clearError(state.errors))
        }
    }

    /** 서버가 준 시작 체중을 들고, 프로세스가 다시 만들어져도 남게 한다. */
    private fun keep(profile: MemberProfile) {
        startWeightKg = profile.startWeightKg
        savedStateHandle[KEY_START_WEIGHT] = profile.startWeightKg.toPlainString()
    }

    private fun update(transform: (ProfileUiState) -> ProfileUiState) {
        _uiState.update(transform)
        save(_uiState.value.form, _uiState.value.avatar)
    }

    private fun save(
        form: ProfileForm?,
        avatar: ProfileAvatar,
    ) {
        if (form == null) return
        savedStateHandle[KEY_AVATAR] = avatar.name
        savedStateHandle[KEY_NICKNAME] = form.nickname
        savedStateHandle[KEY_HEALTH_GOAL] = form.healthGoal.name
        savedStateHandle[KEY_GENDER] = form.gender.name
        savedStateHandle[KEY_BIRTH_DATE] = form.birthDate
        savedStateHandle[KEY_HEIGHT] = form.height
        savedStateHandle[KEY_ACTIVITY_LEVEL] = form.activityLevel.name
    }

    /** 남긴 입력과 시작 체중이 모두 있으면 읽은 상태로 되살린다. 하나라도 없으면 서버에서 다시 읽는다. */
    private fun restore(): ProfileUiState {
        val nickname = savedStateHandle.get<String>(KEY_NICKNAME)
        val healthGoal = savedStateHandle.get<String>(KEY_HEALTH_GOAL)?.let(HealthGoal::valueOf)
        val gender = savedStateHandle.get<String>(KEY_GENDER)?.let(Gender::valueOf)
        val birthDate = savedStateHandle.get<String>(KEY_BIRTH_DATE)
        val height = savedStateHandle.get<String>(KEY_HEIGHT)
        val activityLevel = savedStateHandle.get<String>(KEY_ACTIVITY_LEVEL)?.let(ActivityLevel::valueOf)
        // 그림을 남기기 전 버전이 남긴 상태에는 없으므로 기본 그림으로 되살린다. 화면을 다시 열면 서버 값을 읽는다
        val avatar = savedStateHandle.get<String>(KEY_AVATAR)?.let(ProfileAvatar::valueOf) ?: ProfileAvatar.FRONT
        if (nickname == null ||
            healthGoal == null ||
            gender == null ||
            birthDate == null ||
            height == null ||
            startWeightKg == null ||
            activityLevel == null
        ) {
            return ProfileUiState()
        }
        return ProfileUiState(
            status = ProfileStatus.READY,
            form = ProfileForm(nickname, healthGoal, gender, birthDate, height, activityLevel),
            avatar = avatar,
        )
    }

    private companion object {
        val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

        const val KEY_NICKNAME = "profile.nickname"
        const val KEY_HEALTH_GOAL = "profile.healthGoal"
        const val KEY_GENDER = "profile.gender"
        const val KEY_BIRTH_DATE = "profile.birthDate"
        const val KEY_HEIGHT = "profile.height"
        const val KEY_START_WEIGHT = "profile.startWeight"
        const val KEY_ACTIVITY_LEVEL = "profile.activityLevel"
        const val KEY_AVATAR = "profile.avatar"

        /** 서버 값을 입력란 글자로 바꾼다. 키는 끝의 0을 지우고(`163.00` -> `163`), 생년월일은 숫자 8자리로 둔다 */
        fun formOf(profile: MemberProfile): ProfileForm =
            ProfileForm(
                nickname = profile.nickname,
                healthGoal = profile.healthGoal,
                gender = profile.gender,
                birthDate = birthDateInput(profile.birthDate.toString()),
                height = profile.heightCm.stripTrailingZeros().toPlainString(),
                activityLevel = profile.activityLevel,
            )
    }
}
