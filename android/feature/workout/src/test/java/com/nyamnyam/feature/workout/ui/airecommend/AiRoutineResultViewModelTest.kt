package com.nyamnyam.feature.workout.ui.airecommend

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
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

    /** T10. 루틴 2개 중 1개 고름, 1자리 바꿈 → 고른 키와 자리·운동 ID */
    @Test
    fun `저장`() =
        runTest {
            val vm = loaded()
            vm.onToggleRoutine(1)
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
        }

    @Test
    fun `저장됐는지_모르면_내_루틴_보기를_둔다`() =
        runTest {
            repository.saveError = ApiException(status = null, code = ApiException.NETWORK)
            val vm = loaded()
            vm.onSave()
            advanceUntilIdle()

            assertEquals(RecommendNotice.SAVE_UNKNOWN, vm.uiState.value.notice)
            assertEquals(false, vm.onBack())
            assertEquals(RoutineRecommendResult.UNKNOWN, vm.uiState.value.result)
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
