package com.nyamnyam.feature.workout.ui.airecommend

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.AiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.model.AiRecommendation
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.RecommendedRoutine
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SlotChoice
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.ui.routinerecommend.RecommendNotice
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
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

/** 플랜 S15P31E101-575의 T10 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiRoutineResultViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository =
        FakeAiRoutineRecommendationRepository(
            recommendation =
                AiRecommendation(
                    id = 7,
                    needsMedicalNotice = true,
                    comment = "무릎 부담을 줄였어요.",
                    remainingCount = 3,
                    routines =
                        listOf(
                            RecommendedRoutine(
                                "AI_1",
                                "가벼운 상체",
                                2,
                                listOf(
                                    RecommendedExercise(1, 42, "바벨 벤치프레스", BodyPart.CHEST),
                                    RecommendedExercise(2, 9001, "러닝머신", BodyPart.CARDIO),
                                ),
                            ),
                            RecommendedRoutine("AI_2", "등과 코어", 1, listOf(RecommendedExercise(1, 50, "랫풀다운", BodyPart.BACK))),
                        ),
                ),
        )
    private val catalog =
        FakeExerciseCatalogRepository(
            exercises = listOf(exercise(43, "덤벨 벤치프레스", BodyPart.CHEST), exercise(9001, "러닝머신", BodyPart.CARDIO)),
        )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /**
     * T10. 루틴 2개 중 1개 고름, 1자리 바꿈 → 고른 키와 자리·운동 ID.
     * 처음에는 아무것도 고르지 않았고, 가져오면 저장 뒤 화면 없이 결과와 가져온 수를 넘긴다
     */
    @Test
    fun `저장`() =
        runTest {
            val vm = loaded()
            assertEquals(0, vm.uiState.value.selectedCount)
            assertFalse(vm.uiState.value.canSave)
            vm.onToggleRoutine(0)
            vm.onSwapExercise(0, 0)
            vm.onSwapRequestConsumed()
            vm.onExerciseSelected(43)
            advanceUntilIdle()
            vm.onSave()
            advanceUntilIdle()

            assertEquals(
                listOf(7L to listOf(RecommendedRoutineChoice("AI_1", listOf(SlotChoice(1, 43), SlotChoice(2, 9001))))),
                repository.saves,
            )
            assertEquals(RoutineRecommendResult.SAVED, vm.uiState.value.result)
            assertEquals(1, vm.uiState.value.savedCount)
            vm.onResultConsumed()
            assertNull(vm.uiState.value.result)
            assertEquals(0, vm.uiState.value.savedCount)
        }

    /** 저장했지만 사본을 새로 받지 못했으면 UNKNOWN으로 넘겨 내 루틴이 서버 목록을 받게 하고, 가져온 수는 그대로 넘긴다 */
    @Test
    fun `사본을_못_받으면_UNKNOWN과_가져온_수`() =
        runTest {
            val notRefreshed =
                object : AiRoutineRecommendationRepository by repository {
                    override suspend fun saveRoutines(
                        id: Long,
                        choices: List<RecommendedRoutineChoice>,
                    ): Boolean {
                        repository.saveRoutines(id, choices)
                        return false
                    }
                }
            val vm =
                AiRoutineResultViewModel(
                    SavedStateHandle(mapOf(AiRoutineResultNavigation.ARG_RECOMMENDATION_ID to 7L)),
                    notRefreshed,
                    FakeRoutineRepository(),
                    catalog,
                )
            advanceUntilIdle()
            vm.onToggleRoutine(0)
            vm.onToggleRoutine(1)
            vm.onSave()
            advanceUntilIdle()

            assertEquals(RoutineRecommendResult.UNKNOWN, vm.uiState.value.result)
            assertEquals(2, vm.uiState.value.savedCount)
        }

    @Test
    fun `저장됐는지_모르면_내_루틴_보기를_둔다`() =
        runTest {
            repository.saveError = ApiException(status = null, code = ApiException.NETWORK)
            val vm = loaded()
            vm.onToggleRoutine(0)
            vm.onSave()
            advanceUntilIdle()

            assertEquals(RecommendNotice.SAVE_UNKNOWN, vm.uiState.value.notice)
            assertEquals(false, vm.onBack())
            assertEquals(RoutineRecommendResult.UNKNOWN, vm.uiState.value.result)
            assertEquals(0, vm.uiState.value.savedCount)
            assertNull(vm.uiState.value.leaveConfirm)
        }

    /** 플랜 S15P31E101-733 T1. 결과가 보이면 첫 뒤로는 나가지 않고 나가기 확인 창을 연다 */
    @Test
    fun `결과가_보이면_뒤로는_나가기_확인을_연다`() =
        runTest {
            val vm = loaded()

            assertFalse(vm.onBack())
            assertEquals(AiResultLeave.BACK, vm.uiState.value.leaveConfirm)
        }

    /** T2. 확인 창에서 "나가기"를 누르면 창을 닫고 설문으로 돌아간다 */
    @Test
    fun `나가기_확인에서_나가기를_누르면_나간다`() =
        runTest {
            val vm = loaded()
            vm.onBack()

            assertTrue(vm.onLeaveConfirmed())
            assertNull(vm.uiState.value.leaveConfirm)
        }

    /** T3. "계속 보기"를 누르면 창만 닫고 고르던 결과는 그대로 둔다 */
    @Test
    fun `나가기_확인에서_계속_보기를_누르면_머문다`() =
        runTest {
            val vm = loaded()
            vm.onToggleRoutine(0)
            vm.onBack()

            vm.onLeaveDismissed()

            assertNull(vm.uiState.value.leaveConfirm)
            assertEquals(2, vm.uiState.value.routines.size)
            assertEquals(1, vm.uiState.value.selectedCount)
            assertNull(vm.uiState.value.result)
            // 창을 닫은 뒤 다시 뒤로를 누르면 창이 다시 열린다
            assertFalse(vm.onBack())
            assertEquals(AiResultLeave.BACK, vm.uiState.value.leaveConfirm)
        }

    /** T4. "다시 받기"는 설문 고치기 확인 창을 열고, 확인하면 설문으로 돌아간다 */
    @Test
    fun `다시_받기는_설문_고치기_확인을_연다`() =
        runTest {
            val vm = loaded()

            assertFalse(vm.onRetakeSurvey())
            assertEquals(AiResultLeave.RETAKE, vm.uiState.value.leaveConfirm)
            assertTrue(vm.onLeaveConfirmed())
            assertNull(vm.uiState.value.leaveConfirm)
        }

    /** T5. 확인 창이 열린 채 뒤로를 누르면 창만 닫고 나가지 않는다 */
    @Test
    fun `확인_창이_열려_있으면_뒤로는_창만_닫는다`() =
        runTest {
            val vm = loaded()
            vm.onRetakeSurvey()

            assertFalse(vm.onBack())
            assertNull(vm.uiState.value.leaveConfirm)
            // 창이 닫힌 뒤의 확인은 나가지 않는다
            assertFalse(vm.onLeaveConfirmed())
        }

    /** T6. 불러오는 중이거나 불러오지 못했으면 잃을 결과가 없으므로 바로 나간다 */
    @Test
    fun `불러오는_중이거나_실패하면_바로_나간다`() =
        runTest {
            val loading =
                AiRoutineResultViewModel(
                    SavedStateHandle(mapOf(AiRoutineResultNavigation.ARG_RECOMMENDATION_ID to 7L)),
                    repository,
                    FakeRoutineRepository(),
                    catalog,
                )
            assertTrue(loading.uiState.value.isLoading)
            assertTrue(loading.onBack())
            assertTrue(loading.onRetakeSurvey())
            assertNull(loading.uiState.value.leaveConfirm)

            repository.recommendation = null
            val failed = loaded()
            assertTrue(failed.uiState.value.loadFailed)
            assertTrue(failed.onBack())
            assertTrue(failed.onRetakeSurvey())
            assertNull(failed.uiState.value.leaveConfirm)
        }

    /** T7. 저장 실패 화면의 뒤로는 기존대로 고르던 루틴으로 돌아가고 확인 창을 열지 않는다 */
    @Test
    fun `저장_실패_화면에서_뒤로는_고르던_루틴으로_돌아간다`() =
        runTest {
            repository.saveError = ApiException(status = 500, code = "INTERNAL_ERROR")
            val vm = loaded()
            vm.onToggleRoutine(0)
            vm.onSave()
            advanceUntilIdle()
            assertEquals(RecommendNotice.SAVE_FAILED, vm.uiState.value.notice)

            assertFalse(vm.onBack())
            assertNull(vm.uiState.value.notice)
            assertNull(vm.uiState.value.leaveConfirm)
        }

    /** 저장 중에는 기존대로 나가지 않고 확인 창도 열지 않는다 */
    @Test
    fun `저장_중에는_나가지_않고_확인_창도_열지_않는다`() =
        runTest {
            val vm = loaded()
            vm.onToggleRoutine(0)
            vm.onSave()
            assertTrue(vm.uiState.value.isSaving)

            assertFalse(vm.onBack())
            assertFalse(vm.onRetakeSurvey())
            assertNull(vm.uiState.value.leaveConfirm)
            advanceUntilIdle()
        }

    private fun TestScope.loaded() =
        AiRoutineResultViewModel(
            SavedStateHandle(mapOf(AiRoutineResultNavigation.ARG_RECOMMENDATION_ID to 7L)),
            repository,
            FakeRoutineRepository(),
            catalog,
        ).also { advanceUntilIdle() }

    private fun exercise(
        id: Long,
        name: String,
        bodyPart: BodyPart,
    ) = Exercise(
        id = id,
        nameKo = name,
        nameEn = name,
        bodyPart = bodyPart,
        equipment = Equipment.MACHINE,
        recordType = if (bodyPart == BodyPart.CARDIO) RecordType.DURATION else RecordType.WEIGHT_REPS,
        weightType = if (bodyPart == BodyPart.CARDIO) WeightType.NONE else WeightType.EXTERNAL,
    )
}
