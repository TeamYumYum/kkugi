package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.RecommendedRoutine
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineRecommendation
import com.nyamnyam.feature.workout.data.model.SlotChoice
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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

/** 플랜 S15P31E101-490의 T1-T12. 저장소와 카탈로그는 대역이다 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoutineRecommendViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val routines = FakeRoutineRepository()
    private val catalog =
        FakeExerciseCatalogRepository(
            exercises =
                listOf(
                    exercise(122, "바벨 스쿼트", BodyPart.LOWER_BODY),
                    exercise(127, "레그 프레스", BodyPart.LOWER_BODY),
                    exercise(42, "바벨 벤치프레스", BodyPart.CHEST),
                    exercise(9001, "러닝머신", BodyPart.CARDIO),
                    exercise(9002, "실내 자전거", BodyPart.CARDIO),
                ),
        )

    private val ai = FakeAiRoutineRecommendationRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    /** S15P31E101-575 T11. 남음 4 / 0 / 조회 실패 → 버튼 활성 / 비활성과 날짜 / 다시 시도. 실패해도 규칙 추천은 그대로다 */
    @Test
    fun `AI_카드_상태`() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            assertEquals(AiCardState.Loading, vm.uiState.value.aiCard)

            vm.loadAiUsage()
            advanceUntilIdle()
            assertEquals(AiCardState.Available(4), vm.uiState.value.aiCard)

            ai.usage = ai.usage!!.copy(remainingCount = 0)
            vm.loadAiUsage()
            advanceUntilIdle()
            assertEquals(AiCardState.Exhausted(LocalDate.of(2026, 11, 16)), vm.uiState.value.aiCard)

            ai.usage = null
            vm.loadAiUsage()
            advanceUntilIdle()
            assertEquals(AiCardState.Failed, vm.uiState.value.aiCard)
            assertEquals(2, vm.uiState.value.routines.size)
            assertNull(vm.uiState.value.loadError)
        }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** T1 */
    @Test
    fun initialStyleFollowsTimes() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            viewModel(times = 3)
            advanceUntilIdle()
            routines.recommendation = recommendation(WorkoutStyle.SPLIT)
            viewModel(times = 4)
            advanceUntilIdle()

            assertEquals(listOf(3 to WorkoutStyle.FULL_BODY, 4 to WorkoutStyle.SPLIT), routines.recommendationCalls)
        }

    /** T2 */
    @Test
    fun styleSwitchReloadsAndResetsEdits() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded(times = 3)
            vm.onExerciseClick(0, 1)
            vm.onRemoveExercise(0, 0)
            vm.onSwapExercise(0, 1)
            routines.recommendation = recommendation(WorkoutStyle.SPLIT)

            vm.onStyleSelected(WorkoutStyle.SPLIT)
            advanceUntilIdle()
            // 다시 받기 전에 연 검색의 결과가 늦게 와도 새 추천에 붙지 않는다(리뷰 F4)
            vm.onExerciseSelected(127)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(3 to WorkoutStyle.SPLIT, routines.recommendationCalls.last())
            assertEquals(WorkoutStyle.SPLIT, state.shownStyle)
            assertNull(state.exerciseSheet)
            assertTrue(state.routines.all { routine -> routine.exercises.none { it.removed || it.changed } })
        }

    /** T3 */
    @Test
    fun serverChangedStyleShowsNote() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded(times = 2)
            assertFalse(vm.uiState.value.styleChangedByServer)

            vm.onStyleSelected(WorkoutStyle.SPLIT)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(2 to WorkoutStyle.SPLIT, routines.recommendationCalls.last())
            assertEquals(WorkoutStyle.FULL_BODY, state.shownStyle)
            assertTrue(state.styleChangedByServer)
        }

    /** T4 */
    @Test
    fun removeAndRestore() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()

            vm.onRemoveExercise(1, 0)
            vm.onRemoveExercise(1, 1)
            var b = vm.uiState.value.routines[1]
            assertFalse(b.canSelect)
            assertFalse(b.isSelected)
            vm.onToggleRoutine(1)
            assertFalse(
                vm.uiState.value.routines[1]
                    .isSelected,
            )

            vm.onRestoreExercise(1, 0)
            b = vm.uiState.value.routines[1]
            assertTrue(b.isSelected)
            assertEquals(1, b.remaining.size)

            // 직접 끈 루틴은 되돌리기로 다시 켜지지 않는다(리뷰 F2)
            vm.onToggleRoutine(0)
            vm.onRemoveExercise(0, 0)
            vm.onRestoreExercise(0, 0)
            assertFalse(
                vm.uiState.value.routines[0]
                    .isSelected,
            )

            vm.onToggleRoutine(1)
            assertEquals(0, vm.uiState.value.selectedCount)
            assertFalse(vm.uiState.value.canSave)
            vm.onSave()
            advanceUntilIdle()
            assertTrue(routines.savedChoices.isEmpty())
        }

    /** 시안 W44. 칩을 누르면 시트가 열리고, 빼기·바꾸기는 시트를 닫는다. 뺀 칩을 누르면 시트 없이 되돌린다 */
    @Test
    fun exerciseSheetOpensAndRemovedChipRestores() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()

            vm.onExerciseClick(0, 1)
            assertEquals(ExerciseSheetTarget(0, 1), vm.uiState.value.exerciseSheet)
            vm.onSheetDismissed()
            assertNull(vm.uiState.value.exerciseSheet)

            vm.onExerciseClick(0, 0)
            vm.onRemoveExercise(0, 0)
            assertNull(vm.uiState.value.exerciseSheet)
            assertTrue(
                vm.uiState.value.routines[0]
                    .exercises[0]
                    .removed,
            )

            vm.onExerciseClick(0, 0)
            assertNull(vm.uiState.value.exerciseSheet)
            assertFalse(
                vm.uiState.value.routines[0]
                    .exercises[0]
                    .removed,
            )

            vm.onExerciseClick(0, 1)
            vm.onSwapExercise(0, 1)
            assertNull(vm.uiState.value.exerciseSheet)
            assertEquals(
                BodyPart.CHEST to false,
                vm.uiState.value.swapRequest
                    ?.let { it.bodyPart to it.lockBodyPart },
            )
        }

    /** T5 */
    @Test
    fun swapResultReplacesOnlyThatSlot() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()

            vm.onSwapExercise(0, 0)
            vm.onExerciseSelected(127)
            advanceUntilIdle()
            val swapped =
                vm.uiState.value.routines[0]
                    .exercises[0]
            assertEquals(127L, swapped.exerciseId)
            assertEquals("레그 프레스", swapped.nameKo)
            assertEquals(BodyPart.LOWER_BODY, swapped.bodyPart)
            assertTrue(swapped.changed)
            assertEquals(
                42L,
                vm.uiState.value.routines[0]
                    .exercises[1]
                    .exerciseId,
            )

            vm.onSwapExercise(0, 1)
            vm.onExerciseSelected(999)
            advanceUntilIdle()
            assertEquals(
                42L,
                vm.uiState.value.routines[0]
                    .exercises[1]
                    .exerciseId,
            )

            // 바꾸기를 누르지 않고 들어온 결과는 무시한다
            vm.onExerciseSelected(127)
            advanceUntilIdle()
            assertEquals(
                42L,
                vm.uiState.value.routines[0]
                    .exercises[1]
                    .exerciseId,
            )
        }

    /** T6 */
    @Test
    fun swapSearchArgsLockCardio() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()

            vm.onSwapExercise(0, 0)
            assertEquals(
                BodyPart.LOWER_BODY to false,
                vm.uiState.value.swapRequest
                    ?.let { it.bodyPart to it.lockBodyPart },
            )
            // W45 바꾸기 화면에 루틴 이름과 지금 종목을 넘긴다
            val first = vm.uiState.value.routines[0]
            val request = vm.uiState.value.swapRequest!!
            assertEquals(first.name, request.routineName)
            assertEquals(first.exercises[0].exerciseId, request.currentExerciseId)
            assertEquals(first.exercises[0].nameKo, request.currentExerciseName)
            vm.onSwapRequestConsumed()
            assertNull(vm.uiState.value.swapRequest)

            vm.onSwapExercise(0, 2)
            assertEquals(
                BodyPart.CARDIO to true,
                vm.uiState.value.swapRequest
                    ?.let { it.bodyPart to it.lockBodyPart },
            )
            // 유산소 자리에 근력 운동이 와도 바꾸지 않는다
            vm.onExerciseSelected(127)
            advanceUntilIdle()
            assertEquals(
                9001L,
                vm.uiState.value.routines[0]
                    .exercises[2]
                    .exerciseId,
            )

            vm.onSwapExercise(0, 2)
            vm.onExerciseSelected(9002)
            advanceUntilIdle()
            assertEquals(
                9002L,
                vm.uiState.value.routines[0]
                    .exercises[2]
                    .exerciseId,
            )
        }

    /** T7 */
    @Test
    fun saveSendsSelectedSlotsOnly() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            vm.onToggleRoutine(1)
            vm.onRemoveExercise(0, 2)
            vm.onSwapExercise(0, 1)
            vm.onExerciseSelected(127)
            advanceUntilIdle()

            vm.onSave()
            advanceUntilIdle()

            assertEquals(
                listOf(listOf(RecommendedRoutineChoice("FULL_A", listOf(SlotChoice(1, 122), SlotChoice(2, 127))))),
                routines.savedChoices,
            )
        }

    /** T8 */
    @Test
    fun saveSucceedsOnce() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            val gate = CompletableDeferred<Unit>()
            routines.beforeSaveRecommended = { gate.await() }

            assertTrue(vm.onBack())
            vm.onSave()
            runCurrent()
            assertTrue(vm.uiState.value.isSaving)
            assertFalse(vm.uiState.value.canSave)
            // 저장 중에는 뒤로가기로 나가지 않는다(리뷰 F1)
            assertFalse(vm.onBack())
            vm.onSave()
            vm.onRemoveExercise(0, 0)
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, routines.savedChoices.size)
            // 저장 뒤 화면(W46)을 보이고, 아직 닫지 않는다
            assertEquals(
                listOf("FULL_A", "FULL_B"),
                vm.uiState.value.saved
                    ?.map { it.name },
            )
            assertNull(vm.uiState.value.result)
            assertFalse(
                vm.uiState.value.routines[0]
                    .exercises[0]
                    .removed,
            )

            // 뒤로 가면 결과만 넘기고, "내 루틴 보기"는 내 루틴 목록을 연다
            assertFalse(vm.onBack())
            assertEquals(RoutineRecommendResult.SAVED, vm.uiState.value.result)
            assertFalse(vm.uiState.value.openRoutineList)
            vm.onResultConsumed()
            assertNull(vm.uiState.value.result)
            vm.onOpenRoutines()
            assertEquals(RoutineRecommendResult.SAVED, vm.uiState.value.result)
            assertTrue(vm.uiState.value.openRoutineList)
            vm.onResultConsumed()
            assertFalse(vm.uiState.value.openRoutineList)
        }

    /** T9 */
    @Test
    fun rejectedSaveReloads() =
        runTest {
            for (code in listOf("WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE", "WORKOUT_ROUTINE_INVALID")) {
                val repository = FakeRoutineRepository()
                repository.recommendation = recommendation(WorkoutStyle.FULL_BODY)
                val vm = RoutineRecommendViewModel(handle(3), repository, catalog, ai)
                advanceUntilIdle()
                vm.onRemoveExercise(0, 0)
                repository.saveRecommendedError = ApiException(status = 400, code = code)

                vm.onSave()
                advanceUntilIdle()

                val state = vm.uiState.value
                assertEquals(code, 2, repository.recommendationCalls.size)
                assertEquals(code, RecommendNotice.RELOADED, state.notice)
                assertFalse(code, state.routines[0].exercises[0].removed)
                assertNull(code, state.result)
            }
        }

    /** T10 */
    @Test
    fun networkFailureDoesNotRetry() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            routines.saveRecommendedError = ApiException(status = null, code = ApiException.NETWORK)

            vm.onSave()
            advanceUntilIdle()

            assertEquals(1, routines.savedChoices.size)
            assertEquals(RecommendNotice.SAVE_UNKNOWN, vm.uiState.value.notice)
            assertFalse(vm.uiState.value.isSaving)
            assertNull(vm.uiState.value.result)
            vm.onOpenRoutines()
            assertEquals(RoutineRecommendResult.UNKNOWN, vm.uiState.value.result)
            assertTrue(vm.uiState.value.openRoutineList)

            // 저장됐는지 모를 때 뒤로가기도 내 루틴이 새로 받게 결과를 넘긴다(리뷰 F1)
            vm.onResultConsumed()
            assertFalse(vm.onBack())
            assertEquals(RoutineRecommendResult.UNKNOWN, vm.uiState.value.result)
            assertFalse(vm.uiState.value.openRoutineList)
        }

    /** T11 */
    @Test
    fun previewFailureAndEmpty() =
        runTest {
            routines.recommendationError = ApiException(status = null, code = ApiException.NETWORK)
            val vm = loaded()
            assertEquals(RecommendLoadError.FAILED, vm.uiState.value.loadError)
            assertFalse(vm.uiState.value.canSave)

            routines.recommendationError = null
            routines.recommendation =
                RoutineRecommendation(
                    WorkoutStyle.FULL_BODY,
                    HealthGoal.LOSE,
                    listOf(RecommendedRoutine("FULL_A", "전신 A", 1, emptyList())),
                )
            vm.onRetry()
            advanceUntilIdle()
            assertEquals(2, routines.recommendationCalls.size)
            assertEquals(RecommendLoadError.EMPTY, vm.uiState.value.loadError)

            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            vm.onRetry()
            advanceUntilIdle()
            assertNull(vm.uiState.value.loadError)
            assertTrue(vm.uiState.value.canSave)
        }

    /** T12 */
    @Test
    fun existingNameMarked() =
        runTest {
            routines.routines = mutableListOf(Routine(id = 1, name = "전신 A", exercises = emptyList()))
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()

            assertEquals(
                listOf(true, false),
                vm.uiState.value.routines
                    .map { it.nameTaken },
            )
        }

    private fun TestScope.loaded(times: Int = 3): RoutineRecommendViewModel = viewModel(times).also { advanceUntilIdle() }

    private fun viewModel(times: Int) = RoutineRecommendViewModel(handle(times), routines, catalog, ai)

    private fun handle(times: Int) = SavedStateHandle(mapOf(RoutineRecommendNavigation.ARG_TIMES_PER_WEEK to times))

    /** 전신 A(스쿼트·벤치·러닝머신)와 전신 B(스쿼트·벤치) */
    private fun recommendation(style: WorkoutStyle) =
        RoutineRecommendation(
            style = style,
            healthGoal = HealthGoal.LOSE,
            routines =
                listOf(
                    RecommendedRoutine(
                        "FULL_A",
                        "전신 A",
                        1,
                        listOf(
                            RecommendedExercise(1, 122, "바벨 스쿼트", BodyPart.LOWER_BODY),
                            RecommendedExercise(2, 42, "바벨 벤치프레스", BodyPart.CHEST),
                            RecommendedExercise(7, 9001, "러닝머신", BodyPart.CARDIO),
                        ),
                    ),
                    RecommendedRoutine(
                        "FULL_B",
                        "전신 B",
                        1,
                        listOf(
                            RecommendedExercise(1, 122, "바벨 스쿼트", BodyPart.LOWER_BODY),
                            RecommendedExercise(2, 42, "바벨 벤치프레스", BodyPart.CHEST),
                        ),
                    ),
                ),
        )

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
