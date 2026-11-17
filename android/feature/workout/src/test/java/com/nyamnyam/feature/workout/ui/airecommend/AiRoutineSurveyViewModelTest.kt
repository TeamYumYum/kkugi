package com.nyamnyam.feature.workout.ui.airecommend

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.AiRecommendOutcome
import com.nyamnyam.feature.workout.data.model.AiStyle
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.SessionLength
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
import java.time.LocalDate
import java.time.OffsetDateTime

/** 플랜 S15P31E101-575의 T5-T9. Repository는 대역이다 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiRoutineSurveyViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeAiRoutineRecommendationRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** T5 */
    @Test
    fun `처음_값`() =
        runTest {
            val input = viewModel().uiState.value.input

            assertEquals(3, input.timesPerWeek)
            assertEquals(AiGoal.WEIGHT_LOSS, input.goal)
            assertEquals(AiStyle.ANY, input.style)
            assertEquals(SessionLength.FROM_45_TO_60, input.sessionLength)
            assertNull("경력은 처음 값이 없다", input.experience)
        }

    /** 시안 W48a-1. 주 횟수와 목표가 가져온 값과 같을 때만 "가져왔어요"를 적는다 */
    @Test
    fun `가져온_값과_같은지`() =
        runTest {
            val vm = viewModel()
            assertEquals(3, vm.uiState.value.weeklyTimes)
            assertEquals(AiGoal.WEIGHT_LOSS, vm.uiState.value.profileGoal)

            vm.onTimesSelected(4)
            vm.onGoalSelected(AiGoal.STRENGTH)
            assertEquals(3, vm.uiState.value.weeklyTimes)
            assertEquals(4, vm.uiState.value.input.timesPerWeek)
            assertEquals(AiGoal.WEIGHT_LOSS, vm.uiState.value.profileGoal)
        }

    /** 시안 W48a-2. "없음"은 고른 곳과 직접 입력을 모두 푼다 */
    @Test
    fun `불편한_곳_없음`() =
        runTest {
            val vm = viewModel()
            vm.onDiscomfortToggled(DiscomfortArea.KNEE)
            vm.onDiscomfortToggled(DiscomfortArea.CUSTOM)
            vm.onDiscomfortNoteChanged("골반")

            vm.onDiscomfortCleared()

            assertTrue(
                vm.uiState.value.input.discomfort
                    .isEmpty(),
            )
            assertEquals("", vm.uiState.value.input.discomfortNote)
        }

    /** 시안 W51. 실패 화면에서 뒤로 가면 입력을 그대로 둔 설문으로 돌아간다 */
    @Test
    fun `실패_화면에서_설문으로`() =
        runTest {
            repository.outcome = AiRecommendOutcome.Failed(notCounted = true)
            val vm = submitted()
            assertEquals(SurveyPhase.FAILED, vm.uiState.value.phase)

            vm.onFailureDismissed()

            assertEquals(SurveyPhase.EDITING, vm.uiState.value.phase)
            assertEquals(Experience.NONE, vm.uiState.value.input.experience)
            assertTrue(vm.uiState.value.canSubmit)
        }

    /** T6 */
    @Test
    fun `겹치는_부위는_고를_수_없다`() =
        runTest {
            val vm = viewModel()
            vm.onPartToggled(PartGroup.EXCLUDED, BodyPart.LOWER_BODY)
            vm.onPartToggled(PartGroup.FOCUS, BodyPart.LOWER_BODY)

            val input = vm.uiState.value.input
            assertEquals(setOf(BodyPart.LOWER_BODY), input.focus)
            assertTrue("이미 고른 제외 하체는 풀린다", input.excluded.isEmpty())
            assertFalse(input.isPartEnabled(PartGroup.EXCLUDED, BodyPart.LOWER_BODY))
            assertTrue(input.isPartEnabled(PartGroup.EXCLUDED, BodyPart.CHEST))
        }

    /** T7. 서버와 같은 공백 판정이다. NBSP(U+00A0), U+3000, U+0085만 넣어도 비었다고 본다(리뷰 F3) */
    @Test
    fun `직접_입력이_비면_제출_불가`() =
        runTest {
            val vm = viewModel()
            vm.onExperienceSelected(Experience.NONE)
            assertTrue(vm.uiState.value.canSubmit)

            vm.onGoalSelected(AiGoal.CUSTOM)
            for (blank in listOf(" \t", "\u00A0", "\u00A0\u00A0", "\u0085", "\u3000 ")) {
                vm.onGoalNoteChanged(blank)
                assertFalse("목표 메모 ${blank.map { it.code }}", vm.uiState.value.canSubmit)
            }

            vm.onGoalNoteChanged("허리 펴기")
            vm.onDiscomfortToggled(DiscomfortArea.CUSTOM)
            for (blank in listOf("\u00A0", "\u0085")) {
                vm.onDiscomfortNoteChanged(blank)
                assertFalse("불편한 곳 메모 ${blank.map { it.code }}", vm.uiState.value.canSubmit)
            }

            vm.onDiscomfortNoteChanged("엉덩이")
            assertTrue(vm.uiState.value.canSubmit)
            vm.onSubmit()
            advanceUntilIdle()
            assertEquals(1, repository.surveys.size)
        }

    /** 리뷰 F5. 모든 부위를 빼면 서버가 거절하므로 화면에서 막는다 */
    @Test
    fun `모든_부위를_빼면_제출_불가`() =
        runTest {
            val vm = viewModel()
            vm.onExperienceSelected(Experience.NONE)
            BodyPart.entries.forEach { vm.onPartToggled(PartGroup.EXCLUDED, it) }

            assertTrue(vm.uiState.value.input.excludesEverything)
            assertFalse(vm.uiState.value.canSubmit)
        }

    /** T8 */
    @Test
    fun `입력이_SavedStateHandle에_남는다`() =
        runTest {
            val handle = handle()
            val vm = AiRoutineSurveyViewModel(handle, repository)
            vm.onTimesSelected(5)
            vm.onStyleSelected(AiStyle.SPLIT)
            vm.onGoalSelected(AiGoal.CUSTOM)
            vm.onGoalNoteChanged("허리 펴기")
            vm.onUpperBodyToggled(PartGroup.FOCUS)
            vm.onPartToggled(PartGroup.EXCLUDED, BodyPart.CARDIO)
            vm.onDiscomfortToggled(DiscomfortArea.KNEE)
            vm.onSessionLengthSelected(SessionLength.OVER_60)
            vm.onExperienceSelected(Experience.OVER_2_YEARS)
            vm.onFreeTextChanged("무릎 수술 6개월")

            val restored = AiRoutineSurveyViewModel(handle, repository)

            assertEquals(vm.uiState.value.input, restored.uiState.value.input)
            assertEquals(UPPER_BODY, restored.uiState.value.input.focus)
        }

    /** 플랜 S15P31E101-735 T1. 설문을 나갔다 다시 열면(새 SavedStateHandle) Repository 초안으로 시작한다 */
    @Test
    fun `다시_열면_초안이_남는다`() =
        runTest {
            val vm = viewModel()
            vm.onExperienceSelected(Experience.UNDER_6_MONTHS)
            vm.onSessionLengthSelected(SessionLength.FROM_30_TO_45)
            vm.onGoalSelected(AiGoal.CUSTOM)
            vm.onGoalNoteChanged("마라톤 10km")

            val reopened = viewModel().uiState.value.input

            assertEquals(Experience.UNDER_6_MONTHS, reopened.experience)
            assertEquals(SessionLength.FROM_30_TO_45, reopened.sessionLength)
            assertEquals(AiGoal.CUSTOM, reopened.goal)
            assertEquals("마라톤 10km", reopened.goalNote)
            assertEquals(vm.uiState.value.input, reopened)
        }

    /** 플랜 S15P31E101-735 T2. 추천을 받은 뒤에도 초안을 지우지 않는다 */
    @Test
    fun `추천을_받아도_초안이_남는다`() =
        runTest {
            repository.outcome = AiRecommendOutcome.Success(7, 3)
            val vm = viewModel()
            vm.onExperienceSelected(Experience.OVER_2_YEARS)
            vm.onFreeTextChanged("아침 운동")
            vm.onSubmit(5)
            vm.onSubmit(7)
            advanceUntilIdle()
            assertEquals(5, repository.surveys.single().timesPerWeek)
            assertEquals(7L, vm.uiState.value.openRecommendationId)

            val reopened = viewModel().uiState.value.input

            assertEquals(Experience.OVER_2_YEARS, reopened.experience)
            assertEquals("아침 운동", reopened.freeText)
            assertEquals(5, reopened.timesPerWeek)
        }

    /** 플랜 S15P31E101-735 T3. 초안이 없으면 지금처럼 주간 목표·건강 목표로 시작한다 */
    @Test
    fun `초안이_없으면_가져온_값으로_시작한다`() =
        runTest {
            val input =
                AiRoutineSurveyViewModel(
                    SavedStateHandle(
                        mapOf(
                            AiRoutineSurveyNavigation.ARG_TIMES_PER_WEEK to 5,
                            AiRoutineSurveyNavigation.ARG_HEALTH_GOAL to HealthGoal.GAIN.name,
                        ),
                    ),
                    repository,
                ).uiState.value.input

            assertNull(repository.surveyDraft?.experience)
            assertEquals(5, input.timesPerWeek)
            assertEquals(AiGoal.STRENGTH, input.goal)
            assertNull(input.experience)
        }

    /** 플랜 S15P31E101-735 T4. 회전·프로세스 복원 값이 있으면 초안보다 먼저 쓴다 */
    @Test
    fun `저장된_상태가_초안보다_먼저다`() =
        runTest {
            val handle = handle()
            AiRoutineSurveyViewModel(handle, repository).onExperienceSelected(Experience.NONE)
            viewModel().onExperienceSelected(Experience.OVER_2_YEARS)

            val restored = AiRoutineSurveyViewModel(handle, repository).uiState.value.input

            assertEquals(Experience.NONE, restored.experience)
        }

    /** T9. 보내기 직전에 읽은 이번 주 추천 ID를 함께 넘긴다 */
    @Test
    fun `제출_결과별_상태`() =
        runTest {
            repository.outcome = AiRecommendOutcome.Success(7, 3)
            val success = submitted()
            assertEquals(7L, success.uiState.value.openRecommendationId)
            assertEquals(SurveyPhase.EDITING, success.uiState.value.phase)
            assertEquals(listOf(setOf(3L)), repository.sentKnownIds)
            assertNull("성공하면 응답 대기 표시를 지운다", repository.pendingKnownIds)

            repository.outcome = AiRecommendOutcome.LimitExceeded(OffsetDateTime.parse("2026-11-16T00:00:00+09:00"))
            val limited = submitted().uiState.value
            assertTrue(limited.limitReached)
            assertEquals(LocalDate.of(2026, 11, 16), limited.resetsOn)
            assertFalse(limited.canSubmit)

            repository.outcome = AiRecommendOutcome.Failed(notCounted = true)
            val failed = submitted().uiState.value
            assertEquals(SurveyPhase.FAILED, failed.phase)
            assertEquals(SurveyFailure.NOT_COUNTED, failed.failure)
            assertNull(repository.pendingKnownIds)

            repository.outcome = AiRecommendOutcome.Invalid
            val invalid = submitted().uiState.value
            assertEquals(SurveyPhase.EDITING, invalid.phase)
            assertTrue("다시 시도 대신 설문을 고치게 한다", invalid.invalid)

            repository.outcome = AiRecommendOutcome.Failed(notCounted = false)
            assertEquals(SurveyFailure.UNCONFIRMED, submitted().uiState.value.failure)
            assertEquals("서버가 아직 만들 수 있어 표시를 남긴다", setOf(3L), repository.pendingKnownIds)
        }

    /** 리뷰 F1. 409는 일반 실패와 다른 안내다. 다시 확인하면 먼저 찾고, 없을 때만 새로 보낸다 */
    @Test
    fun `이미_만드는_중이면_따로_안내한다`() =
        runTest {
            repository.outcome = AiRecommendOutcome.InProgress
            val vm = submitted()
            assertEquals(SurveyPhase.FAILED, vm.uiState.value.phase)
            assertEquals(SurveyFailure.IN_PROGRESS, vm.uiState.value.failure)

            vm.onRetry()
            advanceUntilIdle()
            assertEquals(listOf(setOf(3L)), repository.findCalls)
            assertEquals("새 추천이 없으니 그때 보낸다", 2, repository.surveys.size)
        }

    /** 리뷰 F1. 다시 시도는 새로 보내기 전에 응답을 잃은 추천을 찾아 연다 */
    @Test
    fun `다시_시도는_새로_보내지_않고_만든_추천을_찾는다`() =
        runTest {
            repository.outcome = AiRecommendOutcome.Failed(notCounted = false)
            val vm = submitted()
            assertEquals(SurveyFailure.UNCONFIRMED, vm.uiState.value.failure)

            repository.newRecommendation = AiRecommendOutcome.Success(9, 2)
            vm.onRetry()
            advanceUntilIdle()

            assertEquals(9L, vm.uiState.value.openRecommendationId)
            assertEquals(1, repository.surveys.size)
            assertNull(repository.pendingKnownIds)
        }

    /** 리뷰 F1. 만드는 중에 나갔다가(Repository 표시) 또는 프로세스가 끝났다가(SavedStateHandle) 다시 들어오면 결과를 연다 */
    @Test
    fun `다시_들어오면_만든_추천을_연다`() =
        runTest {
            repository.pendingKnownIds = setOf(3L)
            repository.newRecommendation = AiRecommendOutcome.Success(9, 2)
            val reentered = viewModel()
            assertEquals(9L, reentered.uiState.value.openRecommendationId)
            assertTrue("POST를 보내지 않는다", repository.surveys.isEmpty())

            repository.newRecommendation = null
            repository.outcome = AiRecommendOutcome.Failed(notCounted = false)
            val handle = handle()
            AiRoutineSurveyViewModel(handle, repository).apply {
                onExperienceSelected(Experience.NONE)
                onSubmit()
            }
            advanceUntilIdle()
            repository.pendingKnownIds = null // 프로세스 종료로 메모리 표시가 사라졌다
            repository.newRecommendation = AiRecommendOutcome.Success(10, 1)

            val restored = AiRoutineSurveyViewModel(handle, repository)
            advanceUntilIdle()
            assertEquals(10L, restored.uiState.value.openRecommendationId)
            assertEquals(1, repository.surveys.size)
        }

    @Test
    fun `남은_횟수가_없으면_처음부터_막는다`() =
        runTest {
            repository.usage = repository.usage!!.copy(remainingCount = 0)
            val state = viewModel().uiState.value
            assertTrue(state.limitReached)
            assertFalse(state.canSubmit)
        }

    private fun TestScope.viewModel() = AiRoutineSurveyViewModel(handle(), repository).also { advanceUntilIdle() }

    private fun TestScope.submitted() =
        viewModel().apply {
            onExperienceSelected(Experience.NONE)
            onSubmit()
            advanceUntilIdle()
        }

    private fun handle() =
        SavedStateHandle(
            mapOf(
                AiRoutineSurveyNavigation.ARG_TIMES_PER_WEEK to 3,
                AiRoutineSurveyNavigation.ARG_HEALTH_GOAL to HealthGoal.LOSE.name,
            ),
        )
}
