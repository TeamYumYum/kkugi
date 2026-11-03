package com.nyamnyam.feature.member.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.OnboardingResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GOnboardingViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createModel(
        repository: FakeMemberRepository = FakeMemberRepository(),
        saved: SavedStateHandle = SavedStateHandle(),
    ) = OnboardingViewModel(repository, saved) { LocalDate.of(2026, 11, 2) }.also { it.onGEntered() }

    private fun OnboardingViewModel.untilBody() {
        onNicknameChange("튼튼이")
        onGNext()
        assertEquals(OnboardingStep.GOAL, uiState.value.step)
        onHealthGoalSelect(HealthGoal.MAINTAIN)
        onGNext()
        assertEquals(OnboardingStep.BODY, uiState.value.step)
    }

    private fun OnboardingViewModel.fillBody() {
        onGenderSelect(Gender.FEMALE)
        onBirthDateChange("19980314")
        onHeightChange("163")
        onWeightChange("61.4")
        onActivityLevelSelect(ActivityLevel.MODERATE)
    }

    @Test
    fun nicknameGoalBodySubmitOnce() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMemberRepository(gate = gate)
            val model = createModel(repository)
            assertEquals(OnboardingStep.NICKNAME, model.uiState.value.step)
            model.onGNext()
            assertEquals(OnboardingStep.NICKNAME, model.uiState.value.step)
            model.untilBody()
            assertTrue(repository.submittedProfiles.isEmpty())
            model.fillBody()
            model.onGNext()
            model.onGNext()
            advanceUntilIdle()
            assertEquals(1, repository.submittedProfiles.size)
            assertTrue(model.uiState.value.isSubmitting)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(OnboardingStep.MEET, model.uiState.value.step)
            model.onGNext()
            advanceUntilIdle()
            assertEquals(1, repository.submittedProfiles.size)
            assertEquals("튼튼이", repository.submittedProfiles.single().nickname)
        }

    @Test
    fun invalidBodyAndActivityStayOnBody() =
        runTest {
            val repository = FakeMemberRepository()
            val model = createModel(repository)
            model.untilBody()
            model.onGenderSelect(Gender.MALE)
            model.onBirthDateChange("20990101")
            model.onHeightChange("172")
            model.onWeightChange("72.4")
            model.onGNext()
            assertEquals(OnboardingStep.BODY, model.uiState.value.step)
            assertEquals(BirthDateError.FUTURE, model.uiState.value.errors.birthDate)
            assertTrue(model.uiState.value.errors.activityLevelMissing)
            assertTrue(repository.submittedProfiles.isEmpty())
            model.onBirthDateChange("19980314")
            model.onActivityLevelSelect(ActivityLevel.LIGHT)
            model.onGNext()
            advanceUntilIdle()
            assertEquals(1, repository.submittedProfiles.size)
        }

    @Test
    fun backAndRestoreKeepInputs() =
        runTest {
            val saved = SavedStateHandle()
            val model = createModel(saved = saved)
            model.untilBody()
            model.fillBody()
            model.onGBack()
            assertEquals(OnboardingStep.GOAL, model.uiState.value.step)
            val restored = createModel(saved = saved)
            assertEquals(OnboardingStep.GOAL, restored.uiState.value.step)
            assertEquals("19980314", restored.uiState.value.birthDate)
            restored.onGBack()
            assertEquals(OnboardingStep.NICKNAME, restored.uiState.value.step)
            assertEquals("튼튼이", restored.uiState.value.nickname)
        }

    @Test
    fun failureRetriesBodyWithoutResubmittingEarlierSteps() =
        runTest {
            val repository = FakeMemberRepository(onboardingResults = listOf(OnboardingResult.Failure, OnboardingResult.Completed("튼튼이")))
            val model = createModel(repository)
            model.untilBody()
            model.fillBody()
            model.onGNext()
            advanceUntilIdle()
            assertEquals(OnboardingStep.BODY, model.uiState.value.step)
            assertFalse(model.uiState.value.isSubmitting)
            model.onGRetry()
            advanceUntilIdle()
            assertEquals(OnboardingStep.MEET, model.uiState.value.step)
            assertEquals(2, repository.submittedProfiles.size)
        }

    @Test
    fun serverNicknameRejectionRemainsEditable() =
        runTest {
            val repository =
                FakeMemberRepository(onboardingResults = listOf(OnboardingResult.Rejected(OnboardingRejection.NICKNAME_CHARACTER)))
            val model = createModel(repository)
            model.untilBody()
            model.fillBody()
            model.onGNext()
            advanceUntilIdle()
            assertEquals(OnboardingStep.BODY, model.uiState.value.step)
            assertEquals(com.nyamnyam.feature.member.data.model.NicknameError.INVALID_CHARACTER, model.uiState.value.errors.nickname)
            model.onNicknameChange("새이름")
            assertEquals(null, model.uiState.value.errors.nickname)
        }
}
