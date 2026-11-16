package com.nyamnyam.feature.member.ui.profile

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.AvatarChangeResult
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.data.model.ProfileUpdateResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/**
 * 프로필 ViewModel(REQ-MEMBER-08·09). Hilt 없이 생성자로 만들고(ADR-06), 오늘 날짜는 2026-10-20으로 고정한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 10, 20)

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun repository(vararg loads: ProfileLoadResult = arrayOf(ProfileLoadResult.Loaded(SERVER_PROFILE))) =
        FakeMemberRepository(profileLoadResults = loads.toList())

    private fun viewModel(
        repository: FakeMemberRepository = repository(),
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) = ProfileViewModel(repository, savedStateHandle, { today })

    /** [ProfileViewModel.events]를 테스트가 끝날 때까지 모은다. */
    private fun TestScope.collectEvents(viewModel: ProfileViewModel): List<ProfileEvent> {
        val events = mutableListOf<ProfileEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return events
    }

    private val ProfileViewModel.form: ProfileForm get() = uiState.value.form!!

    /** S15P31E101-624 D9. 읽은 직후에는 저장할 것이 없고, 고치면 생기고, 저장하면 다시 없어진다 */
    @Test
    fun dirtyFollowsEditsAndSave() =
        runTest {
            val repository = repository()
            repository.profileUpdateResults = listOf(ProfileUpdateResult.Updated(SERVER_PROFILE.copy(nickname = "새이름")))
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isDirty)

            viewModel.onNicknameChange("새이름")
            assertTrue(viewModel.uiState.value.isDirty)

            viewModel.onSave()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isDirty)

            // 원래 값으로 되돌리면 저장된 값과 달라지므로 다시 저장할 것이 생긴다
            viewModel.onNicknameChange(SERVER_PROFILE.nickname)
            assertTrue(viewModel.uiState.value.isDirty)
        }

    /** S15P31E101-701. 그림만 골라도 저장할 것이 생긴다. 서버는 부르지 않는다 */
    @Test
    fun avatarPickMakesDirtyWithoutCallingServer() =
        runTest {
            val repository = repository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onAvatarSelect(ProfileAvatar.WINK)
            advanceUntilIdle()

            assertEquals(ProfileAvatar.WINK, viewModel.uiState.value.avatar)
            assertTrue(viewModel.uiState.value.isDirty)
            assertTrue(repository.changedAvatars.isEmpty())
            assertTrue(repository.updatedProfiles.isEmpty())

            // 원래 그림으로 되돌리면 저장할 것이 없어진다
            viewModel.onAvatarSelect(ProfileAvatar.FRONT)
            assertFalse(viewModel.uiState.value.isDirty)
        }

    /** 저장에 실패하거나 서버가 거절하면 저장할 것이 그대로 남는다(리뷰 F6) */
    @Test
    fun failedSaveStaysDirty() =
        runTest {
            val repository = repository()
            repository.profileUpdateResults = listOf(ProfileUpdateResult.Failure)
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onNicknameChange("새이름")
            viewModel.onSave()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isSaving)
            assertTrue(viewModel.uiState.value.isDirty)
        }

    /** 프로세스가 다시 만들어져 저장된 값을 모르면 저장할 것이 있다고 본다. 고친 내용을 조용히 버리지 않으려는 것이다 */
    @Test
    fun restoredStateIsDirtyUntilSaved() =
        runTest {
            val handle = SavedStateHandle()
            val first = viewModel(savedStateHandle = handle)
            advanceUntilIdle()
            first.onNicknameChange("고치던중")

            val restored = viewModel(savedStateHandle = handle)
            advanceUntilIdle()

            assertEquals("고치던중", restored.form.nickname)
            assertTrue(restored.uiState.value.isDirty)
        }

    /** 복원한 뒤 저장하면 저장된 값을 알게 되어 저장할 것이 없어진다(리뷰 F6) */
    @Test
    fun restoredStateIsCleanAfterSave() =
        runTest {
            val handle = SavedStateHandle()
            val first = viewModel(savedStateHandle = handle)
            advanceUntilIdle()
            first.onNicknameChange("고치던중")
            val repository = repository()
            repository.profileUpdateResults = listOf(ProfileUpdateResult.Updated(SERVER_PROFILE.copy(nickname = "고치던중")))
            val restored = viewModel(repository, handle)
            advanceUntilIdle()

            restored.onSave()
            advanceUntilIdle()

            assertFalse(restored.uiState.value.isDirty)
        }

    @Test
    fun loadFillsForm() =
        runTest {
            val viewModel = viewModel()
            assertEquals(ProfileStatus.LOADING, viewModel.uiState.value.status)

            advanceUntilIdle()

            assertEquals(ProfileStatus.READY, viewModel.uiState.value.status)
            assertEquals(
                ProfileForm(
                    nickname = "지현",
                    healthGoal = HealthGoal.LOSE,
                    gender = Gender.FEMALE,
                    birthDate = "19980314",
                    // S15P31E101-334 플랜 T2. 폼에는 몸무게가 없다
                    height = "163",
                    activityLevel = ActivityLevel.MODERATE,
                ),
                viewModel.form,
            )
        }

    @Test
    fun loadFailureShowsRetry() =
        runTest {
            val repository = repository(ProfileLoadResult.Failure, ProfileLoadResult.Loaded(SERVER_PROFILE))
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            assertEquals(ProfileStatus.LOAD_FAILED, viewModel.uiState.value.status)
            assertNull(viewModel.uiState.value.form)

            viewModel.onRetryLoad()
            advanceUntilIdle()

            assertEquals(ProfileStatus.READY, viewModel.uiState.value.status)
            assertEquals(2, repository.profileLoads)
        }

    @Test
    fun saveSendsCheckedValuesAndShowsServerValues() =
        runTest {
            val repository = repository()
            val saved = SERVER_PROFILE.copy(nickname = "꾸기 왕", heightCm = BigDecimal("175.55"))
            repository.profileUpdateResults = listOf(ProfileUpdateResult.Updated(saved))
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onNicknameChange("  꾸기   왕 ")
            viewModel.onHealthGoalSelect(HealthGoal.GAIN)
            viewModel.onGenderSelect(Gender.MALE)
            viewModel.onBirthDateChange("1990.01.02")
            viewModel.onHeightChange("175.555") // 셋째 자리는 입력에서 버린다(S15P31E101-741)
            viewModel.onActivityLevelSelect(ActivityLevel.VERY_ACTIVE)
            viewModel.onSave()
            assertTrue(viewModel.uiState.value.isSaving)
            advanceUntilIdle()

            assertEquals(
                listOf(
                    MemberProfile(
                        nickname = "꾸기 왕",
                        healthGoal = HealthGoal.GAIN,
                        gender = Gender.MALE,
                        birthDate = LocalDate.of(1990, 1, 2),
                        heightCm = BigDecimal("175.55"),
                        startWeightKg = SERVER_PROFILE.startWeightKg,
                        activityLevel = ActivityLevel.VERY_ACTIVE,
                    ),
                ),
                repository.updatedProfiles,
            )
            assertFalse(viewModel.uiState.value.isSaving)
            assertEquals("꾸기 왕", viewModel.form.nickname)
            assertEquals("175.55", viewModel.form.height)
            assertEquals(listOf(ProfileEvent.Saved), events)
        }

    @Test
    fun nicknameRuleViolationBlocksSave() =
        runTest {
            val repository = repository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            val cases =
                mapOf(
                    "   " to NicknameError.REQUIRED,
                    "a" to NicknameError.TOO_SHORT,
                    "열세글자닉네임입니다요요요" to NicknameError.TOO_LONG,
                    "꾸기\t왕" to NicknameError.INVALID_CHARACTER,
                )

            cases.forEach { (nickname, error) ->
                viewModel.onNicknameChange(nickname)
                viewModel.onSave()
                advanceUntilIdle()

                assertEquals(error, viewModel.uiState.value.errors.nickname)
            }
            assertTrue(repository.updatedProfiles.isEmpty())
        }

    /** S15P31E101-237 플랜 T10, S15P31E101-334 플랜 T4. 몸무게는 입력 검사와 화면에서 빠지고, 저장하는 시작 체중은 불러온 값 그대로다 */
    @Test
    fun startWeightIsNotCheckedOrChanged() =
        runTest {
            val repository = repository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onHeightChange("170")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(ProfileErrors(), viewModel.uiState.value.errors)
            assertEquals(SERVER_PROFILE.startWeightKg, repository.updatedProfiles.single().startWeightKg)
        }

    @Test
    fun bodyRuleViolationBlocksSave() =
        runTest {
            val repository = repository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onHeightChange("99.9")
            viewModel.onBirthDateChange("20261021")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(
                ProfileErrors(height = MeasureError.OUT_OF_RANGE, birthDate = BirthDateError.FUTURE),
                viewModel.uiState.value.errors,
            )

            viewModel.onBirthDateChange("20121021")
            viewModel.onSave()
            assertEquals(BirthDateError.TOO_YOUNG, viewModel.uiState.value.errors.birthDate)

            viewModel.onBirthDateChange("199802")
            viewModel.onHeightChange("")
            viewModel.onSave()
            assertEquals(BirthDateError.INVALID_FORMAT, viewModel.uiState.value.errors.birthDate)
            assertEquals(MeasureError.REQUIRED, viewModel.uiState.value.errors.height)
            assertTrue(repository.updatedProfiles.isEmpty())
        }

    @Test
    fun editingClearsThatError() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onNicknameChange("a")
            viewModel.onHeightChange("99")
            viewModel.onSave()

            viewModel.onNicknameChange("ab")

            assertNull(viewModel.uiState.value.errors.nickname)
            assertEquals(MeasureError.OUT_OF_RANGE, viewModel.uiState.value.errors.height)
        }

    /** 폰이 먼저 확인하므로 두 규칙이 어긋났을 때만 온다. 폰 확인을 통과한 닉네임의 길이 거절은 12자 초과로 안내한다 */
    @Test
    fun serverRejectionShowsOnField() =
        runTest {
            val cases =
                mapOf(
                    OnboardingRejection.NICKNAME_LENGTH to ProfileErrors(nickname = NicknameError.TOO_LONG),
                    OnboardingRejection.NICKNAME_CHARACTER to ProfileErrors(nickname = NicknameError.INVALID_CHARACTER),
                    OnboardingRejection.HEIGHT_OUT_OF_RANGE to ProfileErrors(height = MeasureError.OUT_OF_RANGE),
                    // 수정 요청에는 몸무게가 없어 오지 않는다. 와도 표시할 입력란이 없다
                    OnboardingRejection.WEIGHT_OUT_OF_RANGE to ProfileErrors(),
                    OnboardingRejection.BIRTH_DATE_IN_FUTURE to ProfileErrors(birthDate = BirthDateError.FUTURE),
                    OnboardingRejection.UNDER_MIN_AGE to ProfileErrors(birthDate = BirthDateError.TOO_YOUNG),
                )
            val repository = repository()
            repository.profileUpdateResults = cases.keys.map(ProfileUpdateResult::Rejected)
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            cases.values.forEach { expected ->
                viewModel.onSave()
                advanceUntilIdle()

                assertEquals(expected, viewModel.uiState.value.errors)
                assertFalse(viewModel.uiState.value.isSaving)
            }
        }

    @Test
    fun saveFailureKeepsInputAndRetries() =
        runTest {
            val repository = repository()
            repository.profileUpdateResults = listOf(ProfileUpdateResult.Failure, ProfileUpdateResult.Updated(SERVER_PROFILE))
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()
            viewModel.onHeightChange("170")

            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(listOf(ProfileEvent.SaveFailed), events)
            assertEquals("170", viewModel.form.height)
            assertFalse(viewModel.uiState.value.isSaving)

            viewModel.onRetrySave()
            advanceUntilIdle()

            assertEquals(2, repository.updatedProfiles.size)
            assertEquals(listOf(ProfileEvent.SaveFailed, ProfileEvent.Saved), events)
        }

    @Test
    fun loginOrOnboardingRequiredLeaves() =
        runTest {
            val loginViewModel = viewModel(repository(ProfileLoadResult.LoginRequired))
            advanceUntilIdle()
            assertEquals(ProfileExit.LOGIN, loginViewModel.uiState.value.exit)

            val repository = repository()
            repository.profileUpdateResults = listOf(ProfileUpdateResult.OnboardingRequired)
            val onboardingViewModel = viewModel(repository)
            advanceUntilIdle()
            onboardingViewModel.onSave()
            advanceUntilIdle()
            assertEquals(ProfileExit.ONBOARDING, onboardingViewModel.uiState.value.exit)

            val onboardingOnLoad = viewModel(repository(ProfileLoadResult.OnboardingRequired))
            advanceUntilIdle()
            assertEquals(ProfileExit.ONBOARDING, onboardingOnLoad.uiState.value.exit)

            val loginOnSave = repository()
            loginOnSave.profileUpdateResults = listOf(ProfileUpdateResult.LoginRequired)
            val loginOnSaveViewModel = viewModel(loginOnSave)
            advanceUntilIdle()
            loginOnSaveViewModel.onSave()
            advanceUntilIdle()
            assertEquals(ProfileExit.LOGIN, loginOnSaveViewModel.uiState.value.exit)
        }

    @Test
    fun savingTwiceSendsOnce() =
        runTest {
            val repository = repository()
            repository.updateGate = CompletableDeferred()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onSave()
            advanceUntilIdle()
            viewModel.onSave()
            viewModel.onNicknameChange("바뀜")
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isSaving)
            assertEquals("지현", viewModel.form.nickname)
            repository.updateGate!!.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repository.updatedProfiles.size)
            assertFalse(viewModel.uiState.value.isSaving)
        }

    /** S15P31E101-334 플랜 T5. 되살린 뒤 저장해도 시작 체중은 처음 불러온 값이다 */
    @Test
    fun restoresEditsWithoutReloading() =
        runTest {
            val repository = repository()
            val savedStateHandle = SavedStateHandle()
            val first = viewModel(repository, savedStateHandle)
            advanceUntilIdle()
            first.onNicknameChange("고치는 중")
            first.onActivityLevelSelect(ActivityLevel.LIGHT)

            val restored = viewModel(repository, savedStateHandle)
            advanceUntilIdle()

            assertEquals(ProfileStatus.READY, restored.uiState.value.status)
            assertEquals("고치는 중", restored.form.nickname)
            assertEquals(ActivityLevel.LIGHT, restored.form.activityLevel)
            assertEquals(1, repository.profileLoads)

            restored.onSave()
            advanceUntilIdle()

            assertEquals(SERVER_PROFILE.startWeightKg, repository.updatedProfiles.single().startWeightKg)
        }

    /** S15P31E101-337 플랜 T4. 불러온 그림을 보인다 */
    @Test
    fun loadShowsServerAvatar() =
        runTest {
            val viewModel = viewModel(repository(ProfileLoadResult.Loaded(SERVER_PROFILE.copy(avatar = ProfileAvatar.SMILE))))
            advanceUntilIdle()

            assertEquals(ProfileAvatar.SMILE, viewModel.uiState.value.avatar)
        }

    /** S15P31E101-701. 고른 그림은 저장을 눌러야 서버에 간다. 프로필을 저장한 뒤 그림을 바꾸고 Saved를 알린다 */
    @Test
    fun savePersistsPickedAvatarAfterProfile() =
        runTest {
            val repository = repository().apply { avatarGate = CompletableDeferred() }
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onAvatarSelect(ProfileAvatar.WINK)
            viewModel.onSave()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isSaving)
            // 저장 중에 다시 골라도 무시한다
            viewModel.onAvatarSelect(ProfileAvatar.CALM)
            repository.avatarGate!!.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repository.updatedProfiles.size)
            assertEquals(listOf(ProfileAvatar.WINK), repository.changedAvatars)
            assertEquals(ProfileAvatar.WINK, viewModel.uiState.value.avatar)
            assertEquals(ProfileAvatar.WINK, viewModel.uiState.value.savedAvatar)
            assertFalse(viewModel.uiState.value.isSaving)
            assertFalse(viewModel.uiState.value.isDirty)
            assertEquals(listOf<ProfileEvent>(ProfileEvent.Saved), events)
        }

    /** S15P31E101-701. 그림을 바꾸지 않았으면 그림 API를 부르지 않는다 */
    @Test
    fun saveWithoutAvatarPickSkipsAvatarCall() =
        runTest {
            val repository = repository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onNicknameChange("새이름")
            viewModel.onSave()
            advanceUntilIdle()

            assertTrue(repository.changedAvatars.isEmpty())
        }

    /** S15P31E101-701. 그림 저장이 실패하면 고른 그림을 두고 저장 실패로 알린다. 다시 시도하면 그림만 다시 보낸다 */
    @Test
    fun avatarSaveFailureKeepsPickAndReportsSaveFailed() =
        runTest {
            val repository = repository().apply { avatarChangeResults = listOf(AvatarChangeResult.Failure, AvatarChangeResult.Failure) }
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onAvatarSelect(ProfileAvatar.WOW)
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(ProfileAvatar.WOW, viewModel.uiState.value.avatar)
            assertEquals(ProfileAvatar.FRONT, viewModel.uiState.value.savedAvatar)
            assertTrue(viewModel.uiState.value.isDirty)
            assertFalse(viewModel.uiState.value.isSaving)
            assertEquals(listOf<ProfileEvent>(ProfileEvent.SaveFailed), events)

            viewModel.onRetrySave()
            advanceUntilIdle()
            assertEquals(listOf(ProfileAvatar.WOW, ProfileAvatar.WOW), repository.changedAvatars)
        }

    /** S15P31E101-701. 그림을 저장하다 토큰이 통하지 않거나 온보딩 전이면 화면을 떠난다 */
    @Test
    fun avatarSaveExits() =
        runTest {
            val login = viewModel(repository().apply { avatarChangeResults = listOf(AvatarChangeResult.LoginRequired) })
            val onboarding = viewModel(repository().apply { avatarChangeResults = listOf(AvatarChangeResult.OnboardingRequired) })
            advanceUntilIdle()

            login.onAvatarSelect(ProfileAvatar.SPARK)
            onboarding.onAvatarSelect(ProfileAvatar.SPARK)
            login.onSave()
            onboarding.onSave()
            advanceUntilIdle()

            assertEquals(ProfileExit.LOGIN, login.uiState.value.exit)
            assertEquals(ProfileExit.ONBOARDING, onboarding.uiState.value.exit)
        }

    /** S15P31E101-701. 프로필 저장이 거절되면 그림 API를 부르지 않고 고른 그림을 둔다 */
    @Test
    fun rejectedProfileSkipsAvatarCall() =
        runTest {
            val repository = repository()
            repository.profileUpdateResults = listOf(ProfileUpdateResult.Failure)
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onAvatarSelect(ProfileAvatar.SPARK)
            viewModel.onSave()
            advanceUntilIdle()

            assertTrue(repository.changedAvatars.isEmpty())
            assertEquals(ProfileAvatar.SPARK, viewModel.uiState.value.avatar)
            assertTrue(viewModel.uiState.value.isDirty)
        }

    /** S15P31E101-337 플랜 T8. 지금 그림을 다시 고르면 저장할 것이 생기지 않는다 */
    @Test
    fun sameAvatarIsIgnored() =
        runTest {
            val repository = repository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onAvatarSelect(ProfileAvatar.FRONT)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isDirty)
            assertTrue(repository.changedAvatars.isEmpty())
        }

    /** S15P31E101-337 플랜 T9. 고른 그림도 되살리고 서버를 다시 부르지 않는다 */
    @Test
    fun restoresChangedAvatar() =
        runTest {
            val repository = repository()
            val savedStateHandle = SavedStateHandle()
            val first = viewModel(repository, savedStateHandle)
            advanceUntilIdle()
            first.onAvatarSelect(ProfileAvatar.WINK)
            advanceUntilIdle()

            val restored = viewModel(repository, savedStateHandle)
            advanceUntilIdle()

            assertEquals(ProfileAvatar.WINK, restored.uiState.value.avatar)
            assertEquals(1, repository.profileLoads)
        }

    private companion object {
        val SERVER_PROFILE =
            MemberProfile(
                nickname = "지현",
                healthGoal = HealthGoal.LOSE,
                gender = Gender.FEMALE,
                birthDate = LocalDate.of(1998, 3, 14),
                heightCm = BigDecimal("163.00"),
                startWeightKg = BigDecimal("61.40"),
                activityLevel = ActivityLevel.MODERATE,
            )
    }
}
