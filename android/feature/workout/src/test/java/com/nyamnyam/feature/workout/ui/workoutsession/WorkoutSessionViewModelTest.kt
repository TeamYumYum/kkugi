package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.setAt
import com.nyamnyam.feature.workout.data.rest.RestAlarmScheduler
import com.nyamnyam.feature.workout.data.upload.WorkoutUploadScheduler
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 플랜 S15P31E101-98의 T1-T15, T17-T19, S15P31E101-99의 T9-T14, S15P31E101-326의 T6-T11. 가짜 Repository와 고정 시계로 시작·입력·완료·휴식·복구를 본다 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutSessionViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-10-28T10:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    private val bench = exercise(42, "바벨 벤치프레스", RecordType.WEIGHT_REPS, WeightType.EXTERNAL)
    private val plank = exercise(7, "플랭크", RecordType.DURATION, WeightType.NONE)
    private val crunch = exercise(9, "크런치", RecordType.REPS, WeightType.NONE)
    private val catalog = FakeExerciseCatalogRepository(exercises = listOf(bench, plank, crunch))

    /** 저장소와 업로드 요청이 함께 남기는 호출 기록. 종료의 전체 순서를 본다(-99 리뷰 F3) */
    private val calls = mutableListOf<String>()
    private val uploads = CountingUploadScheduler(calls)

    /** 휴식 끝 알람 예약 기록. null은 취소다(S15P31E101-327) */
    private val alarms = RecordingRestAlarm()

    private val upperA =
        Routine(
            id = 1,
            name = "상체 A",
            exercises =
                listOf(
                    RoutineExercise(
                        11,
                        42,
                        1,
                        120,
                        RecordType.WEIGHT_REPS,
                        WeightType.EXTERNAL,
                        listOf(weightTarget(1, "60", 8), weightTarget(2, "60", 8)),
                    ),
                    RoutineExercise(12, 7, 2, 0, RecordType.DURATION, WeightType.NONE, listOf(SetTarget(1, null, null, 30))),
                ),
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun startRoutine_copiesConfiguration() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            val started = sessions.started.single()
            assertEquals(SessionSource(1, "상체 A"), started.source)
            assertEquals(now, started.startedAt)
            assertEquals(SessionPosition(1, 1), started.position)
            assertEquals(listOf("바벨 벤치프레스", "플랭크"), started.startExercises.map { it.exerciseName })
            assertEquals(listOf(RecordType.WEIGHT_REPS, RecordType.DURATION), started.startExercises.map { it.recordType })
            assertEquals(listOf(120, 0), started.startExercises.map { it.restSeconds })
            assertEquals(listOf(WeightType.EXTERNAL, WeightType.NONE), started.startExercises.map { it.weightType })
            assertEquals(SetValues(weightKg = BigDecimal("60"), reps = 8), started.startExercises[0].sets[1].target)
            assertEquals(SetValues(durationSeconds = 30), started.startExercises[1].sets[0].target)
            assertTrue(started.startExercises.all { it.originStartOrder == null && it.sets.all { set -> set.originStartSetNo == null } })
            assertEquals(listOf(1, 2), started.performedExercises.map { it.originStartOrder })
            assertEquals(listOf(1, 2), started.performedExercises[0].sets.map { it.originStartSetNo })
            assertTrue(started.performedExercises.flatMap { it.sets }.all { it.status == SetStatus.PENDING })
            assertEquals(
                started.startExercises.map {
                    it.sets.map { set ->
                        set.target
                    }
                },
                started.performedExercises.map { it.sets.map { set -> set.target } },
            )
        }

    /** 플랜 S15P31E101-119 T10. 지난 일정을 늦게 시작해도 출처의 예정일은 원래 날짜이고 시작 구성은 루틴 사본과 같다(D04·D50) */
    @Test
    fun startFromScheduleKeepsSource() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(5, 1, LocalDate.of(2026, 10, 26), false)))
            viewModel(sessions, routines = listOf(upperA), scheduleId = 5, schedules = schedules)
            advanceUntilIdle()

            val started = sessions.started.single()
            assertEquals(SessionSource(1, "상체 A", 5, LocalDate.of(2026, 10, 26)), started.source)
            assertEquals(now, started.startedAt)
            assertEquals(listOf("바벨 벤치프레스", "플랭크"), started.startExercises.map { it.exerciseName })
            assertEquals(SetValues(weightKg = BigDecimal("60"), reps = 8), started.startExercises[0].sets[1].target)
        }

    /** T11. 서버가 완료를 알거나 이 폰에 그 일정의 종료 기록이 있으면 시작하지 않는다(D48) */
    @Test
    fun startFromCompletedScheduleRefused() =
        runTest {
            val serverDone = FakeWorkoutSessionRepository()
            val serverSchedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(5, 1, LocalDate.of(2026, 10, 28), true)))
            val vm1 = viewModel(serverDone, routines = listOf(upperA), scheduleId = 5, schedules = serverSchedules)

            val localDone = FakeWorkoutSessionRepository()
            localDone.finishedScheduleSessions =
                listOf(
                    sessionWithBench(clientId = "done")
                        .copy(source = SessionSource(1, "상체 A", 6, LocalDate.of(2026, 10, 27)), state = WorkoutSessionState.PENDING_UPLOAD),
                )
            val localSchedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(6, 1, LocalDate.of(2026, 10, 27), false)))
            val vm2 = viewModel(localDone, routines = listOf(upperA), scheduleId = 6, schedules = localSchedules)
            advanceUntilIdle()

            assertTrue(serverDone.started.isEmpty())
            assertTrue(localDone.started.isEmpty())
            assertEquals(WorkoutSessionNotice.SCHEDULE_COMPLETED, vm1.uiState.value.notice)
            assertEquals(WorkoutSessionNotice.SCHEDULE_COMPLETED, vm2.uiState.value.notice)
            assertNull(vm1.uiState.value.session)
        }

    /** T12. 시작 뒤 루틴 사본이 바뀌고 일정 사본이 지워져도 진행 중 세션의 시작 구성과 출처는 그대로다(D50) */
    @Test
    fun startFromScheduleAfterRoutineChange() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val routines = FakeRoutineRepository(mutableListOf(upperA))
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(5, 1, LocalDate.of(2026, 10, 28), false)))
            viewModel(sessions, scheduleId = 5, schedules = schedules, routineRepository = routines)
            advanceUntilIdle()
            val started = sessions.started.single()

            routines.routines = mutableListOf(upperA.copy(name = "상체 B", exercises = upperA.exercises.take(1)))
            schedules.schedules.clear()
            val reopened = viewModel(sessions, resume = true, scheduleId = 5, schedules = schedules, routineRepository = routines)
            advanceUntilIdle()

            val active = reopened.uiState.value.session!!
            assertEquals(started.startExercises, active.startExercises)
            assertEquals(SessionSource(1, "상체 A", 5, LocalDate.of(2026, 10, 28)), active.source)
            assertEquals(1, sessions.started.size)
        }

    /** T13. 사본에 없는 일정, 루틴이 없는 일정은 시작하지 않고 이유를 보인다 */
    @Test
    fun startFromMissingSchedule() =
        runTest {
            val noSchedule = FakeWorkoutSessionRepository()
            val vm1 = viewModel(noSchedule, routines = listOf(upperA), scheduleId = 9)

            val noRoutine = FakeWorkoutSessionRepository()
            val deletedRoutine = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(5, 2, LocalDate.of(2026, 10, 28), false)))
            val vm2 = viewModel(noRoutine, routines = listOf(upperA), scheduleId = 5, schedules = deletedRoutine)
            advanceUntilIdle()

            assertTrue(noSchedule.started.isEmpty() && noRoutine.started.isEmpty())
            assertEquals(WorkoutSessionNotice.SCHEDULE_GONE, vm1.uiState.value.notice)
            assertEquals(WorkoutSessionNotice.ROUTINE_GONE, vm2.uiState.value.notice)
        }

    @Test
    fun startFree_emptySession() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions)
            advanceUntilIdle()

            val started = sessions.started.single()
            assertNull(started.source)
            assertTrue(started.startExercises.isEmpty() && started.performedExercises.isEmpty())
            assertEquals(started, vm.uiState.value.session)
        }

    @Test
    fun activeSession_resumedWithoutNewStart() =
        runTest {
            val active = sessionWithBench()
            val sessions = FakeWorkoutSessionRepository(active = active)
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            assertTrue(sessions.started.isEmpty())
            assertEquals(active, vm.uiState.value.session)
            assertEquals(WorkoutSessionNotice.ALREADY_IN_PROGRESS, vm.uiState.value.notice)
        }

    @Test
    fun startRejected_fallsBackToActiveOrNotice() =
        runTest {
            val other = sessionWithBench(clientId = "other")
            val raced = FakeWorkoutSessionRepository(startResult = false).apply { activeAfterRejectedStart = other }
            val shown = viewModel(raced)
            val loggedOut = FakeWorkoutSessionRepository(startResult = false)
            val failed = viewModel(loggedOut)
            advanceUntilIdle()

            assertEquals(other, shown.uiState.value.session)
            assertEquals(WorkoutSessionNotice.ALREADY_IN_PROGRESS, shown.uiState.value.notice)
            assertNull(failed.uiState.value.session)
            assertEquals(WorkoutSessionNotice.START_FAILED, failed.uiState.value.notice)
        }

    @Test
    fun deletedRoutineOrMissingExercise_doesNotStart() =
        runTest {
            val gone = FakeWorkoutSessionRepository()
            val goneVm = viewModel(gone, routines = listOf(upperA), routineId = 99)
            val missing = FakeWorkoutSessionRepository()
            val missingVm =
                viewModel(
                    missing,
                    routines = listOf(upperA),
                    routineId = 1,
                    catalogRepository = FakeExerciseCatalogRepository(exercises = listOf(bench)),
                )
            advanceUntilIdle()

            assertTrue(gone.started.isEmpty() && missing.started.isEmpty())
            assertEquals(WorkoutSessionNotice.ROUTINE_GONE, goneVm.uiState.value.notice)
            assertEquals(WorkoutSessionNotice.EXERCISE_UNAVAILABLE, missingVm.uiState.value.notice)
        }

    /** 플랜 S15P31E101-642 T2·T3. 휠로 고른 값은 입력에만 남아 저장하지 않고, 무게 휠 폭은 고른 값으로 바뀌어 SavedStateHandle에 남는다 */
    @Test
    fun wheelInputAndWeightStep_notPersistedAndStepRestored() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val handle = handle(1, resume = false)
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1, savedStateHandle = handle)
            advanceUntilIdle()
            assertEquals(BigDecimal("2.5"), vm.uiState.value.weightStep)

            vm.onInputChanged(InputField.WEIGHT, "62.5")
            vm.onInputChanged(InputField.REPS, "9")
            vm.onWeightStep(BigDecimal("1.25"))
            vm.onWeightStep(BigDecimal("3"))
            advanceUntilIdle()

            assertEquals(SetInput(weightKg = "62.5", reps = "9"), vm.uiState.value.input)
            assertEquals(BigDecimal("1.25"), vm.uiState.value.weightStep)
            assertTrue(sessions.updates.isEmpty())

            // 구성 변경·프로세스 재생성 뒤에도 같은 SavedStateHandle로 폭을 되살린다
            val restored = viewModel(sessions, routines = listOf(upperA), routineId = 1, savedStateHandle = handle)
            advanceUntilIdle()
            assertEquals(BigDecimal("1.25"), restored.uiState.value.weightStep)
        }

    @Test
    fun directInput_outOfRangeBlocksCompletion() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()
            val before = vm.uiState.value.session

            listOf("12.345", "-1", "1000.01", "abc").forEach { weight ->
                vm.onInputChanged(InputField.WEIGHT, weight)
                assertTrue(weight, vm.uiState.value.error(InputField.WEIGHT))
                vm.onCompleteSet(SessionPosition(1, 1))
            }
            vm.onInputChanged(InputField.WEIGHT, "62.25")
            vm.onInputChanged(InputField.REPS, "0")
            assertFalse(vm.uiState.value.error(InputField.WEIGHT))
            assertTrue(vm.uiState.value.error(InputField.REPS))
            vm.onCompleteSet(SessionPosition(1, 1))
            vm.onInputChanged(InputField.REPS, "999")
            assertFalse(vm.uiState.value.error(InputField.REPS))
            advanceUntilIdle()
            assertEquals(before, vm.uiState.value.session)
            assertTrue(sessions.updates.isEmpty())

            vm.onSetSelected(SessionPosition(2, 1))
            vm.onInputChanged(InputField.DURATION, "86401")
            assertTrue(vm.uiState.value.error(InputField.DURATION))
            vm.onInputChanged(InputField.DURATION, "86400")
            assertFalse(vm.uiState.value.error(InputField.DURATION))
        }

    @Test
    fun completeSet_recordsActualByRecordTypeAndAdvances() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            vm.onInputChanged(InputField.WEIGHT, "62.5")
            vm.onInputChanged(InputField.REPS, "7")
            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()

            val session = vm.uiState.value.session!!
            val done = session.setAt(SessionPosition(1, 1))!!
            assertEquals(SetValues(weightKg = BigDecimal("62.5"), reps = 7), done.actual)
            assertEquals(SetStatus.COMPLETED, done.status)
            assertEquals(now, done.completedAt)
            // 바꾼 무게로 끝내면 목표 무게가 같은 남은 세트의 이번 운동 목표도 그 무게가 된다(S15P31E101-676, D36 변경). 횟수는 그대로다
            assertEquals(SetValues(weightKg = BigDecimal("62.5"), reps = 8), session.setAt(SessionPosition(1, 2))!!.target)
            assertEquals(SessionPosition(1, 2), session.position)
            // 목표 무게가 같은 다음 세트는 방금 끝낸 무게를 이어받는다(S15P31E101-676 결정 1)
            assertEquals("62.5", vm.uiState.value.input.weightKg)
            assertEquals(1, sessions.updates.size)

            vm.onCompleteSet(SessionPosition(1, 2))
            vm.onInputChanged(InputField.DURATION, "45")
            vm.onCompleteSet(SessionPosition(2, 1))
            advanceUntilIdle()

            assertEquals(
                SetValues(durationSeconds = 45),
                vm.uiState.value.session!!
                    .setAt(SessionPosition(2, 1))!!
                    .actual,
            )
            assertEquals(3, sessions.updates.size)
        }

    @Test
    fun completeSameSetTwice_isIgnored() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            vm.onCompleteSet(SessionPosition(1, 1))
            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()

            assertEquals(
                SetStatus.PENDING,
                vm.uiState.value.session!!
                    .setAt(SessionPosition(1, 2))!!
                    .status,
            )
            assertEquals(1, sessions.updates.size)
        }

    @Test
    fun rest_defaultExtendSkipAndZero() =
        runTest {
            val routine =
                Routine(
                    3,
                    "휴식",
                    listOf(
                        RoutineExercise(
                            1,
                            42,
                            1,
                            90,
                            RecordType.WEIGHT_REPS,
                            WeightType.EXTERNAL,
                            listOf(weightTarget(1, "60", 8), weightTarget(2, "60", 8)),
                        ),
                        RoutineExercise(
                            2,
                            9,
                            2,
                            0,
                            RecordType.REPS,
                            WeightType.NONE,
                            listOf(SetTarget(1, null, 15, null), SetTarget(2, null, 15, null)),
                        ),
                        RoutineExercise(
                            3,
                            7,
                            3,
                            3590,
                            RecordType.DURATION,
                            WeightType.NONE,
                            listOf(SetTarget(1, null, null, 30), SetTarget(2, null, null, 30)),
                        ),
                    ),
                )
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(routine), routineId = 3)
            advanceUntilIdle()

            vm.onCompleteSet(SessionPosition(1, 1))
            assertEquals(
                SessionRest(now.plusSeconds(90), 1, 1),
                vm.uiState.value.session!!
                    .rest,
            )
            vm.onRestExtend()
            assertEquals(
                now.plusSeconds(120),
                vm.uiState.value.session!!
                    .rest!!
                    .endsAt,
            )
            vm.onRestSkip()
            assertNull(
                vm.uiState.value.session!!
                    .rest,
            )

            vm.onSetSelected(SessionPosition(2, 1))
            vm.onCompleteSet(SessionPosition(2, 1))
            assertNull(
                vm.uiState.value.session!!
                    .rest,
            )

            vm.onSetSelected(SessionPosition(3, 1))
            vm.onCompleteSet(SessionPosition(3, 1))
            assertEquals(
                now.plusSeconds(3590),
                vm.uiState.value.session!!
                    .rest!!
                    .endsAt,
            )
            vm.onRestExtend()
            assertEquals(
                now.plusSeconds(3600),
                vm.uiState.value.session!!
                    .rest!!
                    .endsAt,
            )
            advanceUntilIdle()

            // 완료 3, 연장 2, 건너뛰기 1, 위치 이동 2
            assertEquals(8, sessions.updates.size)
        }

    @Test
    fun lastPlannedSet_doesNotStartRest() =
        runTest {
            val routine =
                Routine(
                    4,
                    "한 세트",
                    listOf(RoutineExercise(1, 9, 1, 60, RecordType.REPS, WeightType.NONE, listOf(SetTarget(1, null, 15, null)))),
                )
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(routine), routineId = 4)
            advanceUntilIdle()

            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()

            val state = vm.uiState.value
            assertNull(state.session!!.rest)
            assertNull(state.position)
            assertEquals(sessions.active, state.session)
        }

    @Test
    fun uncomplete_restoresPendingAndCancelsItsRest() =
        runTest {
            val routine =
                Routine(
                    5,
                    "세 세트",
                    listOf(
                        RoutineExercise(
                            1,
                            42,
                            1,
                            120,
                            RecordType.WEIGHT_REPS,
                            WeightType.EXTERNAL,
                            listOf(weightTarget(1, "60", 8), weightTarget(2, "60", 8), weightTarget(3, "60", 6)),
                        ),
                    ),
                )
            val a = viewModel(FakeWorkoutSessionRepository(), routines = listOf(routine), routineId = 5)
            val b = viewModel(FakeWorkoutSessionRepository(), routines = listOf(routine), routineId = 5)
            advanceUntilIdle()
            listOf(a, b).forEach { vm ->
                vm.onCompleteSet(SessionPosition(1, 1))
                vm.onInputChanged(InputField.WEIGHT, "57.5")
                vm.onInputChanged(InputField.REPS, "6")
                vm.onCompleteSet(SessionPosition(1, 2))
                assertEquals(
                    SessionRest(now.plusSeconds(120), 1, 2),
                    vm.uiState.value.session!!
                        .rest,
                )
            }

            a.onUncomplete(SessionPosition(1, 2))
            val reverted =
                a.uiState.value.session!!
                    .setAt(SessionPosition(1, 2))!!
            assertEquals(SetStatus.PENDING, reverted.status)
            assertNull(reverted.actual)
            assertNull(reverted.completedAt)
            assertEquals(SetInput("57.5", "6", ""), a.uiState.value.input)
            assertNull(
                a.uiState.value.session!!
                    .rest,
            )
            assertEquals(
                SetStatus.COMPLETED,
                a.uiState.value.session!!
                    .setAt(SessionPosition(1, 1))!!
                    .status,
            )

            b.onUncomplete(SessionPosition(1, 1))
            val session = b.uiState.value.session!!
            assertEquals(SetStatus.PENDING, session.setAt(SessionPosition(1, 1))!!.status)
            assertEquals(SetStatus.COMPLETED, session.setAt(SessionPosition(1, 2))!!.status)
            assertEquals(SessionRest(now.plusSeconds(120), 1, 2), session.rest)
        }

    @Test
    fun restore_endedRestShownAsOverAndProgressKept() =
        runTest {
            val ended = sessionWithBench(rest = SessionRest(now.minusSeconds(1), 1, 1))
            val running = sessionWithBench(rest = SessionRest(now.plusSeconds(1), 1, 1))
            val endedRepo = FakeWorkoutSessionRepository(active = ended)
            val runningRepo = FakeWorkoutSessionRepository(active = running)
            val endedVm = viewModel(endedRepo, resume = true)
            val runningVm = viewModel(runningRepo, resume = true)
            advanceUntilIdle()

            val restored = endedVm.uiState.value.session!!
            assertNull(restored.rest)
            assertEquals(SessionPosition(1, 2), restored.position)
            assertEquals(SetStatus.COMPLETED, restored.setAt(SessionPosition(1, 1))!!.status)
            assertEquals(
                running.rest,
                runningVm.uiState.value.session!!
                    .rest,
            )
            assertNull(endedVm.uiState.value.notice)
            assertEquals(now.minusSeconds(1), endedVm.uiState.value.restEnded)
            assertNull(runningVm.uiState.value.restEnded)
            assertTrue(endedRepo.started.isEmpty() && endedRepo.updates.isEmpty())
            assertTrue(runningRepo.started.isEmpty() && runningRepo.updates.isEmpty())
        }

    @Test
    fun recreatedAfterOwnStart_resumesWithoutNotice() =
        // 리뷰 F2: 이 화면이 시작한 세션은 프로세스 재생성 뒤 같은 SavedStateHandle로 다시 열어도 중복 시작 안내 없이 이어 한다
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val saved = handle(routineId = 1, resume = false)
            viewModel(sessions, routines = listOf(upperA), routineId = 1, savedStateHandle = saved)
            advanceUntilIdle()

            val recreated = viewModel(sessions, routines = listOf(upperA), routineId = 1, savedStateHandle = saved)
            advanceUntilIdle()

            assertEquals(1, sessions.started.size)
            assertEquals(sessions.started.single(), recreated.uiState.value.session)
            assertNull(recreated.uiState.value.notice)
        }

    @Test
    fun restFinishedInForeground_showsOverAndSavesClearedRest() =
        // 리뷰 F3: 화면이 앞에 있는 동안 휴식이 끝나면 끝 안내를 보인다. 다음 상태 변경 때 안내가 사라진다.
        // 끝난 휴식을 지운 세션은 저장한다. 다시 열 때 떠나 있던 사이 끝난 휴식으로 보지 않게 하기 위해서다
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()
            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()

            vm.onRestFinished()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.restOver)
            assertNull(
                vm.uiState.value.session!!
                    .rest,
            )
            assertEquals(2, sessions.updates.size)
            assertNull(sessions.updates.last().rest)

            vm.onCompleteSet(SessionPosition(1, 2))
            assertFalse(vm.uiState.value.restOver)
        }

    @Test
    fun resumeWithoutActive_showsNotice() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            assertEquals(WorkoutSessionNotice.NO_ACTIVE, vm.uiState.value.notice)
            assertTrue(sessions.started.isEmpty())
        }

    @Test
    fun addExerciseAndSet_appendToPerformedOnly() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions)
            advanceUntilIdle()

            vm.onExerciseSelected(7)
            advanceUntilIdle()
            vm.onAddSet(1)
            advanceUntilIdle()

            val session = vm.uiState.value.session!!
            val added = session.performedExercises.single()
            assertEquals(1, added.sortOrder)
            assertNull(added.originStartOrder)
            assertEquals("플랭크", added.exerciseName)
            assertEquals(90, added.restSeconds)
            assertEquals(listOf(SetValues(durationSeconds = 30), SetValues(durationSeconds = 30)), added.sets.map { it.target })
            assertEquals(SessionPosition(1, 1), session.position)
            assertTrue(session.startExercises.isEmpty())
            assertEquals(2, sessions.updates.size)
        }

    @Test
    fun saveFailure_showsRetryAndRewritesLatest() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()
            sessions.updateError = IOException("disk")

            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.saveFailed)

            sessions.updateError = null
            vm.onRetrySave()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.saveFailed)
            assertEquals(vm.uiState.value.session, sessions.updates.last())
        }

    /** 플랜 S15P31E101-365 T5·T11. 홈·일정의 끝내기는 연 직후 종료 시트를 띄우고, 확정하면 완료 화면 신호를 낸다 */
    @Test
    fun finishAction_withCompletedSet_opensFinishSheet() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench())
            val vm = viewModel(sessions, savedStateHandle = actionHandle(WorkoutSessionNavigation.ACTION_FINISH))
            advanceUntilIdle()

            assertTrue(sessions.started.isEmpty())
            assertNotNull(vm.uiState.value.finishSheet)
            assertNull(vm.uiState.value.cancelDialog)
            assertNull(vm.uiState.value.notice)

            vm.onFinishConfirm()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.exited)
            assertEquals("active", vm.uiState.value.finishedClientId)
        }

    /** 플랜 S15P31E101-365 T6·T8. 완료 세트가 없으면 끝내기는 W30, 취소는 버릴 기록이 없다는 확인이다(Q-WORKOUT-13) */
    @Test
    fun actions_withoutCompletedSet_openEmptyDialog() =
        runTest {
            val empty =
                sessionWithBench().let { session ->
                    session.copy(
                        performedExercises =
                            session.performedExercises.map { exercise ->
                                exercise.copy(
                                    sets = exercise.sets.map { it.copy(actual = null, status = SetStatus.PENDING, completedAt = null) },
                                )
                            },
                    )
                }
            val finishVm =
                viewModel(
                    FakeWorkoutSessionRepository(active = empty),
                    savedStateHandle = actionHandle(WorkoutSessionNavigation.ACTION_FINISH),
                )
            val cancelVm =
                viewModel(
                    FakeWorkoutSessionRepository(active = empty),
                    savedStateHandle = actionHandle(WorkoutSessionNavigation.ACTION_CANCEL),
                )
            advanceUntilIdle()

            assertEquals(CancelDialog.EMPTY, finishVm.uiState.value.cancelDialog)
            assertNull(finishVm.uiState.value.finishSheet)
            assertEquals(CancelDialog.EMPTY_CANCEL, cancelVm.uiState.value.cancelDialog)
        }

    /** 플랜 S15P31E101-365 T7. 완료 세트가 있는 취소는 폐기 확인이고, 확정하면 지우고 운동 홈으로 나간다(D41) */
    @Test
    fun cancelAction_withCompletedSet_opensDiscardDialog() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench())
            val vm = viewModel(sessions, savedStateHandle = actionHandle(WorkoutSessionNavigation.ACTION_CANCEL))
            advanceUntilIdle()

            assertEquals(CancelDialog.DISCARD, vm.uiState.value.cancelDialog)

            vm.onCancelConfirm()
            advanceUntilIdle()

            assertEquals(listOf("active"), sessions.cancelled)
            assertTrue(vm.uiState.value.exited)
            assertNull(vm.uiState.value.finishedClientId)
        }

    /** 플랜 S15P31E101-365 T9. 그 사이 진행 중 세션이 없어졌으면 안내만 보이고 새로 시작하지 않는다 */
    @Test
    fun action_withoutActiveSession_showsNoActive() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, savedStateHandle = actionHandle(WorkoutSessionNavigation.ACTION_FINISH))
            advanceUntilIdle()

            assertTrue(sessions.started.isEmpty())
            assertEquals(WorkoutSessionNotice.NO_ACTIVE, vm.uiState.value.notice)
            assertNull(vm.uiState.value.finishSheet)
            assertNull(vm.uiState.value.cancelDialog)
        }

    /** S15P31E101-365 리뷰 F1. 홈에서 A를 골랐는데 운동 화면이 B를 열면 확인을 띄우지 않고 안내만 보이며 B를 지우지 않는다 */
    @Test
    fun action_forOtherSession_showsNoticeWithoutDialog() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(clientId = "B"))
            val vm = viewModel(sessions, savedStateHandle = actionHandle(WorkoutSessionNavigation.ACTION_CANCEL, sessionId = "A"))
            advanceUntilIdle()
            vm.onCancelConfirm()
            advanceUntilIdle()

            assertEquals(
                "B",
                vm.uiState.value.session
                    ?.clientId,
            )
            assertEquals(WorkoutSessionNotice.SESSION_CHANGED, vm.uiState.value.notice)
            assertNull(vm.uiState.value.cancelDialog)
            assertNull(vm.uiState.value.finishSheet)
            assertTrue(sessions.cancelled.isEmpty())
            assertFalse(vm.uiState.value.exited)
        }

    @Test
    fun finish_savesLatestThenFinishesAndRequestsUploadOnce() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(), calls = calls)
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            sessions.updateError = IOException("disk")
            vm.onRemoveSet(SessionPosition(1, 2))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.saveFailed)
            sessions.updateError = null

            vm.onFinishRequest()

            vm.onEndTimeSelected(now.minusSeconds(60))
            vm.onFinishConfirm()
            vm.onFinishConfirm()
            advanceUntilIdle()

            assertEquals(listOf("updateActive", "finish", "requestUpload"), calls)
            assertEquals(
                SetStatus.SKIPPED,
                sessions.updates
                    .single()
                    .setAt(SessionPosition(1, 2))
                    ?.status,
            )
            assertEquals(listOf("active" to now.minusSeconds(60)), sessions.finished)
            assertEquals(1, uploads.count)
            assertTrue(vm.uiState.value.exited)
            assertNull(vm.uiState.value.finishSheet)
        }

    @Test
    fun finish_failure_doesNotRequestUpload() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(), finishError = IOException("disk"))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()

            vm.onFinishConfirm()
            advanceUntilIdle()

            assertEquals(0, uploads.count)
            assertFalse(vm.uiState.value.exited)
            assertFalse(vm.uiState.value.busy)
            assertTrue(
                vm.uiState.value.finishSheet!!
                    .failed,
            )
        }

    @Test
    fun finish_saveFailureBeforeFinish_stopsEverything() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(), calls = calls)
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()

            sessions.updateError = IOException("disk")
            vm.onFinishConfirm()
            advanceUntilIdle()

            assertTrue(calls.isEmpty())
            assertTrue(sessions.finished.isEmpty())
            assertEquals(0, uploads.count)
            assertFalse(vm.uiState.value.exited)
            assertTrue(
                vm.uiState.value.finishSheet!!
                    .failed,
            )
        }

    @Test
    fun endTime_cannotChangeWhileFinishing() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench())
            sessions.finishGate = gate
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()

            vm.onFinishConfirm()
            runCurrent()
            assertTrue(vm.uiState.value.busy)
            vm.onEndTimeSelected(now.minusSeconds(60))
            assertEquals(
                now,
                vm.uiState.value.finishSheet
                    ?.endedAt,
            )

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("active" to now), sessions.finished)
        }

    @Test
    fun dismissWhileFinishing_keepsSheetForFailure() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(), finishError = IOException("disk"))
            sessions.finishGate = gate
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()
            vm.onEndTimePicker(true)
            vm.onFinishConfirm()
            runCurrent()
            assertFalse(
                vm.uiState.value.finishSheet!!
                    .endTimePicker,
            )
            vm.onFinishDismiss()
            vm.onEndTimePicker(true)
            assertNotNull(vm.uiState.value.finishSheet)
            assertFalse(
                vm.uiState.value.finishSheet!!
                    .endTimePicker,
            )

            gate.complete(Unit)
            advanceUntilIdle()
            val sheet = vm.uiState.value.finishSheet!!
            assertTrue(sheet.failed)
            assertFalse(vm.uiState.value.busy)
            assertEquals(0, uploads.count)

            vm.onFinishDismiss()
            assertNull(vm.uiState.value.finishSheet)
        }

    /** W32. 휠로 고른 시각은 범위 밖이어도 그대로 두어 창이 이유를 적는다. 확정은 범위를 다시 보고 거절한다 */
    @Test
    fun endTimeSelected_keepsChoiceAndConfirmChecksRange() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(completedAt = now.minusSeconds(180)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()

            assertEquals(FinishSheet(openedAt = now, endedAt = now), vm.uiState.value.finishSheet)
            vm.onEndTimeSelected(now.minusSeconds(240))
            assertEquals(
                now.minusSeconds(240),
                vm.uiState.value.finishSheet
                    ?.endedAt,
            )
            vm.onFinishConfirm()
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.finishSheet!!
                    .invalid,
            )
            assertTrue(sessions.finished.isEmpty())

            vm.onEndTimeSelected(now.minusSeconds(180))
            assertFalse(
                vm.uiState.value.finishSheet!!
                    .invalid,
            )
            vm.onFinishConfirm()
            advanceUntilIdle()
            assertEquals(listOf("active" to now.minusSeconds(180)), sessions.finished)
        }

    /** 플랜 S15P31E101-663 T3. 끝난 시각 창(W32)을 "끝내기" 없이 닫으면 휠로 고르던 시각을 버리고 연 때의 시각으로 돌아간다 */
    @Test
    fun endTimePickerDismiss_restoresPreviousEndTime() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(completedAt = now.minusSeconds(180)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            vm.onFinishRequest()

            vm.onEndTimePicker(true)
            vm.onEndTimeSelected(now.minusSeconds(240))
            vm.onEndTimePicker(false)

            assertEquals(FinishSheet(openedAt = now, endedAt = now), vm.uiState.value.finishSheet)
        }

    /** 플랜 S15P31E101-663 T4. 창의 "끝내기"로 확정한 시각은 그대로 저장한다 */
    @Test
    fun endTimePickerFinish_savesPickedEndTime() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(completedAt = now.minusSeconds(180)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            vm.onFinishRequest()

            vm.onEndTimePicker(true)
            vm.onEndTimeSelected(now.minusSeconds(120))
            vm.onFinishConfirm()
            vm.onEndTimePicker(false)
            advanceUntilIdle()

            assertEquals(listOf("active" to now.minusSeconds(120)), sessions.finished)
        }

    @Test
    fun finishWithoutCompleted_opensEmptyCancel() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithoutCompleted())
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()

            assertEquals(CancelDialog.EMPTY, vm.uiState.value.cancelDialog)
            assertNull(vm.uiState.value.finishSheet)
            vm.onFinishConfirm()
            advanceUntilIdle()
            assertTrue(sessions.finished.isEmpty())
        }

    /** 플랜 S15P31E101-102 T8: 종료 성공은 완료 화면으로 갈 세션 ID를 남긴다 */
    @Test
    fun finish_leavesFinishedClientId() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()), resume = true)
            advanceUntilIdle()
            vm.onFinishRequest()
            vm.onEndTimeSelected(now.minusSeconds(60))
            vm.onFinishConfirm()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.exited)
            assertEquals("active", vm.uiState.value.finishedClientId)
        }

    /** 플랜 S15P31E101-102 T9: 빈 기록 취소와 폐기는 세션 ID를 남기지 않아 운동 홈으로 간다 */
    @Test
    fun cancelAndDiscard_leaveNoFinishedClientId() =
        runTest {
            val emptyVm = viewModel(FakeWorkoutSessionRepository(active = sessionWithoutCompleted()), resume = true)
            advanceUntilIdle()
            emptyVm.onFinishRequest()
            emptyVm.onCancelConfirm()
            advanceUntilIdle()
            assertTrue(emptyVm.uiState.value.exited)
            assertNull(emptyVm.uiState.value.finishedClientId)

            val doneVm = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()), resume = true)
            advanceUntilIdle()
            doneVm.onFinishRequest()
            doneVm.onDiscardRequest()
            doneVm.onCancelConfirm()
            advanceUntilIdle()
            assertTrue(doneVm.uiState.value.exited)
            assertNull(doneVm.uiState.value.finishedClientId)
        }

    @Test
    fun cancel_emptyAndDiscardAreDistinct() =
        runTest {
            val empty = FakeWorkoutSessionRepository(active = sessionWithoutCompleted())
            val emptyVm = viewModel(empty, resume = true)
            advanceUntilIdle()
            emptyVm.onFinishRequest()
            emptyVm.onCancelConfirm()
            advanceUntilIdle()
            assertEquals(listOf("active"), empty.cancelled)
            assertTrue(emptyVm.uiState.value.exited)

            val done = FakeWorkoutSessionRepository(active = sessionWithBench())
            val doneVm = viewModel(done, resume = true)
            advanceUntilIdle()
            doneVm.onCompleteSet(SessionPosition(1, 2))
            doneVm.onFinishRequest()
            doneVm.onDiscardRequest()
            assertEquals(CancelDialog.DISCARD, doneVm.uiState.value.cancelDialog)
            assertNull(doneVm.uiState.value.finishSheet)
            doneVm.onCancelConfirm()
            advanceUntilIdle()
            assertEquals(listOf("active"), done.cancelled)
            assertTrue(done.finished.isEmpty() && empty.finished.isEmpty())
            assertEquals(0, uploads.count)
            assertTrue(doneVm.uiState.value.exited)

            val back = FakeWorkoutSessionRepository(active = sessionWithBench())
            val backVm = viewModel(back, resume = true)
            advanceUntilIdle()
            backVm.onFinishRequest()
            backVm.onDiscardRequest()
            backVm.onCancelDialogDismiss()
            advanceUntilIdle()
            assertNull(backVm.uiState.value.cancelDialog)
            assertTrue(back.cancelled.isEmpty())
            assertFalse(backVm.uiState.value.exited)
            assertEquals(sessionWithBench(), backVm.uiState.value.session)
        }

    @Test
    fun editActions_persistOncePerAction() =
        runTest {
            val plankExercise =
                SessionExercise(
                    2,
                    2,
                    7,
                    "플랭크",
                    RecordType.DURATION,
                    WeightType.NONE,
                    0,
                    false,
                    listOf(
                        SessionSet(1, 1, SetValues(durationSeconds = 30), null, SetStatus.PENDING, null),
                    ),
                )
            val active = sessionWithBench().let { it.copy(performedExercises = it.performedExercises + plankExercise) }
            val sessions = FakeWorkoutSessionRepository(active = active)
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onRemoveSet(SessionPosition(1, 2))
            assertEquals(
                SessionPosition(2, 1),
                vm.uiState.value.session
                    ?.position,
            )
            assertEquals(SetInput(durationSeconds = "30"), vm.uiState.value.input)
            // 다 끝난 벤치를 보며 세트를 더하면 새 세트가 지금 세트가 된다(S15P31E101-515)
            vm.onViewExercise(1)
            vm.onAddSet(1)
            vm.onSkipExercise(2)
            assertEquals(
                SessionPosition(1, 3),
                vm.uiState.value.session
                    ?.position,
            )
            vm.onUnskipExercise(2)
            advanceUntilIdle()

            assertEquals(4, sessions.updates.size)
            assertFalse(
                sessions.updates
                    .last()
                    .performedExercises[1]
                    .skipped,
            )
            assertEquals(SessionPosition(1, 3), sessions.updates.last().position)
        }

    /** 플랜 S15P31E101-326 T6. 지난 세션의 같은 순번(2세트) 실제값을 당시 종목과 함께 보인다 */
    @Test
    fun previous_showsSameSetNoActual() =
        runTest {
            val previous = previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED)
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench()).apply { this.previous = mapOf(42L to previous) }
            val vm = viewModel(sessions)
            advanceUntilIdle()

            assertEquals(PreviousRecord.Value(previous, values("57.5", 8)), vm.uiState.value.previousRecord)
            assertEquals(listOf(setOf(42L)), sessions.previousQueries)
        }

    /** T7. 같은 순번 세트가 없거나 건너뛰었으면 "해당 세트 기록 없음" */
    @Test
    fun previous_missingOrSkippedSetIsNoSet() =
        runTest {
            listOf(previousBench(SetStatus.COMPLETED), previousBench(SetStatus.COMPLETED, SetStatus.SKIPPED)).forEach { previous ->
                val sessions = FakeWorkoutSessionRepository(active = sessionWithBench()).apply { this.previous = mapOf(42L to previous) }
                val vm = viewModel(sessions)
                advanceUntilIdle()

                assertEquals(PreviousRecord.NoSet, vm.uiState.value.previousRecord)
            }
        }

    /** T8. 이력이 없으면 "첫 기록" */
    @Test
    fun previous_noHistoryIsFirst() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()))
            advanceUntilIdle()

            assertEquals(PreviousRecord.First, vm.uiState.value.previousRecord)
        }

    /** -379 T11. 서버까지 읽었으면 "지난 기록", 폰 기록만 썼으면 "지난 기록(이 폰 기준)"을 고를 상태다 */
    @Test
    fun previous_phoneOnlyFollowsServerChecked() =
        runTest {
            val checked = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()))
            advanceUntilIdle()
            assertFalse(checked.uiState.value.previousPhoneOnly)

            val phoneOnly = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()).apply { previousServerChecked = false })
            advanceUntilIdle()
            assertTrue(phoneOnly.uiState.value.previousPhoneOnly)
        }

    /** -379 리뷰 F2. 서버에서 읽은 종목과 폰 기록만 쓴 종목이 한 화면에 있으면 문구 출처를 종목마다 따른다 */
    @Test
    fun previous_phoneOnlyIsPerExercise() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench())
            val vm = viewModel(sessions)
            advanceUntilIdle()

            sessions.previousServerChecked = false
            vm.onExerciseSelected(7)
            advanceUntilIdle()

            assertEquals(setOf(7L), vm.uiState.value.previousPhoneOnlyIds)
            assertEquals(
                42L,
                vm.uiState.value.currentExercise
                    ?.exerciseId,
            )
            assertFalse(vm.uiState.value.previousPhoneOnly)
        }

    /** T9. 조회에 실패하면 줄을 숨기고 운동은 그대로 진행한다 */
    @Test
    fun previous_failureHidesRowAndKeepsProgress() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench()).apply { previousError = IOException() }
            val vm = viewModel(sessions)
            advanceUntilIdle()

            assertNull(vm.uiState.value.previousRecord)
            vm.onCompleteSet(SessionPosition(1, 2))
            advanceUntilIdle()
            assertEquals(
                SetStatus.COMPLETED,
                sessions.updates
                    .last()
                    .setAt(SessionPosition(1, 2))
                    ?.status,
            )
        }

    /** T10(S15P31E101-676 플랜 6장에서 기대값 변경). 이전 기록은 입력 처음 값을 채우고 목표는 그대로다 */
    @Test
    fun previous_fillsInputButKeepsTarget() =
        runTest {
            val active = sessionWithBench()
            val sessions =
                FakeWorkoutSessionRepository(active = active).apply {
                    previous =
                        mapOf(42L to previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED))
                }
            val vm = viewModel(sessions)
            advanceUntilIdle()

            assertEquals(SetInput(weightKg = "57.5", reps = "8"), vm.uiState.value.input)
            assertEquals(active, vm.uiState.value.session)
            assertTrue(sessions.updates.isEmpty())
        }

    /** T11. 진행 중에 더한 종목은 그 종목만 조회해 보인다 */
    @Test
    fun previous_loadedForAddedExercise() =
        runTest {
            val plankBefore =
                SessionExercise(
                    1,
                    null,
                    7,
                    "플랭크",
                    RecordType.DURATION,
                    WeightType.NONE,
                    60,
                    false,
                    listOf(
                        SessionSet(
                            1,
                            null,
                            SetValues(durationSeconds = 30),
                            SetValues(durationSeconds = 45),
                            SetStatus.COMPLETED,
                            now.minusSeconds(86_400),
                        ),
                    ),
                )
            val sessions = FakeWorkoutSessionRepository().apply { previous = mapOf(7L to plankBefore) }
            val vm = viewModel(sessions)
            advanceUntilIdle()

            vm.onExerciseSelected(7)
            advanceUntilIdle()

            assertEquals(listOf(setOf(7L)), sessions.previousQueries)
            assertEquals(PreviousRecord.Value(plankBefore, SetValues(durationSeconds = 45)), vm.uiState.value.previousRecord)
        }

    /** -326 리뷰 F2(2). 이전 세트마다 값이 다를 때 현재 세트를 옮기면 같은 순번의 값으로 바뀐다 */
    @Test
    fun previous_followsCurrentSetNo() =
        runTest {
            val base = sessionWithBench()
            val bench = base.performedExercises.single()
            val active =
                base.copy(
                    performedExercises =
                        listOf(
                            bench.copy(sets = bench.sets.map { it.copy(actual = null, status = SetStatus.PENDING, completedAt = null) }),
                        ),
                    position = SessionPosition(1, 1),
                )
            val before = previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED)
            val previous = before.copy(sets = listOf(before.sets[0].copy(actual = values("50", 10)), before.sets[1]))
            val sessions = FakeWorkoutSessionRepository(active = active).apply { this.previous = mapOf(42L to previous) }
            val vm = viewModel(sessions)
            advanceUntilIdle()

            assertEquals(PreviousRecord.Value(previous, values("50", 10)), vm.uiState.value.previousRecord)
            // 세트는 차례로 하므로 1세트를 끝내 2세트로 옮긴다(S15P31E101-740)
            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()
            assertEquals(PreviousRecord.Value(previous, values("57.5", 8)), vm.uiState.value.previousRecord)
        }

    /** -326 리뷰 F2(3). 응답 전에는 줄을 숨기고("첫 기록"을 잘못 보이지 않는다), 응답이 와도 사용자가 바꾼 입력은 그대로다 */
    @Test
    fun previous_hiddenWhilePendingAndKeepsInput() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val previous = previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED)
            val sessions =
                FakeWorkoutSessionRepository(active = sessionWithBench()).apply {
                    this.previous = mapOf(42L to previous)
                    previousGate = gate
                }
            val vm = viewModel(sessions)
            advanceUntilIdle()

            assertNull(vm.uiState.value.previousRecord)
            vm.onInputChanged(InputField.WEIGHT, "62.5")
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(PreviousRecord.Value(previous, values("57.5", 8)), vm.uiState.value.previousRecord)
            assertEquals(SetInput(weightKg = "62.5", reps = "8"), vm.uiState.value.input)
        }

    /** -326 리뷰 F2(4). 기존 조회가 끝난 뒤 종목을 더하면 새 ID만 조회하고 기존 결과는 남는다 */
    @Test
    fun previous_addedExerciseQueriesOnlyNewId() =
        runTest {
            val benchBefore = previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED)
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench()).apply { previous = mapOf(42L to benchBefore) }
            val vm = viewModel(sessions)
            advanceUntilIdle()

            vm.onExerciseSelected(7)
            advanceUntilIdle()

            assertEquals(listOf(setOf(42L), setOf(7L)), sessions.previousQueries)
            assertEquals(mapOf(42L to benchBefore, 7L to null), vm.uiState.value.previous)
            assertEquals(PreviousRecord.Value(benchBefore, values("57.5", 8)), vm.uiState.value.previousRecord)
        }

    /** 플랜 S15P31E101-327 T1·T2·T3. 세트 완료는 휴식 종료 시각으로 예약하고, +30초(W6′-1)는 다시 예약하며, 건너뛰기는 취소한다 */
    @Test
    fun restAlarm_completeExtendSkip() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(), routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()
            assertEquals(now.plusSeconds(120), alarms.calls.last())

            vm.onRestExtend()
            advanceUntilIdle()
            assertEquals(now.plusSeconds(150), alarms.calls.last())

            vm.onRestSkip()
            advanceUntilIdle()
            assertNull(alarms.calls.last())
        }

    /** 플랜 S15P31E101-327 T4. 휴식을 시작한 세트의 완료를 취소하면 휴식과 함께 예약도 취소한다(D39) */
    @Test
    fun restAlarm_uncompleteRestStartingSetCancels() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(), routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()
            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()

            vm.onUncomplete(SessionPosition(1, 1))
            advanceUntilIdle()

            assertNull(alarms.calls.last())
        }

    /** 플랜 S15P31E101-327 T5. 휴식을 시작하지 않은 세트의 완료 취소는 예약을 그대로 둔다 */
    @Test
    fun restAlarm_uncompleteOtherSetKeepsSchedule() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            vm.onAddSet(1)
            vm.onCompleteSet(SessionPosition(1, 2))
            advanceUntilIdle()
            assertEquals(
                SessionRest(now.plusSeconds(120), 1, 2),
                vm.uiState.value.session
                    ?.rest,
            )

            vm.onUncomplete(SessionPosition(1, 1))
            advanceUntilIdle()

            assertEquals(now.plusSeconds(120), alarms.calls.last())
        }

    /** 플랜 S15P31E101-327 T6. 남은 미완료 세트가 없으면 휴식이 없어 예약을 취소한다(D38) */
    @Test
    fun restAlarm_completeLastPendingSetCancels() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            assertEquals(now.plusSeconds(60), alarms.calls.last())

            vm.onCompleteSet(SessionPosition(1, 2))
            advanceUntilIdle()

            assertNull(alarms.calls.last())
        }

    /** 플랜 S15P31E101-327 T7. 종료가 저장되면 취소한다. 저장이 실패하면 세션이 남으므로 예약도 그대로다 */
    @Test
    fun restAlarm_finishCancelsOnlyWhenSaved() =
        runTest {
            val rest = SessionRest(now.plusSeconds(60), 1, 1)
            val failing = FakeWorkoutSessionRepository(active = sessionWithBench(rest = rest), finishError = IOException("disk"))
            val failingVm = viewModel(failing, resume = true)
            advanceUntilIdle()
            failingVm.onFinishRequest()
            failingVm.onFinishConfirm()
            advanceUntilIdle()
            assertEquals(now.plusSeconds(60), alarms.calls.last())

            val vm = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench(rest = rest)), resume = true)
            advanceUntilIdle()
            vm.onFinishRequest()
            vm.onFinishConfirm()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.exited)
            assertNull(alarms.calls.last())
        }

    /** 플랜 S15P31E101-327 T8. 기록을 버리면(D41) 취소한다 */
    @Test
    fun restAlarm_discardCancels() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()

            vm.onDiscardRequest()
            vm.onCancelConfirm()
            advanceUntilIdle()

            assertEquals(listOf("active"), sessions.cancelled)
            assertNull(alarms.calls.last())
        }

    /** 플랜 S15P31E101-327 T9. 다시 열면 남은 휴식을 저장된 종료 시각으로 예약하고, 이미 지난 휴식은 취소한다(REQ-WORKOUT-20) */
    @Test
    fun restAlarm_reopenSchedulesRemainingRest() =
        runTest {
            viewModel(FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(41), 1, 1))), resume = true)
            advanceUntilIdle()
            assertEquals(listOf(now.plusSeconds(41)), alarms.calls)

            viewModel(FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.minusSeconds(1), 1, 1))), resume = true)
            advanceUntilIdle()
            assertNull(alarms.calls.last())
        }

    /**
     * 리뷰 A(플랜 결정 5 수정). 휴식 저장이 실패하면 예약을 바꾸지 않아 Room에 남은 휴식의 예약이 유효하다.
     * 다시 시도로 저장되면 그때 화면의 휴식으로 예약한다
     */
    @Test
    fun restAlarm_saveFailureKeepsStoredSchedule() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            assertEquals(listOf(now.plusSeconds(60)), alarms.calls)

            sessions.updateError = IOException("disk")
            vm.onRestExtend()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.saveFailed)
            assertEquals(listOf(now.plusSeconds(60)), alarms.calls)

            sessions.updateError = null
            vm.onRetrySave()
            advanceUntilIdle()
            assertEquals(now.plusSeconds(90), alarms.calls.last())
        }

    /** 리뷰 C. 화면 복귀 때 권한 상태가 바뀌면 지금 예약을 다시 건다 */
    @Test
    fun restAlarm_permissionChangeRefreshes() =
        runTest {
            val vm =
                viewModel(
                    FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1))),
                    resume = true,
                )
            advanceUntilIdle()

            vm.onAlertPermissionChanged()

            assertEquals(1, alarms.refreshes)
        }

    /** 플랜 S15P31E101-642 T1. 세트 완료는 한 번의 호출로 저장되고 남은 세트가 있으면 휴식이 바로 시작된다 */
    @Test
    fun completeSet_oneCallStartsRest() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            vm.onCompleteSet(SessionPosition(1, 1))
            advanceUntilIdle()

            val session = vm.uiState.value.session!!
            assertEquals(SetStatus.COMPLETED, session.setAt(SessionPosition(1, 1))!!.status)
            assertEquals(SessionRest(now.plusSeconds(120), 1, 1), session.rest)
            assertEquals(1, sessions.updates.size)
            assertEquals(now.plusSeconds(120), alarms.calls.last())
        }

    /** 플랜 S15P31E101-642 T7. 종목의 마지막 세트를 마치면 다음 종목으로 넘어가며 알림을 한 번 남긴다. 운동의 마지막 세트는 알리지 않는다 */
    @Test
    fun lastSetOfExercise_announcesAndMovesToNextExercise() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(), routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            vm.onCompleteSet(SessionPosition(1, 1))
            assertNull(vm.uiState.value.exerciseDone)
            vm.onCompleteSet(SessionPosition(1, 2))

            val state = vm.uiState.value
            assertEquals(SessionPosition(2, 1), state.position)
            assertEquals("플랭크", state.displayedExercise?.exerciseName)
            assertEquals("바벨 벤치프레스", state.exerciseDone?.exerciseName)
            assertEquals(2, state.exerciseDone?.completedSets)
            vm.onExerciseDoneShown()
            assertNull(vm.uiState.value.exerciseDone)

            vm.onCompleteSet(SessionPosition(2, 1))
            assertNull(vm.uiState.value.exerciseDone)
            assertNull(vm.uiState.value.position)
        }

    /**
     * 플랜 S15P31E101-642 T5(S15P31E101-515). 지금 종목에 세트를 더하면 지금 세트는 그대로이고 완료는 그 종목의 세트에 간다.
     * 다른 종목을 보며 세트를 더하면 새 세트가 지금 세트가 되어, 하단 완료가 보이지 않는 종목의 세트를 완료하지 않는다
     */
    @Test
    fun addSet_keepsOrMovesCurrentSetToShownExercise() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()
            vm.onCompleteSet(SessionPosition(1, 1))

            vm.onAddSet(1)
            assertEquals(SessionPosition(1, 2), vm.uiState.value.position)
            assertEquals(SessionPosition(1, 3), vm.uiState.value.addedSet)
            vm.onCompleteSet(vm.uiState.value.position!!)
            val afterSecond = vm.uiState.value.session!!
            assertEquals(SetStatus.COMPLETED, afterSecond.setAt(SessionPosition(1, 2))!!.status)
            assertEquals(SetStatus.PENDING, afterSecond.setAt(SessionPosition(2, 1))!!.status)
            assertEquals(SessionPosition(1, 3), afterSecond.position)

            vm.onCompleteSet(SessionPosition(1, 3))
            assertEquals(SessionPosition(2, 1), vm.uiState.value.position)
            vm.onViewExercise(1)
            assertTrue(vm.uiState.value.viewingOther)
            assertEquals(
                1,
                vm.uiState.value.displayedExercise
                    ?.sortOrder,
            )
            vm.onAddSet(1)

            val state = vm.uiState.value
            assertFalse(state.viewingOther)
            assertEquals(SessionPosition(1, 4), state.position)
            vm.onCompleteSet(state.position!!)
            val done = vm.uiState.value.session!!
            assertEquals(SetStatus.COMPLETED, done.setAt(SessionPosition(1, 4))!!.status)
            assertEquals(SetStatus.PENDING, done.setAt(SessionPosition(2, 1))!!.status)
        }

    /** 플랜 S15P31E101-663 T1. 마지막 세트를 휠로 고르는 중에 세트를 더하면 저장된 목표가 아니라 보이는 값을 복사한다(W11) */
    @Test
    fun addSet_whileChoosingLastSet_copiesShownInput() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()), resume = true)
            advanceUntilIdle()
            vm.onInputChanged(InputField.WEIGHT, "70")

            vm.onAddSet(1)

            val session = vm.uiState.value.session!!
            assertEquals(values("70", 8), session.setAt(SessionPosition(1, 3))!!.target)
            assertEquals(values("60", 8), session.setAt(SessionPosition(1, 2))!!.target)
            assertEquals(SessionPosition(1, 2), vm.uiState.value.position)
            assertEquals("70", vm.uiState.value.input.weightKg)
        }

    /** 플랜 S15P31E101-663 T2. 보이는 값이 범위 밖이면 복사하지 않고 마지막 세트의 저장된 목표를 쓴다 */
    @Test
    fun addSet_withInvalidInput_copiesStoredTarget() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()), resume = true)
            advanceUntilIdle()
            vm.onInputChanged(InputField.WEIGHT, "5000")

            vm.onAddSet(1)

            assertEquals(
                values("60", 8),
                vm.uiState.value.session!!
                    .setAt(SessionPosition(1, 3))!!
                    .target,
            )
        }

    /** 플랜 S15P31E101-642 T6. 루틴 세트를 밀어 지우면 목표를 남긴 채 건너뜀이 되고, 더한 세트는 빠지며, 보이는 번호가 다시 매겨진다 */
    @Test
    fun removeSet_plannedSkippedAddedDropped() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            vm.onAddSet(1)
            assertEquals(SessionPosition(1, 2), vm.uiState.value.position)

            vm.onRemoveSet(SessionPosition(1, 3))
            assertEquals(
                listOf(1, 2),
                vm.uiState.value.session!!
                    .performedExercises
                    .single()
                    .sets
                    .map { it.setNo },
            )

            vm.onRemoveSet(SessionPosition(1, 1))
            val bench =
                vm.uiState.value.session!!
                    .performedExercises
                    .single()
            val first = bench.sets.first { it.setNo == 1 }
            assertEquals(SetStatus.SKIPPED, first.status)
            assertEquals(values("60", 8), first.target)
            assertNull(first.actual)
            assertNull(first.completedAt)
            // 지운 세트가 시작한 휴식도 지운다(D39)
            assertNull(
                vm.uiState.value.session!!
                    .rest,
            )
            assertEquals(listOf(1 to 2), bench.visibleSets().map { it.index to it.value.setNo })

            // 남은 세트가 하나면 지우지 않는다
            vm.onRemoveSet(SessionPosition(1, 2))
            advanceUntilIdle()
            assertEquals(
                SetStatus.PENDING,
                vm.uiState.value.session!!
                    .setAt(SessionPosition(1, 2))!!
                    .status,
            )
            assertEquals(3, sessions.updates.size)
            assertNull(alarms.calls.last())
        }

    /** 시안 W31. 남은 세트가 있어도 "끝내기"는 바로 끝내기 전 확인 화면을 연다. 끝난 시각 창을 열고 닫고, 뒤로는 운동으로 돌아간다 */
    @Test
    fun finishRequest_opensReviewDirectly() =
        runTest {
            val plank =
                SessionExercise(
                    2,
                    2,
                    7,
                    "플랭크",
                    RecordType.DURATION,
                    WeightType.NONE,
                    0,
                    false,
                    listOf(SessionSet(1, 1, SetValues(durationSeconds = 30), null, SetStatus.PENDING, null)),
                )
            val active = sessionWithBench().let { it.copy(performedExercises = it.performedExercises + plank) }
            val sessions = FakeWorkoutSessionRepository(active = active)
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onExerciseList(true)
            vm.onFinishRequest()
            assertEquals(FinishSheet(openedAt = now, endedAt = now), vm.uiState.value.finishSheet)
            assertFalse(vm.uiState.value.exerciseList)
            assertNull(vm.uiState.value.cancelDialog)

            vm.onEndTimePicker(true)
            assertTrue(
                vm.uiState.value.finishSheet!!
                    .endTimePicker,
            )
            vm.onEndTimePicker(false)
            assertFalse(
                vm.uiState.value.finishSheet!!
                    .endTimePicker,
            )
            vm.onFinishDismiss()
            assertNull(vm.uiState.value.finishSheet)
            advanceUntilIdle()
            assertTrue(sessions.updates.isEmpty() && sessions.finished.isEmpty())
        }

    /** 시안 W31·W30. 확인 화면에서 마지막 끝낸 세트의 완료를 취소하고 끝내면 저장하지 않고 빈 기록 확인을 연다 */
    @Test
    fun finishConfirm_afterUncompletingAll_opensEmptyDialog() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench())
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onFinishRequest()
            vm.onSetSelected(SessionPosition(1, 1))
            vm.onUncomplete(SessionPosition(1, 1))
            vm.onFinishConfirm()
            advanceUntilIdle()

            assertNull(vm.uiState.value.finishSheet)
            assertEquals(CancelDialog.EMPTY, vm.uiState.value.cancelDialog)
            assertTrue(sessions.finished.isEmpty())
            assertEquals(0, uploads.count)
        }

    /** 시안 W5′-2(D36). 끝낸 세트를 누르면 그 실제값으로 고치기 창이 열리고, 저장은 그 세트에만 적용된다. 범위 밖 값은 저장하지 않는다 */
    @Test
    fun editCompletedSet_savesOnlyThatSet() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench())
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()
            val input = vm.uiState.value.input

            vm.onSetSelected(SessionPosition(1, 1))
            assertEquals(SetEdit(SessionPosition(1, 1), SetInput("62.5", "7")), vm.uiState.value.editingSet)
            vm.onEditInputChanged(InputField.REPS, "0")
            assertFalse(vm.uiState.value.canSaveEdit)
            vm.onEditSave()
            assertNotNull(vm.uiState.value.editingSet)
            vm.onEditInputChanged(InputField.REPS, "8")
            vm.onEditInputChanged(InputField.WEIGHT, "65")
            vm.onEditSave()
            advanceUntilIdle()

            val session = vm.uiState.value.session!!
            assertNull(vm.uiState.value.editingSet)
            assertEquals(values("65", 8), session.setAt(SessionPosition(1, 1))!!.actual)
            assertEquals(SetStatus.COMPLETED, session.setAt(SessionPosition(1, 1))!!.status)
            assertEquals(values("60", 8), session.setAt(SessionPosition(1, 2))!!.target)
            assertEquals(SessionPosition(1, 2), session.position)
            assertEquals(input, vm.uiState.value.input)
            assertEquals(1, sessions.updates.size)

            vm.onSetSelected(SessionPosition(1, 1))
            vm.onEditInputChanged(InputField.WEIGHT, "70")
            vm.onEditDismiss()
            advanceUntilIdle()
            assertNull(vm.uiState.value.editingSet)
            assertEquals(1, sessions.updates.size)
        }

    /** 시안 W5′-2·W5′-3(D39). 고치기 창의 "완료 취소"는 창을 닫고, 그 세트가 시작한 휴식도 멈췄다는 알림을 남긴다 */
    @Test
    fun editSheetUncomplete_closesAndAnnounces() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onSetSelected(SessionPosition(1, 1))
            vm.onUncomplete(SessionPosition(1, 1))

            val state = vm.uiState.value
            assertNull(state.editingSet)
            assertNull(state.session!!.rest)
            assertEquals(SetStatus.PENDING, state.session!!.setAt(SessionPosition(1, 1))!!.status)
            assertEquals(SessionPosition(1, 1), state.position)
            assertEquals(SetInput("62.5", "7"), state.input)
            val toast = state.toast as SessionToast.Uncompleted
            assertEquals(1, toast.setNumber)
            assertTrue(toast.restStopped)

            vm.onToastShown(toast.id + 1)
            assertEquals(toast, vm.uiState.value.toast)
            vm.onToastShown(toast.id)
            assertNull(vm.uiState.value.toast)
        }

    /** 시안 W6′-1(D39). 휴식 화면의 "방금 끝낸 N세트 완료 취소"는 휴식을 시작한 세트를 되돌리고 휴식을 멈춘다 */
    @Test
    fun restUndo_uncompletesRestSetAndStopsRest() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val vm = viewModel(sessions, routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()
            vm.onCompleteSet(SessionPosition(1, 1))
            assertNotNull(
                vm.uiState.value.session!!
                    .rest,
            )

            vm.onRestUndo()
            advanceUntilIdle()

            val state = vm.uiState.value
            assertNull(state.session!!.rest)
            assertEquals(SetStatus.PENDING, state.session!!.setAt(SessionPosition(1, 1))!!.status)
            assertEquals(SessionPosition(1, 1), state.position)
            assertEquals(SessionToast.Uncompleted(0, 1, restStopped = true), state.toast)
            assertNull(alarms.calls.last())
        }

    /** 시안 W5′-4(D40). 끝낸 세트가 있는 종목은 먼저 묻고, 끝낸 세트가 없는 종목은 바로 건너뛰고 되돌리기 알림을 남긴다 */
    @Test
    fun skipExercise_confirmsOnlyWithCompletedSets() =
        runTest {
            val plank =
                SessionExercise(
                    2,
                    2,
                    7,
                    "플랭크",
                    RecordType.DURATION,
                    WeightType.NONE,
                    0,
                    false,
                    listOf(SessionSet(1, 1, SetValues(durationSeconds = 30), null, SetStatus.PENDING, null)),
                )
            val active = sessionWithBench().let { it.copy(performedExercises = it.performedExercises + plank) }
            val sessions = FakeWorkoutSessionRepository(active = active)
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onExerciseList(true)
            vm.onSkipExercise(1)
            assertEquals(1, vm.uiState.value.skipConfirm)
            assertEquals(SkipSummary("바벨 벤치프레스", completed = 1, pending = 1, nextExerciseName = "플랭크"), vm.uiState.value.skipSummary)
            assertTrue(vm.uiState.value.exerciseList)
            vm.onSkipDismiss()
            assertNull(vm.uiState.value.skipConfirm)
            assertFalse(
                vm.uiState.value.session!!
                    .performedExercises[0]
                    .skipped,
            )

            vm.onSkipExercise(1)
            vm.onSkipConfirm()
            val skipped = vm.uiState.value
            assertNull(skipped.skipConfirm)
            assertFalse(skipped.exerciseList)
            assertTrue(skipped.session!!.performedExercises[0].skipped)
            assertEquals(SetStatus.COMPLETED, skipped.session!!.setAt(SessionPosition(1, 1))!!.status)
            assertEquals(SessionPosition(2, 1), skipped.position)

            vm.onSkipExercise(2)
            val toast = vm.uiState.value.toast as SessionToast.Skipped
            assertEquals(SessionToast.Skipped(toast.id, 2, "플랭크", previousPosition = SessionPosition(2, 1)), toast)
            assertNull(vm.uiState.value.skipConfirm)
            assertTrue(
                vm.uiState.value.session!!
                    .performedExercises[1]
                    .skipped,
            )
            vm.onUnskipExercise(2)
            assertNull(vm.uiState.value.toast)
            assertFalse(
                vm.uiState.value.session!!
                    .performedExercises[1]
                    .skipped,
            )
            advanceUntilIdle()
            assertEquals(3, sessions.updates.size)
        }

    /** 시안 W6′-2. 떠나 있던 사이 끝난 휴식은 끝난 시각과 함께 휴식 끝 화면으로 보이고, "N세트 하러 가기"로 닫는다 */
    @Test
    fun restEndedWhileAway_showsEndedState() =
        runTest {
            val away = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.minusSeconds(30), 1, 1)))
            val reopened = viewModel(away, resume = true)
            advanceUntilIdle()
            assertEquals(now.minusSeconds(30), reopened.uiState.value.restEnded)
            reopened.onRestEndedDismiss()
            advanceUntilIdle()
            assertNull(reopened.uiState.value.restEnded)
            // 닫으면 끝난 휴식을 지운 세션을 저장해 다시 열어도 휴식 끝 화면이 되풀이되지 않는다(리뷰 지적 1)
            assertNull(away.updates.last().rest)
            val again = viewModel(away, resume = true)
            advanceUntilIdle()
            assertNull(again.uiState.value.restEnded)

            val time = MutableClock(now)
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(60), 1, 1)))
            val vm = viewModel(sessions, resume = true, clock = time)
            advanceUntilIdle()
            time.now = now.plusSeconds(300)
            vm.onRestFinished()
            assertEquals(now.plusSeconds(60), vm.uiState.value.restEnded)
            assertFalse(vm.uiState.value.restOver)
            assertNull(
                vm.uiState.value.session!!
                    .rest,
            )
            vm.onCompleteSet(SessionPosition(1, 2))
            assertNull(vm.uiState.value.restEnded)
            advanceUntilIdle()
            // 휴식이 끝난 상태 저장 한 번과 세트 완료 한 번이다
            assertEquals(2, sessions.updates.size)
        }

    /** 리뷰 지적 4. 지금 종목을 바로 건너뛴 뒤 알림의 되돌리기를 누르면 그 종목의 세트로 돌아온다 */
    @Test
    fun undoSkipFromToast_returnsToSkippedExercise() =
        runTest {
            val vm = viewModel(FakeWorkoutSessionRepository(), routines = listOf(upperA), routineId = 1)
            advanceUntilIdle()

            vm.onSkipExercise(1)
            assertEquals(
                SessionPosition(2, 1),
                vm.uiState.value.session
                    ?.position,
            )
            vm.onUnskipExercise(1)

            assertEquals(
                SessionPosition(1, 1),
                vm.uiState.value.session
                    ?.position,
            )
            assertEquals(SetInput(weightKg = "60", reps = "8"), vm.uiState.value.input)
        }

    /** 사용자 요청. 1세트짜리 종목에서 70kg × 8회로 끝낸 뒤 세트를 더하면 새 세트가 그 값으로 지금 세트가 된다 */
    @Test
    fun addSet_afterCompletingCopiesValuesToInput() =
        runTest {
            val routine =
                Routine(
                    6,
                    "한 세트",
                    listOf(
                        RoutineExercise(1, 42, 1, 90, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, listOf(weightTarget(1, "60", 10))),
                    ),
                )
            val vm = viewModel(FakeWorkoutSessionRepository(), routines = listOf(routine), routineId = 6)
            advanceUntilIdle()
            vm.onInputChanged(InputField.WEIGHT, "70")
            vm.onInputChanged(InputField.REPS, "8")
            vm.onCompleteSet(SessionPosition(1, 1))
            assertNull(vm.uiState.value.position)

            vm.onAddSet(1)

            val state = vm.uiState.value
            assertEquals(SessionPosition(1, 2), state.position)
            assertEquals(values("70", 8), state.currentSet!!.target)
            assertEquals(SetInput("70", "8"), state.input)
            assertTrue(state.canComplete)
        }

    /** 회귀 방지. 루틴의 세트 목표가 세션 입력의 처음 값이다. 62.50은 "62.5"로 보인다 */
    @Test
    fun routineTargets_fillSessionInput() =
        runTest {
            val routine =
                Routine(
                    7,
                    "목표",
                    listOf(
                        RoutineExercise(
                            1,
                            42,
                            1,
                            0,
                            RecordType.WEIGHT_REPS,
                            WeightType.EXTERNAL,
                            listOf(weightTarget(1, "70", 8), weightTarget(2, "62.50", 8)),
                        ),
                    ),
                )
            val vm = viewModel(FakeWorkoutSessionRepository(), routines = listOf(routine), routineId = 7)
            advanceUntilIdle()
            assertEquals(SetInput("70", "8"), vm.uiState.value.input)

            vm.onCompleteSet(SessionPosition(1, 1))

            assertEquals(SessionPosition(1, 2), vm.uiState.value.position)
            assertEquals(SetInput("62.5", "8"), vm.uiState.value.input)
        }

    /** 시안 W6′-1(D37). +30초는 남은 3,600초에서 멈추고, 바뀌지 않으면 저장하지 않는다 */
    @Test
    fun restExtend_boundsAndSkip() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(20), 1, 1)))
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            vm.onRestExtend()
            assertEquals(
                now.plusSeconds(50),
                vm.uiState.value.session!!
                    .rest!!
                    .endsAt,
            )
            advanceUntilIdle()
            assertEquals(1, sessions.updates.size)

            val longRest = FakeWorkoutSessionRepository(active = sessionWithBench(rest = SessionRest(now.plusSeconds(3595), 1, 1)))
            val longVm = viewModel(longRest, resume = true)
            advanceUntilIdle()
            longVm.onRestExtend()
            assertEquals(
                now.plusSeconds(3600),
                longVm.uiState.value.session!!
                    .rest!!
                    .endsAt,
            )
            longVm.onRestExtend()
            advanceUntilIdle()
            assertEquals(1, longRest.updates.size)

            longVm.onRestSkip()
            advanceUntilIdle()
            assertNull(
                longVm.uiState.value.session!!
                    .rest,
            )
            assertNull(alarms.calls.last())
        }

    /** 플랜 S15P31E101-642 T4. 지난 기록과 지금 입력의 차이를 계산한다. 같으면 "같아요"이고 범위 밖 입력이면 차이를 숨긴다 */
    @Test
    fun previousDiff_followsInput() =
        runTest {
            val previous = previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED)
            val sessions = FakeWorkoutSessionRepository(active = sessionWithBench()).apply { this.previous = mapOf(42L to previous) }
            val vm = viewModel(sessions, resume = true)
            advanceUntilIdle()

            // 입력 처음 값이 지난 기록이라 처음엔 "같아요"다(S15P31E101-676 결정 2)
            assertTrue(
                vm.uiState.value.previousDiff!!
                    .same,
            )
            vm.onInputChanged(InputField.WEIGHT, "60")
            assertEquals(RecordDiff(weightKg = BigDecimal("2.5")), vm.uiState.value.previousDiff)
            vm.onInputChanged(InputField.WEIGHT, "57.5")
            assertTrue(
                vm.uiState.value.previousDiff!!
                    .same,
            )
            vm.onInputChanged(InputField.REPS, "7")
            assertEquals(RecordDiff(reps = -1), vm.uiState.value.previousDiff)
            vm.onInputChanged(InputField.REPS, "0")
            assertNull(vm.uiState.value.previousDiff)
        }

    /** S15P31E101-740: 한 종목의 세트는 1세트부터 차례로 한다. 앞 세트가 남아 있으면 뒤 세트를 골라도 옮기지 않는다 */
    @Test
    fun selectSet_keepsOrderWithinExercise() =
        runTest {
            val vm = startBench(weightTarget(1, "20", 10), weightTarget(2, "20", 10), weightTarget(3, "20", 12))

            vm.onSetSelected(SessionPosition(1, 3))
            assertEquals(SessionPosition(1, 1), vm.uiState.value.position)
            vm.onSetSelected(SessionPosition(1, 2))
            assertEquals(SessionPosition(1, 1), vm.uiState.value.position)
        }

    /**
     * 플랜 S15P31E101-676 T1. 같은 종목에서 다음 세트로 옮기면 휠의 무게를 이어받고 횟수는 그 세트의 처음 값이다.
     * 세트는 차례로 하므로 앞 세트를 끝내 옮긴다(S15P31E101-740)
     */
    @Test
    fun selectSet_carriesWeight() =
        runTest {
            val vm = startBench(weightTarget(1, "20", 10), weightTarget(2, "20", 12), weightTarget(3, "20", 12))

            vm.onInputChanged(InputField.WEIGHT, "25")
            vm.onInputChanged(InputField.REPS, "6")
            vm.onCompleteSet(SessionPosition(1, 1))

            assertEquals(SessionPosition(1, 2), vm.uiState.value.position)
            assertEquals(SetInput("25", "12"), vm.uiState.value.input)
        }

    /** 플랜 S15P31E101-676 T8(기기 확인 뒤 추가). 휠을 건드리지 않고 세트를 옮기면 새 세트의 지난 기록을 덮지 않는다 */
    @Test
    fun selectSet_untouchedKeepsOwnPrevious() =
        runTest {
            val base = sessionWithBench()
            val bench = base.performedExercises[0]
            val third = SessionSet(3, 3, values("60", 8), null, SetStatus.PENDING, null)
            val start = base.startExercises[0]
            val active =
                base.copy(
                    startExercises =
                        listOf(start.copy(sets = start.sets + third.copy(originStartSetNo = null))) + base.startExercises.drop(1),
                    performedExercises = listOf(bench.copy(sets = bench.sets + third)) + base.performedExercises.drop(1),
                )
            val before = previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED, SetStatus.COMPLETED)
            val previous =
                before.copy(
                    sets =
                        before.sets.mapIndexed { i, set ->
                            if (i ==
                                2
                            ) {
                                set.copy(actual = values("22.5", 8))
                            } else {
                                set
                            }
                        },
                )
            val vm = viewModel(FakeWorkoutSessionRepository(active = active).apply { this.previous = mapOf(42L to previous) })
            advanceUntilIdle()
            assertEquals(SetInput(weightKg = "57.5", reps = "8"), vm.uiState.value.input)

            // 세트는 차례로 하므로 휠을 건드리지 않고 1·2세트를 끝내 3세트로 옮긴다(S15P31E101-740)
            vm.onCompleteSet(SessionPosition(1, 1))
            vm.onCompleteSet(SessionPosition(1, 2))

            assertEquals(SessionPosition(1, 3), vm.uiState.value.position)
            assertEquals(SetInput(weightKg = "22.5", reps = "8"), vm.uiState.value.input)
        }

    /** 리뷰 F1. 운동 중에 더한 세트는 고른 값을 그대로 쓰고 지난 기록의 같은 번호 세트로 덮지 않는다 */
    @Test
    fun addedSet_keepsCopiedValueOverPrevious() =
        runTest {
            val previous = previousBench(SetStatus.COMPLETED, SetStatus.COMPLETED, SetStatus.COMPLETED)
            val vm = viewModel(FakeWorkoutSessionRepository(active = sessionWithBench()).apply { this.previous = mapOf(42L to previous) })
            advanceUntilIdle()

            vm.onInputChanged(InputField.WEIGHT, "70")
            vm.onAddSet(1)
            vm.onSetSelected(SessionPosition(1, 3))

            assertEquals("70", vm.uiState.value.input.weightKg)
        }

    /** 플랜 S15P31E101-676 T2. 세트를 끝내면 다음 세트가 방금 끝낸 무게를 이어받는다(목표 0kg 추천 루틴) */
    @Test
    fun completeSet_carriesWeightToNextSet() =
        runTest {
            val vm = startBench(weightTarget(1, "0", 10), weightTarget(2, "0", 10), weightTarget(3, "0", 10))

            vm.onInputChanged(InputField.WEIGHT, "40")
            vm.onCompleteSet(SessionPosition(1, 1))

            assertEquals(SessionPosition(1, 2), vm.uiState.value.position)
            assertEquals(SetInput("40", "10"), vm.uiState.value.input)
        }

    /** 플랜 S15P31E101-676 T10(기기 확인 뒤 추가). 바꾼 무게로 끝내면 남은 세트의 이번 운동 목표도 그 무게가 되어 화면을 다시 열어도 유지된다 */
    @Test
    fun completeSet_spreadsWeightAndSurvivesReopen() =
        runTest {
            val vm = startBench(weightTarget(1, "0", 10), weightTarget(2, "0", 10), weightTarget(3, "0", 10))

            vm.onInputChanged(InputField.WEIGHT, "7.5")
            vm.onCompleteSet(SessionPosition(1, 1))

            val session = vm.uiState.value.session!!
            assertEquals(
                listOf("0", "7.5", "7.5"),
                session.performedExercises[0].sets.map {
                    it.target.weightKg
                        ?.stripTrailingZeros()
                        ?.toPlainString()
                },
            )
            val reopened = viewModel(FakeWorkoutSessionRepository(active = session))
            advanceUntilIdle()
            assertEquals("7.5", reopened.uiState.value.input.weightKg)
        }

    /** 플랜 S15P31E101-676 T3. 목표 무게가 앞 세트와 다른 세트는 이어받지 않고 그 세트의 처음 값이다 */
    @Test
    fun completeSet_differentTargetWeightNotCarried() =
        runTest {
            val vm = startBench(weightTarget(1, "80", 5), weightTarget(2, "80", 5), weightTarget(3, "82.5", 5))

            vm.onCompleteSet(SessionPosition(1, 1))
            vm.onInputChanged(InputField.WEIGHT, "85")
            vm.onCompleteSet(SessionPosition(1, 2))

            assertEquals(SessionPosition(1, 3), vm.uiState.value.position)
            assertEquals(SetInput("82.5", "5"), vm.uiState.value.input)
        }

    /** 플랜 S15P31E101-676 T4. 종목의 마지막 세트를 끝내 다른 종목으로 넘어가면 이어받지 않는다 */
    @Test
    fun completeSet_otherExerciseNotCarried() =
        runTest {
            val routine =
                Routine(
                    8,
                    "두 종목",
                    listOf(
                        RoutineExercise(1, 42, 1, 0, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, listOf(weightTarget(1, "40", 8))),
                        RoutineExercise(2, 42, 2, 0, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, listOf(weightTarget(1, "40", 8))),
                    ),
                )
            val vm = viewModel(FakeWorkoutSessionRepository(), routines = listOf(routine), routineId = 8)
            advanceUntilIdle()

            vm.onInputChanged(InputField.WEIGHT, "50")
            vm.onCompleteSet(SessionPosition(1, 1))

            assertEquals(SessionPosition(2, 1), vm.uiState.value.position)
            assertEquals(SetInput("40", "8"), vm.uiState.value.input)
        }

    /** 플랜 S15P31E101-676 T5. 지난번 같은 세트 번호의 완료 기록이 입력 처음 값이고 세션 목표는 그대로다 */
    @Test
    fun previous_fillsInitialInputOnStart() =
        runTest {
            val sessions = FakeWorkoutSessionRepository().apply { previous = mapOf(42L to previousBench2250()) }
            val vm = startBench(weightTarget(1, "20", 10), sessions = sessions)

            assertEquals(SetInput("22.5", "8"), vm.uiState.value.input)
            assertEquals(
                values("20", 10),
                vm.uiState.value.currentSet!!
                    .target,
            )
            assertEquals(
                values("20", 10),
                sessions.started
                    .single()
                    .performedExercises[0]
                    .sets[0]
                    .target,
            )
        }

    /** 플랜 S15P31E101-676 T6. 지난 기록이 늦게 오면 건드리지 않은 입력만 채운다 */
    @Test
    fun previous_lateArrivalKeepsTouchedInput() =
        runTest {
            val touchedGate = CompletableDeferred<Unit>()
            val untouchedGate = CompletableDeferred<Unit>()
            val touched = startBench(weightTarget(1, "20", 10), sessions = gatedPrevious(touchedGate))
            val untouched = startBench(weightTarget(1, "20", 10), sessions = gatedPrevious(untouchedGate))
            assertEquals(SetInput("20", "10"), untouched.uiState.value.input)

            touched.onInputChanged(InputField.WEIGHT, "30")
            touchedGate.complete(Unit)
            untouchedGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(SetInput("30", "10"), touched.uiState.value.input)
            assertEquals(SetInput("22.5", "8"), untouched.uiState.value.input)
        }

    /** 벤치 한 종목 루틴으로 운동을 시작한다(S15P31E101-676) */
    private fun TestScope.startBench(
        vararg targets: SetTarget,
        sessions: FakeWorkoutSessionRepository = FakeWorkoutSessionRepository(),
    ): WorkoutSessionViewModel {
        val routine =
            Routine(9, "벤치", listOf(RoutineExercise(1, 42, 1, 0, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, targets.toList())))
        val vm = viewModel(sessions, routines = listOf(routine), routineId = 9)
        advanceUntilIdle()
        return vm
    }

    /** 지난 세션의 벤치 1세트를 22.5kg × 8회로 끝낸 기록 */
    private fun previousBench2250(): SessionExercise {
        val before = previousBench(SetStatus.COMPLETED)
        return before.copy(sets = listOf(before.sets[0].copy(actual = values("22.5", 8))))
    }

    /** [gate]가 완료될 때까지 지난 기록(22.5kg × 8회) 응답을 보류하는 저장소 */
    private fun gatedPrevious(gate: CompletableDeferred<Unit>) =
        FakeWorkoutSessionRepository().apply {
            previous = mapOf(42L to previousBench2250())
            previousGate = gate
        }

    /** 지난 세션의 벤치. 세트마다 [statuses] 상태이고, 완료 세트의 실제값은 57.5kg × 8회다 */
    private fun previousBench(vararg statuses: SetStatus) =
        SessionExercise(
            sortOrder = 1,
            originStartOrder = null,
            exerciseId = 42,
            exerciseName = "바벨 벤치프레스",
            recordType = RecordType.WEIGHT_REPS,
            weightType = WeightType.EXTERNAL,
            restSeconds = 120,
            skipped = false,
            sets =
                statuses.mapIndexed { i, status ->
                    val done = status == SetStatus.COMPLETED
                    SessionSet(
                        i + 1,
                        null,
                        values("55", 8),
                        if (done) values("57.5", 8) else null,
                        status,
                        if (done) now.minusSeconds(86_400) else null,
                    )
                },
        )

    /** 벤치 1세트를 건너뛰고 2세트가 현재 위치인, 완료 세트가 없는 세션 */
    private fun sessionWithoutCompleted(): WorkoutSession {
        val session = sessionWithBench()
        val exercise = session.performedExercises.single()
        val skippedFirst =
            exercise.sets.mapIndexed { i, set ->
                if (i ==
                    0
                ) {
                    set.copy(actual = null, status = SetStatus.SKIPPED, completedAt = null)
                } else {
                    set
                }
            }
        return session.copy(performedExercises = listOf(exercise.copy(sets = skippedFirst)))
    }

    private fun TestScope.viewModel(
        sessions: FakeWorkoutSessionRepository,
        routines: List<Routine> = emptyList(),
        routineId: Long? = null,
        resume: Boolean = false,
        catalogRepository: FakeExerciseCatalogRepository = catalog,
        scheduleId: Long? = null,
        schedules: FakeWorkoutScheduleRepository = FakeWorkoutScheduleRepository(),
        routineRepository: FakeRoutineRepository = FakeRoutineRepository(routines.toMutableList()),
        savedStateHandle: SavedStateHandle = handle(routineId, resume, scheduleId),
        clock: Clock = this@WorkoutSessionViewModelTest.clock,
    ) = WorkoutSessionViewModel(
        sessionRepository = sessions,
        routineRepository = routineRepository,
        catalogRepository = catalogRepository,
        scheduleRepository = schedules,
        savedStateHandle = savedStateHandle,
        uploadScheduler = uploads,
        restAlarm = alarms,
        clock = clock,
    )

    private fun actionHandle(
        action: String,
        sessionId: String = "active",
    ) = SavedStateHandle(
        mapOf(
            WorkoutSessionNavigation.ARG_RESUME to true,
            WorkoutSessionNavigation.ARG_ACTION to action,
            WorkoutSessionNavigation.ARG_SESSION_ID to sessionId,
        ),
    )

    private fun handle(
        routineId: Long?,
        resume: Boolean,
        scheduleId: Long? = null,
    ) = SavedStateHandle(
        mapOf(
            WorkoutSessionNavigation.ARG_ROUTINE_ID to (routineId ?: WorkoutSessionNavigation.NO_ROUTINE_ID),
            WorkoutSessionNavigation.ARG_RESUME to resume,
            WorkoutSessionNavigation.ARG_SCHEDULE_ID to (scheduleId ?: WorkoutSessionNavigation.NO_SCHEDULE_ID),
        ),
    )

    /** 벤치 1세트 완료, 2세트가 현재 위치인 진행 중 세션 */
    private fun sessionWithBench(
        clientId: String = "active",
        rest: SessionRest? = null,
        completedAt: Instant = now.minusSeconds(60),
    ): WorkoutSession {
        val exercise =
            SessionExercise(
                sortOrder = 1,
                originStartOrder = 1,
                exerciseId = 42,
                exerciseName = "바벨 벤치프레스",
                recordType = RecordType.WEIGHT_REPS,
                weightType = WeightType.EXTERNAL,
                restSeconds = 120,
                skipped = false,
                sets =
                    listOf(
                        SessionSet(1, 1, values("60", 8), values("62.5", 7), SetStatus.COMPLETED, completedAt),
                        SessionSet(2, 2, values("60", 8), null, SetStatus.PENDING, null),
                    ),
            )
        return WorkoutSession(
            clientId = clientId,
            startedAt = now.minusSeconds(600),
            source = SessionSource(1, "상체 A"),
            startExercises = listOf(exercise.copy(originStartOrder = null)),
            performedExercises = listOf(exercise),
            position = SessionPosition(1, 2),
            rest = rest,
        )
    }

    private fun values(
        weight: String,
        reps: Int,
    ) = SetValues(weightKg = BigDecimal(weight), reps = reps)

    private fun weightTarget(
        setNo: Int,
        weight: String,
        reps: Int,
    ) = SetTarget(setNo, BigDecimal(weight), reps, null)

    private fun exercise(
        id: Long,
        name: String,
        recordType: RecordType,
        weightType: WeightType,
    ) = Exercise(id, name, name, BodyPart.CHEST, Equipment.BARBELL, recordType, weightType)
}

/** 테스트가 옮길 수 있는 시계. 화면을 떠나 있던 사이 휴식이 끝난 경우를 만든다 */
private class MutableClock(
    var now: Instant,
) : Clock() {
    override fun getZone(): ZoneOffset = ZoneOffset.UTC

    override fun withZone(zone: java.time.ZoneId?): Clock = this

    override fun instant(): Instant = now
}

/** 업로드 요청 횟수를 세고 [calls]에 남긴다(플랜 결정 15, 리뷰 F3) */
internal class CountingUploadScheduler(
    private val calls: MutableList<String>,
) : WorkoutUploadScheduler {
    var count = 0

    override fun requestUpload() {
        count++
        calls += "requestUpload"
    }
}

/** 휴식 끝 알람 예약을 순서대로 남긴다. null은 취소다. 다시 걸기는 횟수만 센다 */
internal class RecordingRestAlarm : RestAlarmScheduler {
    val calls = mutableListOf<Instant?>()
    var refreshes = 0

    override fun schedule(endsAt: Instant?) {
        calls += endsAt
    }

    override fun refresh() {
        refreshes++
    }
}
