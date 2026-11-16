package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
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
import kotlin.random.Random

/** 플랜 S15P31E101-490의 T1-T12와 두 묶음 고르기. 저장소와 카탈로그는 대역이다 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoutineRecommendViewModelTest {
    private companion object {
        const val SEEDS = 20
    }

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

    @After
    fun tearDown() = Dispatchers.resetMain()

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

    /** T1. 전신과 분할을 모두 받고, 주 횟수에 맞는 묶음(3회 전신, 4회 분할)이 앞이다 */
    @Test
    fun loadsBothStylesRecommendedFirst() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val three = loaded(times = 3)
            routines.recommendation = recommendation(WorkoutStyle.SPLIT)
            val four = loaded(times = 4)

            assertEquals(
                listOf(
                    3 to WorkoutStyle.FULL_BODY,
                    3 to WorkoutStyle.SPLIT,
                    4 to WorkoutStyle.SPLIT,
                    4 to WorkoutStyle.FULL_BODY,
                ),
                routines.recommendationCalls,
            )
            assertEquals(WorkoutStyle.FULL_BODY, three.uiState.value.recommendedStyle)
            assertEquals(
                listOf(WorkoutStyle.FULL_BODY, WorkoutStyle.SPLIT),
                three.uiState.value.sections
                    .map { it.style },
            )
            assertEquals(WorkoutStyle.SPLIT, four.uiState.value.recommendedStyle)
            assertEquals(
                listOf(WorkoutStyle.SPLIT, WorkoutStyle.FULL_BODY),
                four.uiState.value.sections
                    .map { it.style },
            )
        }

    /** 처음에는 아무것도 고르지 않았고 가져오기를 누를 수 없다. 카드를 누르면 고르고 다시 누르면 푼다 */
    @Test
    fun startsUnselected() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            assertTrue(
                vm.uiState.value.routines
                    .none { it.isSelected },
            )
            assertFalse(vm.uiState.value.canSave)

            vm.onToggleRoutine(1)
            assertEquals(1, vm.uiState.value.selectedCount)
            assertTrue(vm.uiState.value.canSave)
            vm.onToggleRoutine(1)
            assertEquals(0, vm.uiState.value.selectedCount)
        }

    /**
     * 두 묶음을 나란히 보인다. 분할 3회에 섞인 전신 A는 앞 묶음(전신)에만 둔다(같은 키는 한 요청에 한 번만).
     * 묶음을 섞어 고른 루틴은 한 번에 저장한다
     */
    @Test
    fun bothSectionsDedupedAndSavedTogether() =
        runTest {
            val styled = styled()
            styled.byStyle[WorkoutStyle.FULL_BODY] =
                pack(WorkoutStyle.FULL_BODY, "FULL_A" to "전신 A", "FULL_B" to "전신 B", "FULL_C" to "전신 C")
            styled.byStyle[WorkoutStyle.SPLIT] = pack(WorkoutStyle.SPLIT, "UPPER_A" to "상체 A", "LOWER_A" to "하체 A", "FULL_A" to "전신 A")
            val vm = loaded(times = 3, repository = styled)

            val state = vm.uiState.value
            assertEquals(listOf("FULL_A", "FULL_B", "FULL_C", "UPPER_A", "LOWER_A"), state.routines.map { it.key })
            assertEquals(
                listOf(WorkoutStyle.FULL_BODY, WorkoutStyle.FULL_BODY, WorkoutStyle.FULL_BODY, WorkoutStyle.SPLIT, WorkoutStyle.SPLIT),
                state.routines.map { it.style },
            )
            assertTrue(state.sections.all { it.status == SectionStatus.LOADED })

            vm.onToggleRoutine(1)
            vm.onToggleRoutine(3)
            vm.onSave()
            advanceUntilIdle()

            assertEquals(listOf(listOf("FULL_B", "UPPER_A")), routines.savedChoices.map { call -> call.map { it.key } })
            assertEquals(RoutineRecommendResult.SAVED, vm.uiState.value.result)
            assertEquals(2, vm.uiState.value.savedCount)
        }

    /** T3. 분할 1·2회는 서버가 전신으로 준다. 전신 묶음과 같으므로 분할 묶음은 비우고(화면에서 숨긴다) 전신만 보인다 */
    @Test
    fun serverChangedStyleHidesDuplicateSection() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded(times = 2)

            val state = vm.uiState.value
            assertEquals(listOf(2 to WorkoutStyle.FULL_BODY, 2 to WorkoutStyle.SPLIT), routines.recommendationCalls)
            assertEquals(listOf("FULL_A", "FULL_B"), state.routines.map { it.key })
            assertTrue(state.routines.all { it.style == WorkoutStyle.FULL_BODY })
            assertNull(state.loadError)
        }

    /** 한 묶음만 받지 못하면 다른 묶음은 그대로 보이고, 그 묶음만 다시 받는다. 고르던 것은 남는다 */
    @Test
    fun oneSectionFailsOtherShownAndRetried() =
        runTest {
            val styled = styled()
            styled.byStyle[WorkoutStyle.FULL_BODY] = pack(WorkoutStyle.FULL_BODY, "FULL_A" to "전신 A", "FULL_B" to "전신 B")
            styled.byStyle[WorkoutStyle.SPLIT] = pack(WorkoutStyle.SPLIT, "UPPER_A" to "상체 A")
            styled.failing += WorkoutStyle.SPLIT
            val vm = loaded(times = 3, repository = styled)

            var state = vm.uiState.value
            assertNull(state.loadError)
            assertEquals(listOf("FULL_A", "FULL_B"), state.routines.map { it.key })
            assertEquals(SectionStatus.FAILED, state.sections.single { it.style == WorkoutStyle.SPLIT }.status)

            vm.onToggleRoutine(0)
            vm.onRemoveExercise(0, 0)
            styled.failing.clear()
            vm.onRetrySection(WorkoutStyle.SPLIT)
            assertEquals(
                SectionStatus.LOADING,
                vm.uiState.value.sections
                    .single { it.style == WorkoutStyle.SPLIT }
                    .status,
            )
            assertFalse(vm.uiState.value.isLoading)
            advanceUntilIdle()

            state = vm.uiState.value
            assertEquals(listOf("FULL_A", "FULL_B", "UPPER_A"), state.routines.map { it.key })
            assertEquals(SectionStatus.LOADED, state.sections.single { it.style == WorkoutStyle.SPLIT }.status)
            assertTrue(state.routines[0].selected)
            assertTrue(state.routines[0].exercises[0].removed)
            assertEquals(listOf(WorkoutStyle.FULL_BODY, WorkoutStyle.SPLIT, WorkoutStyle.SPLIT), styled.calls.map { it.second })
        }

    /** 앞 묶음(전신)만 실패하고 뒤 묶음(분할)이 겹친 루틴(전신 A)을 받았으면, 전신을 다시 받을 때 전신 A를 전신 묶음으로 옮긴다(리뷰 F5) */
    @Test
    fun retriedFirstSectionClaimsSharedRoutine() =
        runTest {
            val styled = styled()
            styled.byStyle[WorkoutStyle.FULL_BODY] =
                pack(WorkoutStyle.FULL_BODY, "FULL_A" to "전신 A", "FULL_B" to "전신 B", "FULL_C" to "전신 C")
            styled.byStyle[WorkoutStyle.SPLIT] = pack(WorkoutStyle.SPLIT, "FULL_A" to "전신 A", "UPPER_A" to "상체 A")
            styled.failing += WorkoutStyle.FULL_BODY
            val vm = loaded(times = 3, repository = styled)
            vm.onToggleRoutine(0)

            styled.failing.clear()
            vm.onRetrySection(WorkoutStyle.FULL_BODY)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(
                listOf("FULL_A", "FULL_B", "FULL_C"),
                state.routines.filter { it.style == WorkoutStyle.FULL_BODY }.map { it.key },
            )
            assertEquals(listOf("UPPER_A"), state.routines.filter { it.style == WorkoutStyle.SPLIT }.map { it.key })
            assertTrue(state.routines.single { it.key == "FULL_A" }.selected)
        }

    /** T4. 종목을 다 뺀 루틴은 고를 수 없다. 되돌리기는 회원의 선택을 바꾸지 않는다(리뷰 F2) */
    @Test
    fun removeAndRestore() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()

            vm.onToggleRoutine(1)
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

            // 골랐던 루틴은 되돌리면 다시 고른 상태다
            vm.onRestoreExercise(1, 0)
            b = vm.uiState.value.routines[1]
            assertTrue(b.isSelected)
            assertEquals(1, b.remaining.size)

            // 고르지 않은 루틴은 되돌려도 고르지 않은 상태다
            vm.onRemoveExercise(0, 0)
            vm.onRemoveExercise(0, 1)
            vm.onRemoveExercise(0, 2)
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

    /** 다시 받기 전에 연 종목 찾기의 결과가 늦게 와도 새로 받은 추천에 붙지 않는다(리뷰 F8) */
    @Test
    fun lateSwapResultAfterReloadIsIgnored() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            vm.onSwapExercise(0, 1)

            vm.onRetry()
            advanceUntilIdle()
            vm.onExerciseSelected(127)
            advanceUntilIdle()

            assertTrue(
                vm.uiState.value.routines
                    .all { routine -> routine.exercises.none { it.changed } },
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
            vm.onToggleRoutine(0)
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

    /** T8. 저장은 한 번만 보낸다. 성공하면 저장 뒤 화면 없이 결과와 가져온 수를 넘겨 닫는다 */
    @Test
    fun saveSucceedsOnce() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            vm.onToggleRoutine(0)
            vm.onToggleRoutine(1)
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
            assertEquals(RoutineRecommendResult.SAVED, vm.uiState.value.result)
            assertEquals(2, vm.uiState.value.savedCount)
            assertFalse(vm.uiState.value.openRoutineList)
            assertFalse(
                vm.uiState.value.routines[0]
                    .exercises[0]
                    .removed,
            )
            vm.onResultConsumed()
            assertNull(vm.uiState.value.result)
            assertEquals(0, vm.uiState.value.savedCount)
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
                vm.onToggleRoutine(0)
                vm.onRemoveExercise(0, 0)
                repository.saveRecommendedError = ApiException(status = 400, code = code)

                vm.onSave()
                advanceUntilIdle()

                val state = vm.uiState.value
                // 처음 두 묶음, 다시 두 묶음
                assertEquals(code, 4, repository.recommendationCalls.size)
                assertEquals(code, RecommendNotice.RELOADED, state.notice)
                assertFalse(code, state.routines[0].exercises[0].removed)
                assertFalse(code, state.routines[0].isSelected)
                assertNull(code, state.result)
            }
        }

    /** T10 */
    @Test
    fun networkFailureDoesNotRetry() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            vm.onToggleRoutine(0)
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
            assertEquals(0, vm.uiState.value.savedCount)

            // 저장됐는지 모를 때 뒤로가기도 내 루틴이 새로 받게 결과를 넘긴다(리뷰 F1)
            vm.onResultConsumed()
            assertFalse(vm.onBack())
            assertEquals(RoutineRecommendResult.UNKNOWN, vm.uiState.value.result)
            assertFalse(vm.uiState.value.openRoutineList)
        }

    /** T11. 두 묶음 모두 받지 못하면 실패, 둘 다 비면 빈 화면이다 */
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
            assertEquals(4, routines.recommendationCalls.size)
            assertEquals(RecommendLoadError.EMPTY, vm.uiState.value.loadError)

            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            vm.onRetry()
            advanceUntilIdle()
            assertNull(vm.uiState.value.loadError)
            vm.onToggleRoutine(0)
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

    /** S15P31E101-738 T1. 근력 자리는 같은 부위의 다른 운동, 유산소 자리는 다른 유산소로 바뀐다. 대안이 없는 벤치는 그대로다 */
    @Test
    fun shuffleReplacesWithSameBodyPart() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded(random = Random(1))

            vm.onShuffle()
            assertTrue(vm.uiState.value.isShuffling)
            assertFalse(vm.uiState.value.canShuffle)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertFalse(state.isShuffling)
            assertEquals(listOf(127L, 42L, 9002L), state.routines[0].exercises.map { it.exerciseId })
            assertEquals(listOf("레그 프레스", "바벨 벤치프레스", "실내 자전거"), state.routines[0].exercises.map { it.nameKo })
            assertEquals(
                listOf(BodyPart.LOWER_BODY, BodyPart.CHEST, BodyPart.CARDIO),
                state.routines[0].exercises.map { it.bodyPart },
            )
            assertEquals(listOf(127L, 42L), state.routines[1].exercises.map { it.exerciseId })
            assertEquals(ShuffleNotice.SHUFFLED, state.shuffleNotice)

            vm.onShuffleNoticeShown()
            assertNull(vm.uiState.value.shuffleNotice)
        }

    /** T2. 같은 부위 자리가 둘이면 서로 다른 운동을 고르고, 지금 보이지 않는 운동을 먼저 고른다 */
    @Test
    fun shuffleAvoidsDuplicatesInRoutine() =
        runTest {
            catalog.exercises = catalog.exercises + exercise(128, "런지", BodyPart.LOWER_BODY)
            routines.recommendation =
                RoutineRecommendation(
                    WorkoutStyle.FULL_BODY,
                    HealthGoal.LOSE,
                    listOf(
                        RecommendedRoutine(
                            "FULL_A",
                            "전신 A",
                            1,
                            listOf(
                                RecommendedExercise(1, 122, "바벨 스쿼트", BodyPart.LOWER_BODY),
                                RecommendedExercise(2, 127, "레그 프레스", BodyPart.LOWER_BODY),
                            ),
                        ),
                    ),
                )
            repeat(SEEDS) { seed ->
                val vm = loaded(random = Random(seed))
                vm.onShuffle()
                advanceUntilIdle()

                val exercises =
                    vm.uiState.value.routines[0]
                        .exercises
                val ids = exercises.map { it.exerciseId }
                assertEquals(128L, ids[0])
                assertEquals(ids.distinct(), ids)
                assertTrue(exercises.all { it.bodyPart == BodyPart.LOWER_BODY })
            }
        }

    /** T3. 뺀 종목은 뺀 채 원래 운동으로 남고, 고른 루틴은 그대로 고른 상태다. 되돌리면 원래 운동이 돌아온다 */
    @Test
    fun shuffleKeepsRemovedAndSelection() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            vm.onRemoveExercise(0, 0)
            vm.onToggleRoutine(0)

            vm.onShuffle()
            advanceUntilIdle()

            val routine = vm.uiState.value.routines[0]
            assertTrue(routine.isSelected)
            assertFalse(
                vm.uiState.value.routines[1]
                    .selected,
            )
            assertTrue(routine.exercises[0].removed)
            assertEquals(122L, routine.exercises[0].exerciseId)
            assertEquals(9002L, routine.exercises[2].exerciseId)

            vm.onRestoreExercise(0, 0)
            assertEquals(
                122L,
                vm.uiState.value.routines[0]
                    .exercises[0]
                    .exerciseId,
            )
            assertFalse(
                vm.uiState.value.routines[0]
                    .exercises[0]
                    .removed,
            )
        }

    /** T4. 손으로 다른 부위 운동으로 바꾼 자리도 다시 고르며, 자리의 원래 부위로 돌아간다 */
    @Test
    fun shuffleResetsManualSwapToSlotBodyPart() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            vm.onSwapExercise(1, 0)
            vm.onExerciseSelected(42)
            advanceUntilIdle()
            assertEquals(
                BodyPart.CHEST,
                vm.uiState.value.routines[1]
                    .exercises[0]
                    .bodyPart,
            )

            vm.onShuffle()
            advanceUntilIdle()

            val slot =
                vm.uiState.value.routines[1]
                    .exercises[0]
            assertEquals(BodyPart.LOWER_BODY, slot.bodyPart)
            assertTrue(slot.exerciseId in setOf(122L, 127L))
        }

    /** T5. 바꾼 뒤 저장하면 자리마다 바꾼 운동 ID를 보낸다 */
    @Test
    fun saveUsesShuffledIds() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            vm.onShuffle()
            advanceUntilIdle()
            vm.onToggleRoutine(0)
            vm.onSave()
            advanceUntilIdle()

            assertEquals(
                listOf(RecommendedRoutineChoice("FULL_A", listOf(SlotChoice(1, 127), SlotChoice(2, 42), SlotChoice(7, 9002)))),
                routines.savedChoices.single(),
            )
        }

    /** T6. 사본이 비어 있고 새로 받지도 못하면 종목은 그대로 두고 실패 알림을 띄운다. 다시 누를 수 있다 */
    @Test
    fun shuffleCatalogFailureKeepsRoutines() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            val before = vm.uiState.value.routines
            catalog.exercises = emptyList()
            catalog.refreshError = ApiException(status = null, code = ApiException.NETWORK)

            vm.onShuffle()
            advanceUntilIdle()

            assertEquals(1, catalog.refreshCount)
            assertEquals(before, vm.uiState.value.routines)
            assertEquals(ShuffleNotice.CATALOG_FAILED, vm.uiState.value.shuffleNotice)
            assertFalse(vm.uiState.value.isShuffling)
            assertTrue(vm.uiState.value.canShuffle)
        }

    /** T7. 지금 운동밖에 없으면 그대로 두고 바꿀 운동이 없다고 알린다 */
    @Test
    fun shuffleNoAlternative() =
        runTest {
            catalog.exercises =
                listOf(
                    exercise(122, "바벨 스쿼트", BodyPart.LOWER_BODY),
                    exercise(42, "바벨 벤치프레스", BodyPart.CHEST),
                    exercise(9001, "러닝머신", BodyPart.CARDIO),
                )
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            val before = vm.uiState.value.routines

            vm.onShuffle()
            advanceUntilIdle()

            assertEquals(before, vm.uiState.value.routines)
            assertEquals(ShuffleNotice.NO_ALTERNATIVE, vm.uiState.value.shuffleNotice)
        }

    /** T8. 저장 중에는 바꾸지 않는다 */
    @Test
    fun shuffleBlockedWhileSaving() =
        runTest {
            routines.recommendation = recommendation(WorkoutStyle.FULL_BODY)
            val vm = loaded()
            val gate = CompletableDeferred<Unit>()
            routines.beforeSaveRecommended = { gate.await() }
            vm.onToggleRoutine(0)
            vm.onSave()
            runCurrent()
            assertTrue(vm.uiState.value.isSaving)
            assertFalse(vm.uiState.value.canShuffle)

            vm.onShuffle()
            runCurrent()
            assertFalse(vm.uiState.value.isShuffling)
            assertNull(vm.uiState.value.shuffleNotice)
            assertEquals(
                122L,
                vm.uiState.value.routines[0]
                    .exercises[0]
                    .exerciseId,
            )
            gate.complete(Unit)
            advanceUntilIdle()
        }

    private fun TestScope.loaded(
        times: Int = 3,
        repository: RoutineRepository = routines,
        random: Random = Random(0),
    ): RoutineRecommendViewModel = RoutineRecommendViewModel(handle(times), repository, catalog, ai, random).also { advanceUntilIdle() }

    private fun handle(times: Int) = SavedStateHandle(mapOf(RoutineRecommendNavigation.ARG_TIMES_PER_WEEK to times))

    private fun styled() = StyledRoutineRepository(routines)

    /** 방식마다 다른 추천을 주는 대역. 저장과 사본은 [FakeRoutineRepository]에 맡긴다 */
    private class StyledRoutineRepository(
        private val base: FakeRoutineRepository,
    ) : RoutineRepository by base {
        val byStyle = mutableMapOf<WorkoutStyle, RoutineRecommendation>()
        val failing = mutableSetOf<WorkoutStyle>()
        val calls = mutableListOf<Pair<Int, WorkoutStyle>>()

        override suspend fun getRecommendation(
            timesPerWeek: Int,
            style: WorkoutStyle,
        ): RoutineRecommendation {
            calls += timesPerWeek to style
            if (style in failing) throw ApiException(status = null, code = ApiException.NETWORK)
            return byStyle[style] ?: error("추천 응답 미설정")
        }
    }

    /** 키와 이름마다 종목 하나(스쿼트)인 묶음 */
    private fun pack(
        style: WorkoutStyle,
        vararg routines: Pair<String, String>,
    ) = RoutineRecommendation(
        style = style,
        healthGoal = HealthGoal.LOSE,
        routines =
            routines.map { (key, name) ->
                RecommendedRoutine(key, name, 1, listOf(RecommendedExercise(1, 122, "바벨 스쿼트", BodyPart.LOWER_BODY)))
            },
    )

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
