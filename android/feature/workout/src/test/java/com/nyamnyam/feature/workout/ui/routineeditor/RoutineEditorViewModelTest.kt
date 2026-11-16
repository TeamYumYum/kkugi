package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.MemberChangedException
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 플랜 S15P31E101-114의 T16-T21. 편집 입력·카탈로그 결합·저장·삭제·오류 안내를 본다 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoutineEditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val bench =
        Exercise(42, "바벨 벤치프레스", "Bench Press", BodyPart.CHEST, Equipment.BARBELL, RecordType.WEIGHT_REPS, WeightType.EXTERNAL)
    private val pullUp = Exercise(43, "풀업", "Pull Up", BodyPart.BACK, Equipment.BODYWEIGHT, RecordType.REPS, WeightType.NONE)
    private val catalog = FakeExerciseCatalogRepository(exercises = listOf(bench, pullUp))
    private val sessions = FakeWorkoutSessionRepository()
    private val schedules = FakeWorkoutScheduleRepository()

    /** 오늘은 2026-10-27(화, 한국 날짜)이다 */
    private val clock: Clock = Clock.fixed(Instant.parse("2026-10-27T01:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun editorLoadsRoutineAndResolvesCatalog() =
        runTest {
            val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()))

            val viewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isNew)
            assertFalse(state.isLoading)
            assertEquals(5L, state.routineId)
            assertEquals("상체 A", state.draft.name)
            assertEquals(listOf(42L, 999L), state.draft.exercises.map { it.exerciseId })
            assertEquals("바벨 벤치프레스", state.catalog[42]?.nameKo)
            assertNull(state.catalog[999])
            assertEquals(RecordType.DURATION, state.draft.exercises[1].recordType)
            assertEquals(listOf(SetTargetDraft(durationSeconds = "45")), state.draft.exercises[1].targets)
            assertEquals(SetTargetDraft(weightKg = "62.5", reps = "6"), state.draft.exercises[0].targets[1])
        }

    @Test
    fun selectedExerciseAddsItemWithCatalogPolicy() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(), routineId = null)
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.routineId)

            viewModel.onExerciseSelected(43)
            advanceUntilIdle()
            val added =
                viewModel.uiState.value.draft.exercises
                    .single()
            assertNull(added.routineExerciseId)
            assertEquals(43L, added.exerciseId)
            assertEquals(RecordType.REPS, added.recordType)
            assertEquals(WeightType.NONE, added.weightType)
            assertEquals("90", added.restSeconds)
            assertEquals(listOf(SetTargetDraft(reps = "10")), added.targets)

            viewModel.onExerciseSelected(7)
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.draft.exercises.size)
            assertEquals(RoutineEditorNotice.EXERCISE_MISSING, viewModel.uiState.value.notice)
        }

    /** 플랜 S15P31E101-645 T4. 복수 선택 결과는 고른 순서대로 더하고, 사본에 없는 ID만 빼고 안내한다 */
    @Test
    fun multipleExercisesAddedInOrder() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(), routineId = null)
            advanceUntilIdle()

            viewModel.onExercisesSelected(listOf(43, 42, 999))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(43L, 42L), state.draft.exercises.map { it.exerciseId })
            assertEquals(listOf(RecordType.REPS, RecordType.WEIGHT_REPS), state.draft.exercises.map { it.recordType })
            assertTrue(state.draft.exercises.all { it.routineExerciseId == null })
            assertEquals(RoutineEditorNotice.EXERCISE_MISSING, state.notice)
        }

    /** 플랜 S15P31E101-677 T3. 새 종목은 횟수 10회, 유산소 10분을 채우고 무게는 비워 둔다. 세트가 없을 때 더한 세트도 같다 */
    @Test
    fun selectedExerciseGetsDefaultTargets() =
        runTest {
            val treadmill =
                Exercise(7, "트레드밀", "Treadmill", BodyPart.CARDIO, Equipment.MACHINE, RecordType.DURATION, WeightType.NONE)
            val viewModel =
                RoutineEditorViewModel(
                    routineRepository = FakeRoutineRepository(),
                    catalogRepository = FakeExerciseCatalogRepository(exercises = listOf(bench, treadmill)),
                    sessionRepository = sessions,
                    scheduleRepository = schedules,
                    clock = clock,
                    savedStateHandle = SavedStateHandle(),
                )
            advanceUntilIdle()

            viewModel.onExercisesSelected(listOf(42, 7))
            advanceUntilIdle()

            val exercises = viewModel.uiState.value.draft.exercises
            assertEquals(listOf(SetTargetDraft(reps = "10")), exercises[0].targets)
            assertEquals(listOf(SetTargetDraft(durationSeconds = "600")), exercises[1].targets)
            viewModel.onRemoveSet(1, 0)
            viewModel.onAddSet(1)
            assertEquals(
                listOf(SetTargetDraft(durationSeconds = "600")),
                viewModel.uiState.value.draft.exercises[1]
                    .targets,
            )
        }

    /** 플랜 S15P31E101-677 T4. 값을 고치지 않은 새 루틴도 저장된다. 비운 무게는 0kg으로 보낸다 */
    @Test
    fun newRoutineWithBlankWeightSaves() =
        runTest {
            val routines = FakeRoutineRepository()
            val viewModel = viewModel(routines, routineId = null)
            advanceUntilIdle()
            viewModel.onNameChanged("새 루틴")
            viewModel.onExerciseSelected(42)
            advanceUntilIdle()

            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(emptyList<DraftError>(), viewModel.uiState.value.errors)
            assertEquals(1, routines.createCount)
            assertEquals(RoutineEditorResult.SAVED, viewModel.uiState.value.result)
        }

    /** 플랜 S15P31E101-645 T5. 앞 종목을 빼면 열린 순번이 당겨지고, 열린 종목을 빼면 목록으로 돌아간다 */
    @Test
    fun openedExerciseFollowsRemoval() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()

            viewModel.onOpenExercise(5)
            assertNull(viewModel.uiState.value.openedExerciseIndex)
            viewModel.onOpenExercise(1)
            assertEquals(1, viewModel.uiState.value.openedExerciseIndex)

            viewModel.onRemoveExercise(0)
            assertEquals(0, viewModel.uiState.value.openedExerciseIndex)
            assertEquals(
                listOf(999L),
                viewModel.uiState.value.draft.exercises
                    .map { it.exerciseId },
            )

            viewModel.onRemoveExercise(0)
            assertNull(viewModel.uiState.value.openedExerciseIndex)

            viewModel.onExercisesSelected(listOf(42))
            advanceUntilIdle()
            viewModel.onOpenExercise(0)
            viewModel.onCloseExercise()
            assertNull(viewModel.uiState.value.openedExerciseIndex)
        }

    @Test
    fun saveInvalidDraftShowsFieldErrorsWithoutCall() =
        runTest {
            val routines = FakeRoutineRepository()
            val viewModel = viewModel(routines, routineId = null)
            advanceUntilIdle()
            viewModel.onNameChanged("루틴")
            viewModel.onExerciseSelected(42)
            advanceUntilIdle()
            viewModel.onTargetChanged(0, 0, DraftField.WEIGHT, "1000.01")
            viewModel.onTargetChanged(0, 0, DraftField.REPS, "8")

            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(0, routines.createCount)
            assertEquals(listOf(DraftError(DraftField.WEIGHT, 0, 0)), viewModel.uiState.value.errors)
            assertEquals(
                "1000.01",
                viewModel.uiState.value.draft.exercises[0]
                    .targets[0]
                    .weightKg,
            )
            assertNull(viewModel.uiState.value.result)
        }

    @Test
    fun saveSuccessEmitsSavedEvent() =
        runTest {
            val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()))
            val gate = CompletableDeferred<Unit>()
            routines.beforeWrite = { gate.await() }
            val newViewModel = viewModel(routines, routineId = null)
            advanceUntilIdle()
            newViewModel.onNameChanged("새 루틴")
            newViewModel.onExerciseSelected(42)
            advanceUntilIdle()
            newViewModel.onTargetChanged(0, 0, DraftField.WEIGHT, "60")
            newViewModel.onTargetChanged(0, 0, DraftField.REPS, "8")

            newViewModel.onSave()
            runCurrent()
            assertTrue(newViewModel.uiState.value.isSaving)
            gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(newViewModel.uiState.value.isSaving)
            assertEquals(RoutineEditorResult.SAVED, newViewModel.uiState.value.result)
            assertEquals(1, routines.createCount)
            assertEquals(2, routines.routines.size)

            val editViewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()
            editViewModel.onNameChanged("바뀐 이름")
            editViewModel.onSave()
            advanceUntilIdle()

            assertEquals(RoutineEditorResult.SAVED, editViewModel.uiState.value.result)
            assertEquals(1, routines.replaceCount)
            assertEquals("바뀐 이름", routines.getRoutine(5)?.name)
        }

    @Test
    fun saveOfflineKeepsDraftAndShowsConnectionNotice() =
        runTest {
            val cases =
                listOf(
                    ApiException(status = null, code = ApiException.NETWORK) to RoutineEditorNotice.CONNECTION,
                    ApiException(status = 400, code = "WORKOUT_ROUTINE_INVALID", message = "내부 메시지") to RoutineEditorNotice.REJECTED,
                    ApiException(status = 400, code = "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE") to RoutineEditorNotice.EXERCISE_UNAVAILABLE,
                    // 경로가 없는 서버의 맨 404는 삭제된 루틴이 아니다(2026-10-23 관제 확인). 계약 404는 saveNotFoundLeavesToList가 본다
                    ApiException(status = 404, code = ApiException.UNKNOWN) to RoutineEditorNotice.SAVE_FAILED,
                    IllegalStateException("저장 실패") to RoutineEditorNotice.SAVE_FAILED,
                )
            for ((failure, expected) in cases) {
                val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()), writeError = failure)
                val viewModel = viewModel(routines, routineId = 5)
                advanceUntilIdle()
                viewModel.onNameChanged("고친 이름")

                viewModel.onSave()
                advanceUntilIdle()

                val state = viewModel.uiState.value
                assertEquals(expected, state.notice)
                assertEquals("고친 이름", state.draft.name)
                assertNull(state.result)
                assertFalse(state.isSaving)
                assertFalse(state.toString().contains("내부 메시지"))
            }
        }

    /** 리뷰 E: 계약 404(`WORKOUT_ROUTINE_NOT_FOUND`)면 승인된 흐름대로 목록으로 돌아간다(플랜 2.3장) */
    @Test
    fun saveNotFoundLeavesToList() =
        runTest {
            val routines =
                FakeRoutineRepository(
                    routines = mutableListOf(storedRoutine()),
                    writeError = ApiException(404, "WORKOUT_ROUTINE_NOT_FOUND"),
                )
            val viewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()
            viewModel.onNameChanged("고친 이름")

            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(RoutineEditorResult.GONE, viewModel.uiState.value.result)
            assertFalse(viewModel.uiState.value.isSaving)

            // 열 때 이미 사본에 없는 루틴도 같은 결과다(D50)
            val missing = viewModel(FakeRoutineRepository(), routineId = 5)
            advanceUntilIdle()
            assertEquals(RoutineEditorResult.GONE, missing.uiState.value.result)
        }

    /** 리뷰 D: 기존 루틴을 읽지 못하면 빈 초안으로 전체 교체(PUT)하지 않는다. 재시도 뒤에만 편집한다 */
    @Test
    fun loadFailureBlocksSaveUntilRetry() =
        runTest {
            val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()), readError = IllegalStateException("읽기 실패"))
            val viewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.loadFailed)
            assertEquals(RoutineEditorNotice.LOAD_FAILED, viewModel.uiState.value.notice)

            viewModel.onNameChanged("새 이름")
            viewModel.onExerciseSelected(42)
            advanceUntilIdle()
            viewModel.onTargetChanged(0, 0, DraftField.WEIGHT, "60")
            viewModel.onTargetChanged(0, 0, DraftField.REPS, "8")
            viewModel.onSave()
            advanceUntilIdle()
            assertEquals(0, routines.replaceCount)
            assertNull(viewModel.uiState.value.result)

            routines.readError = null
            viewModel.onRetryLoad()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.loadFailed)
            assertEquals("상체 A", viewModel.uiState.value.draft.name)
            viewModel.onNameChanged("새 이름")
            viewModel.onSave()
            advanceUntilIdle()
            assertEquals(1, routines.replaceCount)
            assertEquals(RoutineEditorResult.SAVED, viewModel.uiState.value.result)
        }

    @Test
    fun deleteConfirmedRemovesAndNotFoundAlsoLeaves() =
        runTest {
            val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()))
            val viewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()

            viewModel.onDeleteRequested()
            assertTrue(viewModel.uiState.value.showDeleteDialog)
            viewModel.onDeleteDismissed()
            assertFalse(viewModel.uiState.value.showDeleteDialog)
            assertEquals(0, routines.deleteCount)

            viewModel.onDeleteRequested()
            viewModel.onDeleteConfirmed()
            advanceUntilIdle()
            assertEquals(1, routines.deleteCount)
            assertEquals(RoutineEditorResult.DELETED, viewModel.uiState.value.result)
            assertTrue(routines.routines.isEmpty())

            val gone =
                FakeRoutineRepository(
                    routines = mutableListOf(storedRoutine()),
                    writeError = ApiException(404, "WORKOUT_ROUTINE_NOT_FOUND"),
                )
            val goneViewModel = viewModel(gone, routineId = 5)
            advanceUntilIdle()
            goneViewModel.onDeleteRequested()
            goneViewModel.onDeleteConfirmed()
            advanceUntilIdle()
            assertEquals(RoutineEditorResult.DELETED, goneViewModel.uiState.value.result)

            val offline =
                FakeRoutineRepository(routines = mutableListOf(storedRoutine()), writeError = ApiException(null, ApiException.NETWORK))
            val offlineViewModel = viewModel(offline, routineId = 5)
            advanceUntilIdle()
            offlineViewModel.onDeleteRequested()
            offlineViewModel.onDeleteConfirmed()
            advanceUntilIdle()
            assertNull(offlineViewModel.uiState.value.result)
            assertEquals(RoutineEditorNotice.DELETE_CONNECTION, offlineViewModel.uiState.value.notice)
        }

    /** "+ 세트 추가"는 마지막 세트의 무게·횟수를 이어받는다 */
    @Test
    fun addSetCopiesLastSet() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()
            val before =
                viewModel.uiState.value.draft.exercises[0]
                    .targets

            viewModel.onAddSet(0)

            val after =
                viewModel.uiState.value.draft.exercises[0]
                    .targets
            assertEquals(before.size + 1, after.size)
            assertEquals(before.last(), after.last())
        }

    @Test
    fun setActionsEditCopyAndRemove() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()

            viewModel.onCopySet(0, 0)
            assertEquals(
                listOf("60", "60", "62.5"),
                viewModel.uiState.value.draft.exercises[0]
                    .targets
                    .map { it.weightKg },
            )
            viewModel.onTargetChanged(0, 1, DraftField.WEIGHT, "65")
            assertEquals(
                listOf("60", "65", "62.5"),
                viewModel.uiState.value.draft.exercises[0]
                    .targets
                    .map { it.weightKg },
            )
            viewModel.onAddSet(0)
            assertEquals(
                4,
                viewModel.uiState.value.draft.exercises[0]
                    .targets.size,
            )
            viewModel.onRemoveSet(0, 3)
            viewModel.onRemoveSet(0, 2)
            assertEquals(
                listOf("60", "65"),
                viewModel.uiState.value.draft.exercises[0]
                    .targets
                    .map { it.weightKg },
            )
            viewModel.onRestChanged(0, "120")
            assertEquals(
                "120",
                viewModel.uiState.value.draft.exercises[0]
                    .restSeconds,
            )
            viewModel.onRemoveExercise(1)
            assertEquals(
                listOf(42L),
                viewModel.uiState.value.draft.exercises
                    .map { it.exerciseId },
            )
        }

    /** S15P31E101-491 T18: 세트 번호로 대응해 무게를 채우고, 넘친 세트는 마지막 목표를 복사해 더한다. 저장하지 않는다 */
    @Test
    fun loadRecentFillsDraft() =
        runTest {
            val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()))
            sessions.previous = mapOf(42L to record(4))
            val viewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()
            viewModel.onCopySet(0, 1)

            viewModel.onLoadRecent()
            advanceUntilIdle()

            val exercise =
                viewModel.uiState.value.draft.exercises[0]
            assertEquals(listOf("40", "40", "40", "40"), exercise.targets.map { it.weightKg })
            assertEquals(listOf("8", "6", "6", "6"), exercise.targets.map { it.reps })
            assertEquals("90", exercise.restSeconds)
            assertEquals(
                listOf(SetTargetDraft(durationSeconds = "45")),
                viewModel.uiState.value.draft.exercises[1]
                    .targets,
            )
            assertEquals(setOf(42L, 999L), sessions.previousQueries.single())
            // 채운 뒤 저장해야 반영된다고 알린다(W3′, 이전에는 안내가 없었다)
            assertEquals(RoutineEditorNotice.RECENT_LOADED, viewModel.uiState.value.notice)
            assertEquals(0, routines.replaceCount)
        }

    /** T19 */
    @Test
    fun loadRecentWithoutRecord() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()
            val before = viewModel.uiState.value.draft

            viewModel.onLoadRecent()
            advanceUntilIdle()

            assertEquals(RoutineEditorNotice.RECENT_NONE, viewModel.uiState.value.notice)
            assertEquals(before, viewModel.uiState.value.draft)
        }

    /** T20 */
    @Test
    fun loadRecentFailure() =
        runTest {
            sessions.previous = mapOf(42L to record(4))
            sessions.previousError = MemberChangedException()
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()
            val before = viewModel.uiState.value.draft

            viewModel.onLoadRecent()
            advanceUntilIdle()

            assertEquals(RoutineEditorNotice.RECENT_FAILED, viewModel.uiState.value.notice)
            assertEquals(before, viewModel.uiState.value.draft)
            assertFalse(viewModel.uiState.value.isLoadingRecent)
        }

    /** T21 */
    @Test
    fun loadRecentPhoneOnly() =
        runTest {
            sessions.previous = mapOf(42L to record(1))
            sessions.previousServerChecked = false
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()

            viewModel.onLoadRecent()
            advanceUntilIdle()

            assertEquals(RoutineEditorNotice.RECENT_PHONE_ONLY, viewModel.uiState.value.notice)
            assertEquals(
                listOf("40", "62.5"),
                viewModel.uiState.value.draft.exercises[0]
                    .targets
                    .map { it.weightKg },
            )
        }

    /** 리뷰 F1: 서버를 못 읽었고 폰에도 기록이 없으면 "기록 없음" 대신 폰 기록만 확인했다고 알린다 */
    @Test
    fun loadRecentPhoneOnlyWithoutRecord() =
        runTest {
            sessions.previousServerChecked = false
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()
            val before = viewModel.uiState.value.draft

            viewModel.onLoadRecent()
            advanceUntilIdle()

            assertEquals(RoutineEditorNotice.RECENT_PHONE_ONLY, viewModel.uiState.value.notice)
            assertEquals(before, viewModel.uiState.value.draft)
        }

    /** T22 */
    @Test
    fun loadRecentSkipsSkippedExercise() =
        runTest {
            sessions.previous = mapOf(42L to record(1).copy(skipped = true))
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()
            val before = viewModel.uiState.value.draft

            viewModel.onLoadRecent()
            advanceUntilIdle()

            assertEquals(before, viewModel.uiState.value.draft)
        }

    /** T23 */
    @Test
    fun loadRecentBlockedWhileSaving() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()))
            routines.beforeWrite = { gate.await() }
            sessions.previous = mapOf(42L to record(4))
            val viewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()

            viewModel.onSave()
            runCurrent()
            assertTrue(viewModel.uiState.value.isSaving)
            viewModel.onLoadRecent()
            gate.complete(Unit)
            advanceUntilIdle()

            assertTrue(sessions.previousQueries.isEmpty())
        }

    /** 최근 기록을 불러오는 중에는 저장과 삭제를 받지 않는다 */
    @Test
    fun saveBlockedWhileLoadingRecent() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val routines = FakeRoutineRepository(routines = mutableListOf(storedRoutine()))
            sessions.previous = mapOf(42L to record(4))
            sessions.previousGate = gate
            val viewModel = viewModel(routines, routineId = 5)
            advanceUntilIdle()

            viewModel.onLoadRecent()
            runCurrent()
            assertTrue(viewModel.uiState.value.isLoadingRecent)
            viewModel.onSave()
            viewModel.onDeleteRequested()
            viewModel.onDeleteConfirmed()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(0, routines.replaceCount)
            assertEquals(0, routines.deleteCount)
            assertFalse(viewModel.uiState.value.showDeleteDialog)
            assertFalse(viewModel.uiState.value.isLoadingRecent)
        }

    /** 벤치(42)를 [sets]세트 40kg×10으로 끝낸 기록 */
    private fun record(sets: Int) =
        SessionExercise(
            sortOrder = 1,
            originStartOrder = null,
            exerciseId = 42,
            exerciseName = "바벨 벤치프레스",
            recordType = RecordType.WEIGHT_REPS,
            weightType = WeightType.EXTERNAL,
            restSeconds = 60,
            skipped = false,
            sets =
                (1..sets).map {
                    SessionSet(it, null, SetValues(BigDecimal.ZERO, 10), SetValues(BigDecimal("40"), 10), SetStatus.COMPLETED, null)
                },
        )

    @Test
    fun discardDialogOpensAndCloses() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(benchRoutine(BigDecimal("60")))), routineId = 7)
            advanceUntilIdle()

            viewModel.onDiscardRequested()
            assertTrue(viewModel.uiState.value.showDiscardDialog)
            viewModel.onDiscardDismissed()
            assertFalse(viewModel.uiState.value.showDiscardDialog)
        }

    /** W3′-1 "일정" 줄. 이 루틴의 아직 하지 않은 일정만 날짜순으로 읽는다 */
    @Test
    fun loadsUpcomingSchedulesOfRoutine() =
        runTest {
            schedules.schedules +=
                listOf(
                    WorkoutSchedule(1, 5, LocalDate.parse("2026-11-06"), false),
                    WorkoutSchedule(2, 5, LocalDate.parse("2026-10-27"), false),
                    WorkoutSchedule(3, 5, LocalDate.parse("2026-10-20"), false),
                    WorkoutSchedule(4, 6, LocalDate.parse("2026-10-28"), false),
                )
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()

            assertEquals(listOf(LocalDate.parse("2026-10-27"), LocalDate.parse("2026-11-06")), viewModel.uiState.value.upcomingDates)
            assertEquals(LocalDate.parse("2026-10-27"), viewModel.uiState.value.today)
        }

    /** W3′-1 → W22c. 새 루틴은 날짜에 넣을 수 없고, 저장한 루틴은 고른 날마다 일정을 만든다 */
    @Test
    fun datesSheetFromEditor() =
        runTest {
            val newViewModel = viewModel(FakeRoutineRepository(), routineId = null)
            advanceUntilIdle()
            newViewModel.onOpenDates()
            advanceUntilIdle()
            assertNull(newViewModel.uiState.value.dates)

            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()
            viewModel.onOpenDates()
            advanceUntilIdle()
            assertEquals(
                "상체 A",
                viewModel.uiState.value.dates
                    ?.routineName,
            )
            viewModel.onToggleDate(LocalDate.parse("2026-10-28"))
            viewModel.onConfirmDates()
            advanceUntilIdle()

            assertEquals(listOf("create 5 2026-10-28"), schedules.writes)
            assertNull(viewModel.uiState.value.dates)
            assertEquals(listOf(LocalDate.parse("2026-10-28")), viewModel.uiState.value.scheduledDates)
            assertEquals(listOf(LocalDate.parse("2026-10-28")), viewModel.uiState.value.upcomingDates)
        }

    /** W21 "종목 빼기". 뺀 종목을 남겨 되돌리면 원래 자리에 돌아온다 */
    @Test
    fun removedExerciseCanBeUndone() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()

            viewModel.onRemoveExercise(0)
            assertEquals(
                listOf(999L),
                viewModel.uiState.value.draft.exercises
                    .map { it.exerciseId },
            )
            assertEquals(
                42L,
                viewModel.uiState.value.removed
                    ?.exercise
                    ?.exerciseId,
            )

            viewModel.onUndoRemove()
            assertEquals(
                listOf(42L, 999L),
                viewModel.uiState.value.draft.exercises
                    .map { it.exerciseId },
            )
            assertNull(viewModel.uiState.value.removed)
            assertFalse(viewModel.uiState.value.isDirty)
        }

    /** 루틴을 지우면 서버가 지운 일정이 사본에 남지 않도록 일정 사본을 다시 받는다 */
    @Test
    fun deleteRefreshesScheduleCopy() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(routines = mutableListOf(storedRoutine())), routineId = 5)
            advanceUntilIdle()

            viewModel.onDeleteRequested()
            viewModel.onDeleteConfirmed()
            advanceUntilIdle()

            assertEquals(RoutineEditorResult.DELETED, viewModel.uiState.value.result)
            assertEquals(1, schedules.refreshCount)
        }

    @Test
    fun correctedFieldsClearOnlyTheirSavedErrors() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(), routineId = null)
            advanceUntilIdle()
            viewModel.onExerciseSelected(42)
            advanceUntilIdle()
            viewModel.onTargetChanged(0, 0, DraftField.REPS, "0")
            assertTrue(
                viewModel.uiState.value.errors
                    .isEmpty(),
            )

            viewModel.onSave()
            assertTrue(viewModel.uiState.value.error(DraftField.NAME))
            assertTrue(viewModel.uiState.value.error(DraftField.REPS, 0, 0))
            viewModel.onNameChanged("테스트1")
            assertFalse(viewModel.uiState.value.error(DraftField.NAME))
            assertTrue(viewModel.uiState.value.error(DraftField.REPS, 0, 0))
            viewModel.onTargetChanged(0, 0, DraftField.REPS, "5.5")
            assertTrue(viewModel.uiState.value.error(DraftField.REPS, 0, 0))
            viewModel.onTargetChanged(0, 0, DraftField.REPS, "999")
            assertTrue(
                viewModel.uiState.value.errors
                    .isEmpty(),
            )
        }

    @Test
    fun routineNameRemovesTypedAndPastedLineBreaks() =
        runTest {
            val viewModel = viewModel(FakeRoutineRepository(), routineId = null)
            advanceUntilIdle()
            listOf("테스트\n", "테\r\n스트", "테\u0085스\u2028트\u2029").forEach {
                viewModel.onNameChanged(it)
                assertEquals("테스트", viewModel.uiState.value.draft.name)
            }
        }

    private fun viewModel(
        routines: FakeRoutineRepository,
        routineId: Long?,
    ) = RoutineEditorViewModel(
        routineRepository = routines,
        catalogRepository = catalog,
        sessionRepository = sessions,
        scheduleRepository = schedules,
        clock = clock,
        savedStateHandle =
            SavedStateHandle(
                if (routineId ==
                    null
                ) {
                    emptyMap()
                } else {
                    mapOf(RoutineEditorNavigation.ARG_ROUTINE_ID to routineId)
                },
            ),
    )

    /** 종목 42는 카탈로그에 있고 999는 제공 중단이다 */
    private fun storedRoutine() =
        Routine(
            id = 5,
            name = "상체 A",
            exercises =
                listOf(
                    RoutineExercise(
                        routineExerciseId = 51,
                        exerciseId = 42,
                        sortOrder = 1,
                        restSeconds = 90,
                        recordType = RecordType.WEIGHT_REPS,
                        weightType = WeightType.EXTERNAL,
                        targets = listOf(SetTarget(1, BigDecimal("60"), 8, null), SetTarget(2, BigDecimal("62.5"), 6, null)),
                    ),
                    RoutineExercise(
                        routineExerciseId = 52,
                        exerciseId = 999,
                        sortOrder = 2,
                        restSeconds = 60,
                        recordType = RecordType.DURATION,
                        weightType = WeightType.NONE,
                        targets = listOf(SetTarget(1, null, null, 45)),
                    ),
                ),
        )

    private fun benchRoutine(weight: BigDecimal) =
        Routine(
            id = 7,
            name = "푸시 데이",
            exercises =
                listOf(
                    RoutineExercise(
                        routineExerciseId = 71,
                        exerciseId = 42,
                        sortOrder = 1,
                        restSeconds = 90,
                        recordType = RecordType.WEIGHT_REPS,
                        weightType = WeightType.EXTERNAL,
                        targets = listOf(SetTarget(1, weight, 8, null)),
                    ),
                ),
        )
}
