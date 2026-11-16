package com.nyamnyam.feature.member.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.OnboardingResult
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
 * 온보딩 ViewModel. Hilt 없이 생성자로 만들고(ADR-06), 오늘 날짜는 2026-10-19로 고정한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 10, 19)

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        repository: FakeMemberRepository = FakeMemberRepository(),
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) = OnboardingViewModel(repository, savedStateHandle, { today })

    /** [OnboardingViewModel.events]를 테스트가 끝날 때까지 모은다. */
    private fun TestScope.collectEvents(viewModel: OnboardingViewModel): List<OnboardingEvent> {
        val events = mutableListOf<OnboardingEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return events
    }

    /** 1~3단계를 맞는 값으로 채우고 닉네임 단계까지 간다. */
    private fun OnboardingViewModel.fillUntilNickname(height: String = "163") {
        onHealthGoalSelect(HealthGoal.LOSE)
        onNext()
        onGenderSelect(Gender.FEMALE)
        onBirthDateChange("1998.03.14")
        onHeightChange(height)
        onWeightChange("61.4")
        onNext()
        onActivityLevelSelect(ActivityLevel.MODERATE)
        onNext()
    }

    @Test
    fun nextWithoutGoalShowsError() =
        runTest {
            val viewModel = viewModel()

            viewModel.onNext()

            assertEquals(OnboardingStep.GOAL, viewModel.uiState.value.step)
            assertTrue(viewModel.uiState.value.errors.healthGoalMissing)
        }

    @Test
    fun bodyStepMarksOnlyWrongFields() =
        runTest {
            val viewModel = viewModel()
            viewModel.onHealthGoalSelect(HealthGoal.MAINTAIN)
            viewModel.onNext()

            viewModel.onGenderSelect(Gender.MALE)
            viewModel.onBirthDateChange("20270101")
            viewModel.onHeightChange("175")
            viewModel.onNext()

            val state = viewModel.uiState.value
            assertEquals(OnboardingStep.BODY, state.step)
            assertFalse(state.errors.genderMissing)
            assertEquals(BirthDateError.FUTURE, state.errors.birthDate)
            assertNull(state.errors.height)
            assertEquals(MeasureError.REQUIRED, state.errors.weight)
        }

    @Test
    fun nextWithoutActivityLevelShowsError() =
        runTest {
            val viewModel = viewModel()
            viewModel.onHealthGoalSelect(HealthGoal.LOSE)
            viewModel.onNext()
            viewModel.onGenderSelect(Gender.FEMALE)
            viewModel.onBirthDateChange("19980314")
            viewModel.onHeightChange("163")
            viewModel.onWeightChange("61.4")
            viewModel.onNext()

            viewModel.onNext()

            assertEquals(OnboardingStep.ACTIVITY, viewModel.uiState.value.step)
            assertTrue(viewModel.uiState.value.errors.activityLevelMissing)
        }

    @Test
    fun backKeepsInputs() =
        runTest {
            val viewModel = viewModel()
            viewModel.onHealthGoalSelect(HealthGoal.GAIN)
            viewModel.onNext()
            viewModel.onGenderSelect(Gender.FEMALE)
            viewModel.onHeightChange("163")

            viewModel.onBack()
            assertEquals(OnboardingStep.GOAL, viewModel.uiState.value.step)
            viewModel.onNext()

            val state = viewModel.uiState.value
            assertEquals(OnboardingStep.BODY, state.step)
            assertEquals(Gender.FEMALE, state.gender)
            assertEquals("163", state.height)
            assertEquals(HealthGoal.GAIN, state.healthGoal)
        }

    @Test
    fun fillsSuggestedNickname() =
        runTest {
            val suggested = viewModel(FakeMemberRepository(suggestedNickname = "지현"))
            val none = viewModel(FakeMemberRepository(suggestedNickname = null))
            advanceUntilIdle()

            assertEquals("지현", suggested.uiState.value.nickname)
            assertTrue(suggested.uiState.value.hasSuggestedNickname)
            assertEquals("", none.uiState.value.nickname)
            assertFalse(none.uiState.value.hasSuggestedNickname)
        }

    @Test
    fun submitsNormalizedValuesThenShowsMeet() =
        runTest {
            val repository = FakeMemberRepository()
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            viewModel.fillUntilNickname(height = "163.456")
            viewModel.onNicknameChange(" 지현 ")

            viewModel.onNext()
            advanceUntilIdle()

            val profile = repository.submittedProfiles.single()
            assertEquals("지현", profile.nickname)
            // 셋째 자리는 입력에서 버린다(S15P31E101-741)
            assertEquals(BigDecimal("163.45"), profile.heightCm)
            assertEquals(BigDecimal("61.40"), profile.weightKg)
            assertEquals(LocalDate.of(1998, 3, 14), profile.birthDate)
            assertEquals(HealthGoal.LOSE, profile.healthGoal)
            assertEquals(Gender.FEMALE, profile.gender)
            assertEquals(ActivityLevel.MODERATE, profile.activityLevel)
            assertEquals(OnboardingStep.MEET, viewModel.uiState.value.step)
            assertEquals("지현", viewModel.uiState.value.nickname)
            assertTrue(events.isEmpty())
        }

    @Test
    fun meetGoesHome() =
        runTest {
            val viewModel = viewModel()
            val events = collectEvents(viewModel)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")
            viewModel.onNext()
            advanceUntilIdle()

            viewModel.onFinish()
            advanceUntilIdle()
            assertEquals(listOf(OnboardingEvent.Finished), events)

            viewModel.onBack()
            advanceUntilIdle()
            assertEquals(listOf(OnboardingEvent.Finished, OnboardingEvent.Finished), events)
        }

    @Test
    fun alreadyOnboardedGoesHome() =
        runTest {
            val viewModel = viewModel(FakeMemberRepository(onboardingResults = listOf(OnboardingResult.AlreadyOnboarded)))
            val events = collectEvents(viewModel)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(listOf(OnboardingEvent.Finished), events)
            assertEquals(OnboardingStep.NICKNAME, viewModel.uiState.value.step)
            assertNull(viewModel.uiState.value.errors.nickname)
        }

    @Test
    fun failureStaysAndRetrySucceeds() =
        runTest {
            val repository =
                FakeMemberRepository(onboardingResults = listOf(OnboardingResult.Failure, OnboardingResult.Completed("지현")))
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(listOf(OnboardingEvent.SubmitFailed), events)
            assertEquals(OnboardingStep.NICKNAME, viewModel.uiState.value.step)
            assertFalse(viewModel.uiState.value.isSubmitting)

            viewModel.onRetry()
            advanceUntilIdle()

            assertEquals(2, repository.submittedProfiles.size)
            assertEquals(OnboardingStep.MEET, viewModel.uiState.value.step)
        }

    @Test
    fun rejectedNicknameShowsOnNicknameStep() =
        runTest {
            val repository =
                FakeMemberRepository(onboardingResults = listOf(OnboardingResult.Rejected(OnboardingRejection.NICKNAME_CHARACTER)))
            val viewModel = viewModel(repository)
            val events = collectEvents(viewModel)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(OnboardingStep.NICKNAME, viewModel.uiState.value.step)
            assertEquals(NicknameError.INVALID_CHARACTER, viewModel.uiState.value.errors.nickname)
            assertFalse(viewModel.uiState.value.isSubmitting)
            assertTrue(events.isEmpty())
        }

    @Test
    fun rejectedBodyFieldGoesBackToBodyStep() =
        runTest {
            val repository =
                FakeMemberRepository(onboardingResults = listOf(OnboardingResult.Rejected(OnboardingRejection.HEIGHT_OUT_OF_RANGE)))
            val viewModel = viewModel(repository)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(OnboardingStep.BODY, viewModel.uiState.value.step)
            assertEquals(MeasureError.OUT_OF_RANGE, viewModel.uiState.value.errors.height)
            assertEquals("163", viewModel.uiState.value.height)
        }

    @Test
    fun loginRequiredIsHeldAsState() =
        runTest {
            val viewModel = viewModel(FakeMemberRepository(onboardingResults = listOf(OnboardingResult.LoginRequired)))
            val events = collectEvents(viewModel)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.loginRequired)
            assertFalse(viewModel.uiState.value.isSubmitting)
            assertTrue(events.isEmpty())
        }

    @Test
    fun completedShowsServerNickname() =
        runTest {
            val viewModel = viewModel(FakeMemberRepository(onboardingResults = listOf(OnboardingResult.Completed("꾸기 친구"))))
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(OnboardingStep.MEET, viewModel.uiState.value.step)
            assertEquals("꾸기 친구", viewModel.uiState.value.nickname)
        }

    /** S15P31E101-333 플랜 T6. 온보딩을 마치면 마지막 단계에서 하루 목표를 읽는다 */
    @Test
    fun meetLoadsDailyTarget() =
        runTest {
            val repository = FakeMemberRepository(onboardingResults = listOf(OnboardingResult.Completed("지현")))
            val viewModel = viewModel(repository)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(OnboardingStep.MEET, viewModel.uiState.value.step)
            assertEquals(1850, viewModel.uiState.value.dailyTargetKcal)
        }

    /** S15P31E101-333 리뷰 F2. 하루 목표를 읽지 못하면 마지막 단계는 그대로 "계산 중"이다 */
    @Test
    fun meetKeepsCalculatingWhenTargetFails() =
        runTest {
            val repository =
                FakeMemberRepository(
                    onboardingResults = listOf(OnboardingResult.Completed("지현")),
                ).apply { dailyTargetResults = listOf(null) }
            val viewModel = viewModel(repository)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(OnboardingStep.MEET, viewModel.uiState.value.step)
            assertEquals(1, repository.dailyTargetLoads)
            assertNull(viewModel.uiState.value.dailyTargetKcal)
        }

    /** S15P31E101-333 플랜 T7. 프로세스 복원으로 마지막 단계에서 시작해도 하루 목표를 읽는다 */
    @Test
    fun restoredMeetLoadsDailyTarget() =
        runTest {
            val repository = FakeMemberRepository()
            val viewModel = viewModel(repository, SavedStateHandle(mapOf("onboarding.step" to OnboardingStep.MEET.name)))
            advanceUntilIdle()

            assertEquals(1, repository.dailyTargetLoads)
            assertEquals(1850, viewModel.uiState.value.dailyTargetKcal)
        }

    @Test
    fun doesNotSubmitTwiceWhileSubmitting() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMemberRepository(gate = gate)
            val viewModel = viewModel(repository)
            viewModel.fillUntilNickname()
            viewModel.onNicknameChange("지현")

            viewModel.onNext()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isSubmitting)
            viewModel.onNext()
            advanceUntilIdle()

            assertEquals(1, repository.submittedProfiles.size)
            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isSubmitting)
        }

    @Test
    fun restoresStepAndInputsFromSavedState() =
        runTest {
            val savedStateHandle = SavedStateHandle()
            val first = viewModel(savedStateHandle = savedStateHandle)
            first.fillUntilNickname()
            first.onBack()

            val restored = viewModel(FakeMemberRepository(suggestedNickname = "다른이름"), savedStateHandle)
            advanceUntilIdle()

            val state = restored.uiState.value
            assertEquals(OnboardingStep.ACTIVITY, state.step)
            assertEquals(HealthGoal.LOSE, state.healthGoal)
            assertEquals(Gender.FEMALE, state.gender)
            assertEquals("19980314", state.birthDate)
            assertEquals("163", state.height)
            assertEquals("61.4", state.weight)
            assertEquals(ActivityLevel.MODERATE, state.activityLevel)
            // 복원된 화면에는 기본 닉네임을 다시 채우지 않는다
            assertEquals("", state.nickname)
        }

    @Test
    fun firstStepDoesNotHandleBack() =
        runTest {
            val viewModel = viewModel()
            assertFalse(viewModel.uiState.value.handlesBack)

            viewModel.onHealthGoalSelect(HealthGoal.LOSE)
            viewModel.onNext()

            assertTrue(viewModel.uiState.value.handlesBack)
        }
}
