package com.nyamnyam.feature.workout.ui.schedule

import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** 플랜 S15P31E101-119 T8·T9와 리뷰 C·D. 가짜 Repository와 고정 시계(한국 2026-10-28 수요일)로 날짜별 목록과 주 이동을 본다 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutScheduleViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = Clock.fixed(Instant.parse("2026-10-28T01:00:00Z"), ZoneOffset.UTC)
    private val today = LocalDate.of(2026, 10, 28)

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
                        90,
                        RecordType.WEIGHT_REPS,
                        WeightType.EXTERNAL,
                        List(3) { SetTarget(it + 1, null, 8, null) },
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

    private fun TestScope.viewModel(
        schedules: FakeWorkoutScheduleRepository,
        routines: List<Routine> = listOf(upperA),
        sessions: FakeWorkoutSessionRepository = FakeWorkoutSessionRepository(),
        clock: Clock = this@WorkoutScheduleViewModelTest.clock,
    ) = WorkoutScheduleViewModel(schedules, FakeRoutineRepository(routines.toMutableList()), sessions, clock)

    /** 리뷰 C. 한국 자정 직전에 연 화면을 자정 뒤에 다시 보면 오늘·받는 기간·미수행 판단이 새 날짜를 따른다 */
    @Test
    fun resumeAfterMidnightRecomputesToday() =
        runTest {
            val clock = MutableClock(Instant.parse("2026-10-28T14:59:00Z"))
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules, clock = clock)
            advanceUntilIdle()
            assertEquals(
                ScheduleStatus.PLANNED,
                vm.uiState.value.items
                    .single()
                    .status,
            )

            clock.now = Instant.parse("2026-10-28T15:01:00Z")
            vm.onResume()
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(today.plusDays(1), state.today)
            assertEquals(LocalDate.of(2026, 10, 1), state.window.start)
            assertEquals(today, state.selectedDate)
            assertEquals(ScheduleStatus.MISSED, state.items.single().status)

            // 수동 새로고침도 같은 방식으로 오늘을 다시 잡는다
            clock.now = Instant.parse("2026-10-29T15:01:00Z")
            vm.onRefresh()
            advanceUntilIdle()
            assertEquals(today.plusDays(2), vm.uiState.value.today)
        }

    /** 리뷰 D. 날짜를 바꾼 뒤 읽기가 늦거나 실패해도 이전 날짜의 일정과 시작 버튼을 새 날짜 아래 보이지 않는다 */
    @Test
    fun dateChangeHidesPreviousList() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()
            assertEquals(
                listOf(1L),
                vm.uiState.value.visibleItems
                    .map { it.scheduleId },
            )

            val gate = CompletableDeferred<Unit>()
            schedules.readGate = gate
            vm.onDateSelected(today.plusDays(1))
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.visibleItems
                    .isEmpty(),
            )
            assertTrue(vm.uiState.value.isDateLoading)

            schedules.readError = IOException("읽기 실패")
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.visibleItems
                    .isEmpty(),
            )
            assertFalse(vm.uiState.value.isDateLoading)
            assertTrue(vm.uiState.value.refreshFailed)
        }

    private class MutableClock(
        var now: Instant,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = now
    }

    /** T8. 같은 날 일정 둘(D03)이 루틴 이름·상태와 함께 오고, 루틴 사본에 없는 일정은 시작할 수 없다(D50) */
    @Test
    fun showsSelectedDateWithRoutineNames() =
        runTest {
            val schedules =
                FakeWorkoutScheduleRepository(
                    mutableListOf(
                        WorkoutSchedule(1, 1, today, false),
                        WorkoutSchedule(2, 2, today, false),
                        WorkoutSchedule(3, 1, today.plusDays(1), false),
                    ),
                )
            val vm = viewModel(schedules)
            advanceUntilIdle()

            val items = vm.uiState.value.items
            assertEquals(listOf(1L, 2L), items.map { it.scheduleId })
            assertEquals(ScheduleItem(1, "상체 A", 2, 4, ScheduleStatus.PLANNED, null), items[0])
            assertEquals(null, items[1].routineName)
            assertTrue(items[0].canStart)
            assertFalse(items[1].canStart)
            assertEquals(1, schedules.refreshCount)
        }

    /** T8 보충. 지난 날짜의 미수행·이 폰에서 늦게 수행한 완료·진행 중을 구분한다(D04·D48, REQ-WORKOUT-03) */
    @Test
    fun pastDateShowsMissedCompletedAndInProgress() =
        runTest {
            val monday = LocalDate.of(2026, 10, 26)
            val schedules =
                FakeWorkoutScheduleRepository(
                    mutableListOf(
                        WorkoutSchedule(1, 1, monday, false),
                        WorkoutSchedule(2, 1, monday, false),
                        WorkoutSchedule(3, 1, monday, false),
                    ),
                )
            val sessions = FakeWorkoutSessionRepository(active = session("p", scheduleId = 3, WorkoutSessionState.IN_PROGRESS, null))
            sessions.finishedScheduleSessions =
                listOf(session("d", scheduleId = 2, WorkoutSessionState.SAVED, Instant.parse("2026-10-27T02:00:00Z")))
            val vm = viewModel(schedules, sessions = sessions)
            advanceUntilIdle()

            vm.onDateSelected(monday)
            advanceUntilIdle()

            val items = vm.uiState.value.items
            assertEquals(listOf(ScheduleStatus.MISSED, ScheduleStatus.COMPLETED, ScheduleStatus.IN_PROGRESS), items.map { it.status })
            assertEquals(LocalDate.of(2026, 10, 27), items[1].performedOn)
            assertTrue(items[0].canStart)
            assertFalse(items[1].canStart || items[2].canStart)
        }

    /** T9. 주 이동은 받는 기간 안에서만 되고, 새로고침이 실패하면 안내하고 기존 목록을 둔다 */
    @Test
    fun weekNavigationAndRefreshFailure() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()
            assertEquals(LocalDate.of(2026, 10, 26), vm.uiState.value.weekStart)

            vm.onNextWeek()
            advanceUntilIdle()
            assertEquals(LocalDate.of(2026, 11, 2), vm.uiState.value.weekStart)
            assertEquals(LocalDate.of(2026, 11, 2), vm.uiState.value.selectedDate)
            assertTrue(
                vm.uiState.value.items
                    .isEmpty(),
            )

            // 기간 시작(09-30)이 든 주까지만 뒤로 간다
            repeat(10) { vm.onPreviousWeek() }
            advanceUntilIdle()
            assertEquals(LocalDate.of(2026, 9, 28), vm.uiState.value.weekStart)
            assertFalse(vm.uiState.value.canGoPrevious)

            // 기간 끝(2027-09-30)이 든 주까지만 앞으로 간다
            repeat(60) { vm.onNextWeek() }
            advanceUntilIdle()
            assertEquals(LocalDate.of(2027, 9, 27), vm.uiState.value.weekStart)
            assertFalse(vm.uiState.value.canGoNext)

            vm.onDateSelected(today)
            schedules.refreshError = IOException("끊김")
            vm.onRefresh()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.refreshFailed)
            assertEquals(
                listOf(1L),
                vm.uiState.value.items
                    .map { it.scheduleId },
            )
        }

    private fun session(
        clientId: String,
        scheduleId: Long,
        state: WorkoutSessionState,
        endedAt: Instant?,
    ) = WorkoutSession(
        clientId = clientId,
        startedAt = Instant.parse("2026-10-27T01:00:00Z"),
        source = SessionSource(1, "상체 A", scheduleId, LocalDate.of(2026, 10, 26)),
        startExercises = emptyList(),
        performedExercises = emptyList(),
        state = state,
        endedAt = endedAt,
    )
}
