package com.nyamnyam.feature.member.ui.profile

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.OnboardingRejection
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
                    height = "163",
                    weight = "61.4",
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
            val saved = SERVER_PROFILE.copy(nickname = "꾸기 왕", heightCm = BigDecimal("175.56"), weightKg = BigDecimal("68.00"))
            repository.profileUpdateResults = listOf(ProfileUpdateResult.Updated(saved))
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onNicknameChange("  꾸기   왕 ")
            viewModel.onHealthGoalSelect(HealthGoal.GAIN)
            viewModel.onGenderSelect(Gender.MALE)
            viewModel.onBirthDateChange("1990.01.02")
            viewModel.onHeightChange("175.555")
            viewModel.onWeightChange("68")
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
                        heightCm = BigDecimal("175.56"),
                        weightKg = BigDecimal("68.00"),
                        activityLevel = ActivityLevel.VERY_ACTIVE,
                    ),
                ),
                repository.updatedProfiles,
            )
            assertFalse(viewModel.uiState.value.isSaving)
            assertEquals("꾸기 왕", viewModel.form.nickname)
            assertEquals("175.56", viewModel.form.height)
            assertEquals("68", viewModel.form.weight)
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

    @Test
    fun bodyRuleViolationBlocksSave() =
        runTest {
            val repository = repository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.onHeightChange("99.9")
            viewModel.onWeightChange("300.01")
            viewModel.onBirthDateChange("20261021")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(
                ProfileErrors(height = MeasureError.OUT_OF_RANGE, weight = MeasureError.OUT_OF_RANGE, birthDate = BirthDateError.FUTURE),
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
                    OnboardingRejection.WEIGHT_OUT_OF_RANGE to ProfileErrors(weight = MeasureError.OUT_OF_RANGE),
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
            viewModel.onWeightChange("60")

            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(listOf(ProfileEvent.SaveFailed), events)
            assertEquals("60", viewModel.form.weight)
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
        }

    private companion object {
        val SERVER_PROFILE =
            MemberProfile(
                nickname = "지현",
                healthGoal = HealthGoal.LOSE,
                gender = Gender.FEMALE,
                birthDate = LocalDate.of(1998, 3, 14),
                heightCm = BigDecimal("163.00"),
                weightKg = BigDecimal("61.40"),
                activityLevel = ActivityLevel.MODERATE,
            )
    }
}
