package com.nyamnyam.feature.workout.ui.schedule

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.scheduleWindow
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
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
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
        records: FakeWorkoutRecordRepository = FakeWorkoutRecordRepository(),
    ) = WorkoutScheduleViewModel(schedules, FakeRoutineRepository(routines.toMutableList()), sessions, records, clock)

    private fun record(
        clientId: String,
        endedAt: String,
        routineName: String? = null,
        serverId: Long? = null,
    ) = WorkoutRecordSummary(
        clientId = clientId,
        serverId = serverId,
        routineName = routineName,
        startedAt = Instant.parse(endedAt).minusSeconds(1800),
        endedAt = Instant.parse(endedAt),
        state = WorkoutSessionState.SAVED,
        exerciseCount = 3,
    )

    /**
     * 시안 W22b 메모: 분홍 점은 그날 한 운동이다. 일정 없이 한 운동은 점과 그날 목록에 더하고, 일정에서 시작한 기록
     * (예정일이 있거나 이 폰의 일정 세션)은 일정 줄이 이미 "완료"로 보이므로 빼서 두 번 세지 않는다
     */
    @Test
    fun unscheduledRecordsAddDotsAndRows() =
        runTest {
            val monday = LocalDate.of(2026, 10, 26)
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(2, 1, monday, false)))
            val sessions = FakeWorkoutSessionRepository()
            sessions.finishedScheduleSessions =
                listOf(session("d", scheduleId = 2, WorkoutSessionState.SAVED, Instant.parse("2026-10-26T02:00:00Z")))
            val records =
                FakeWorkoutRecordRepository(
                    records = { _, _ ->
                        WorkoutRecordList(
                            listOf(
                                // 한국 10월 28일 저녁 자유 운동, 27일 루틴 바로 시작, 26일 일정 세션(이 폰), 25일 다른 기기의 일정 기록
                                record("free", "2026-10-28T11:00:00Z"),
                                record("routine", "2026-10-27T11:00:00Z", routineName = "상체 A", serverId = 9),
                                record("d", "2026-10-26T02:00:00Z", routineName = "상체 A"),
                                record("other", "2026-10-25T02:00:00Z", routineName = "상체 A", serverId = 8),
                            ),
                            ServerRecordStatus.LOADED,
                        )
                    },
                    scheduledDates = mapOf("other" to LocalDate.of(2026, 10, 25)),
                )
            val vm = viewModel(schedules, sessions = sessions, records = records)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(listOf("free"), state.visibleRecords.map { it.clientId })
            assertEquals(listOf(ScheduleStatus.COMPLETED), state.marks[today])
            assertEquals(listOf(ScheduleStatus.COMPLETED), state.marks[LocalDate.of(2026, 10, 27)])
            assertEquals(listOf(ScheduleStatus.COMPLETED), state.marks[monday])
            assertNull(state.marks[LocalDate.of(2026, 10, 25)])

            // 같은 달의 다른 날짜는 받아 둔 기록으로 보이고 다시 부르지 않는다
            vm.onDateSelected(LocalDate.of(2026, 10, 27))
            advanceUntilIdle()
            assertEquals(
                listOf("routine" to 9L),
                vm.uiState.value.visibleRecords
                    .map { it.clientId to it.serverId },
            )
            // 이 달 일정을 다른 달에 한 기록도 찾도록 앞뒤 한 달을 함께 받는다
            assertEquals(listOf(LocalDate.of(2026, 9, 1) to LocalDate.of(2026, 11, 30)), records.ranges)
        }

    /**
     * REQ-WORKOUT-03, 시안 W22b(분홍 점은 그날 한 운동)와 W24. 10월 24일 일정을 26일에 늦게 했으면 분홍 점과 기록 줄은 26일에 있고,
     * 24일에는 점 없이 일정 줄만 "완료"로 남아 26일에 했다고 적는다. 같은 운동이 두 날에 두 번 보이지 않는다
     */
    @Test
    fun lateScheduleShowsOnPerformedDate() =
        runTest {
            val planned = LocalDate.of(2026, 10, 24)
            val performed = LocalDate.of(2026, 10, 26)
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(2, 1, planned, false)))
            val sessions = FakeWorkoutSessionRepository()
            sessions.finishedScheduleSessions =
                listOf(
                    session("late", scheduleId = 2, WorkoutSessionState.PENDING_UPLOAD, Instant.parse("2026-10-26T02:00:00Z"))
                        .copy(source = SessionSource(1, "상체 A", 2, planned)),
                )
            // 폰에만 있는 기록이라 기록 Repository는 예정일을 모른다. 이 폰의 일정 세션으로 안다
            val records =
                FakeWorkoutRecordRepository(
                    records = { _, _ ->
                        WorkoutRecordList(listOf(record("late", "2026-10-26T02:00:00Z", routineName = "상체 A")), ServerRecordStatus.LOADED)
                    },
                )
            val vm = viewModel(schedules, sessions = sessions, records = records)
            advanceUntilIdle()

            assertNull(vm.uiState.value.marks[planned])
            assertEquals(listOf(ScheduleStatus.COMPLETED), vm.uiState.value.marks[performed])

            vm.onDateSelected(performed)
            advanceUntilIdle()
            val record =
                vm.uiState.value.visibleRecords
                    .single()
            assertEquals("late" to planned, record.clientId to record.scheduledDate)
            assertTrue(
                vm.uiState.value.visibleItems
                    .isEmpty(),
            )

            vm.onDateSelected(planned)
            advanceUntilIdle()
            val item =
                vm.uiState.value.visibleItems
                    .single()
            assertEquals(ScheduleStatus.COMPLETED, item.status)
            assertEquals(performed, item.performedOn)
            assertEquals("late", item.sessionClientId)
            assertTrue(
                vm.uiState.value.visibleRecords
                    .isEmpty(),
            )
        }

    /**
     * 이 폰에 세션이 없는 서버 완료 일정은 서버가 연결한 완료 세션으로 기록을 찾는다. 다음 달에 했어도 앞뒤 달을 받아 실제로 한 날을 알고,
     * 일정 줄을 누르면 그 기록을 연다. 기록을 찾지 못한 서버 완료 일정은 지금처럼 예정일에 완료 점이다
     */
    @Test
    fun serverCompletedScheduleFindsPerformedDateInNextMonth() =
        runTest {
            val planned = LocalDate.of(2026, 10, 30)
            val performed = LocalDate.of(2026, 11, 2)
            val unknown = LocalDate.of(2026, 10, 27)
            val schedules =
                FakeWorkoutScheduleRepository(
                    mutableListOf(
                        WorkoutSchedule(5, 1, planned, completedOnServer = true, completedSessionId = 77),
                        WorkoutSchedule(6, 1, unknown, completedOnServer = true, completedSessionId = 78),
                    ),
                )
            val records =
                FakeWorkoutRecordRepository(
                    records = { from, to ->
                        val late = record("srv", "2026-11-02T02:00:00Z", routineName = "상체 A", serverId = 77)
                        WorkoutRecordList(
                            listOf(late).filter { it.endedAt.atZone(ZoneId.of("Asia/Seoul")).toLocalDate() in from..to },
                            ServerRecordStatus.LOADED,
                        )
                    },
                    scheduledDates = mapOf("srv" to planned),
                )
            val vm = viewModel(schedules, records = records)
            advanceUntilIdle()

            assertNull(vm.uiState.value.marks[planned])
            assertEquals(listOf(ScheduleStatus.COMPLETED), vm.uiState.value.marks[unknown])

            vm.onDateSelected(planned)
            advanceUntilIdle()
            val item =
                vm.uiState.value.visibleItems
                    .single()
            assertEquals(performed, item.performedOn)
            assertEquals("srv" to 77L, item.sessionClientId to item.sessionServerId)

            vm.onNextMonth()
            vm.onDateSelected(performed)
            advanceUntilIdle()
            assertEquals(listOf(ScheduleStatus.COMPLETED), vm.uiState.value.marks[performed])
            val record =
                vm.uiState.value.visibleRecords
                    .single()
            assertEquals(Triple("srv", 77L, planned), Triple(record.clientId, record.serverId, record.scheduledDate))
        }

    /** 기록을 읽지 못해도 달력과 일정 목록은 그대로 보이고, 갱신 실패 안내도 띄우지 않는다 */
    @Test
    fun recordFailureKeepsCalendar() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val records = FakeWorkoutRecordRepository(records = { _, _ -> throw IllegalStateException("db") })
            val vm = viewModel(schedules, records = records)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(listOf(1L), state.items.map { it.scheduleId })
            assertEquals(listOf(ScheduleStatus.PLANNED), state.marks[today])
            assertTrue(state.visibleRecords.isEmpty())
            assertFalse(state.refreshFailed)
        }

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
            assertEquals(ScheduleItem(1, "상체 A", 2, 4, ScheduleStatus.PLANNED, null, routineId = 1), items[0])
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

    /** T9(W22b). 달 이동은 받는 기간에 걸친 달까지만 되고, 새로고침이 실패하면 안내하고 기존 목록을 둔다 */
    @Test
    fun monthNavigationAndRefreshFailure() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()
            assertEquals(YearMonth.of(2026, 10), vm.uiState.value.month)
            assertEquals(listOf(ScheduleStatus.PLANNED), vm.uiState.value.marks[today])

            vm.onNextMonth()
            advanceUntilIdle()
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.month)
            assertEquals(LocalDate.of(2026, 11, 1), vm.uiState.value.selectedDate)
            assertTrue(
                vm.uiState.value.items
                    .isEmpty(),
            )

            // 기간 시작(09-30)이 든 달까지만 뒤로 간다
            repeat(10) { vm.onPreviousMonth() }
            advanceUntilIdle()
            assertEquals(YearMonth.of(2026, 9), vm.uiState.value.month)
            assertFalse(vm.uiState.value.canGoPrevious)

            // 기간 끝이 든 달까지만 앞으로 간다
            repeat(20) { vm.onNextMonth() }
            advanceUntilIdle()
            assertEquals(YearMonth.from(vm.uiState.value.window.endInclusive), vm.uiState.value.month)
            assertFalse(vm.uiState.value.canGoNext)

            // 날짜를 고르면 그 달로 돌아온다
            vm.onDateSelected(today)
            schedules.refreshError = IOException("끊김")
            vm.onRefresh()
            advanceUntilIdle()
            assertEquals(YearMonth.of(2026, 10), vm.uiState.value.month)
            assertTrue(vm.uiState.value.refreshFailed)
            assertEquals(
                listOf(1L),
                vm.uiState.value.items
                    .map { it.scheduleId },
            )
        }

    /** 플랜 S15P31E101-332 T8. 오늘 고른 루틴을 바로 예약하면 시트가 닫히고 목록에 보인다 */
    @Test
    fun createShowsNewSchedule() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository()
            val vm = viewModel(schedules)
            advanceUntilIdle()

            vm.onAddClick()
            advanceUntilIdle()
            val sheet = vm.uiState.value.sheet as ScheduleSheet.Add
            assertEquals(listOf(RoutineOption(1, "상체 A", 2, 4)), sheet.routines)

            vm.onRoutinePicked(1)
            assertEquals(1L, (vm.uiState.value.sheet as ScheduleSheet.Add).selected)
            assertTrue(schedules.writes.isEmpty())
            vm.onAddConfirm()
            advanceUntilIdle()

            assertEquals(listOf("create 1 $today"), schedules.writes)
            assertNull(vm.uiState.value.sheet)
            assertEquals(
                listOf("상체 A"),
                vm.uiState.value.visibleItems
                    .map { it.routineName },
            )
        }

    /** T9. 지난 날짜에는 예약 진입이 없다(D49) */
    @Test
    fun pastDateCannotAdd() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository()
            val vm = viewModel(schedules)
            advanceUntilIdle()

            vm.onDateSelected(today.minusDays(1))
            advanceUntilIdle()
            vm.onAddClick()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.canAdd)
            assertNull(vm.uiState.value.sheet)
            vm.onRoutinePicked(1)
            vm.onAddConfirm()
            advanceUntilIdle()
            assertTrue(schedules.writes.isEmpty())
        }

    /** T10. 미수행 일정을 오늘로 옮기면 모드가 끝나고 오늘 목록에 보인다 */
    @Test
    fun moveMissedToToday() =
        runTest {
            val monday = LocalDate.of(2026, 10, 26)
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, monday, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()

            startMoving(vm, 1, monday)
            vm.onMoveDateSelected(today)
            vm.onMoveConfirm()
            advanceUntilIdle()

            assertEquals(listOf("move 1 $today"), schedules.writes)
            assertNull(vm.uiState.value.sheet)
            vm.onDateSelected(today)
            advanceUntilIdle()
            assertEquals(
                listOf(1L),
                vm.uiState.value.visibleItems
                    .map { it.scheduleId },
            )
        }

    /** T11. 원래 날짜나 받는 기간 밖으로는 확정하지 못한다 */
    @Test
    fun moveNeedsOtherDateInsideWindow() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()

            startMoving(vm, 1, today)
            assertFalse(vm.uiState.value.canConfirmMove)
            vm.onMoveConfirm()

            // 원래 날짜, 오늘 이전, 받는 기간 밖은 고르지 못한다(D49)
            vm.onMoveDateSelected(today)
            assertFalse(vm.uiState.value.canConfirmMove)
            vm.onMoveDateSelected(today.minusDays(1))
            vm.onMoveDateSelected(
                vm.uiState.value.window.start
                    .minusDays(1),
            )
            assertFalse(vm.uiState.value.canConfirmMove)
            vm.onMoveConfirm()
            advanceUntilIdle()

            assertTrue(schedules.writes.isEmpty())
            assertEquals(
                1L,
                (vm.uiState.value.sheet as? ScheduleSheet.Move)
                    ?.item
                    ?.scheduleId,
            )
        }

    /** T12. 지우기를 확인하면 목록에서 사라진다 */
    @Test
    fun deleteRemovesFromList() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()

            vm.onScheduleClick(1)
            vm.onDeleteClick()
            assertTrue(vm.uiState.value.sheet is ScheduleSheet.DeleteConfirm)
            vm.onDeleteConfirm()
            advanceUntilIdle()

            assertEquals(listOf("delete 1"), schedules.writes)
            assertTrue(
                vm.uiState.value.visibleItems
                    .isEmpty(),
            )
            assertNull(vm.uiState.value.sheet)
        }

    /** T13. 연결 실패·서버 거절이면 사본과 목록이 그대로이고 종류별로 안내한다 */
    @Test
    fun failuresKeepListAndNotify() =
        runTest {
            val cases =
                listOf(
                    ApiException(null, ApiException.NETWORK) to ScheduleNotice.OFFLINE,
                    ApiException(400, "WORKOUT_SCHEDULE_INVALID") to ScheduleNotice.INVALID_DATE,
                    ApiException(404, "WORKOUT_ROUTINE_NOT_FOUND") to ScheduleNotice.ROUTINE_GONE,
                    ApiException(500, "INTERNAL_ERROR") to ScheduleNotice.FAILED,
                )
            for ((error, notice) in cases) {
                val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
                schedules.writeError = error
                val vm = viewModel(schedules)
                advanceUntilIdle()

                vm.onAddClick()
                advanceUntilIdle()
                vm.onRoutinePicked(1)
                vm.onAddConfirm()
                advanceUntilIdle()
                // 예약의 연결 오류는 응답만 잃었을 수 있어 따로 안내한다(리뷰 F6)
                assertEquals(if (notice == ScheduleNotice.OFFLINE) ScheduleNotice.CREATE_UNCONFIRMED else notice, vm.uiState.value.notice)

                vm.onNoticeDismissed()
                startMoving(vm, 1, today)
                vm.onMoveDateSelected(today.plusDays(1))
                vm.onMoveConfirm()
                advanceUntilIdle()
                assertEquals(notice, vm.uiState.value.notice)
                assertNull(vm.uiState.value.sheet)

                vm.onDateSelected(today)
                advanceUntilIdle()
                vm.onScheduleClick(1)
                vm.onDeleteClick()
                vm.onDeleteConfirm()
                advanceUntilIdle()
                assertEquals(notice, vm.uiState.value.notice)

                assertEquals(listOf(WorkoutSchedule(1, 1, today, false)), schedules.schedules)
                assertEquals(
                    listOf(1L),
                    vm.uiState.value.visibleItems
                        .map { it.scheduleId },
                )
            }
        }

    /** T14. 이 폰에서 진행 중이거나 완료한 일정은 옮기기·지우기를 열지 않고, 옮기기 모드였어도 보내지 않는다 */
    @Test
    fun startedOrCompletedCannotBeEdited() =
        runTest {
            val schedules =
                FakeWorkoutScheduleRepository(
                    mutableListOf(
                        WorkoutSchedule(1, 1, today, false),
                        WorkoutSchedule(2, 1, today, true),
                        WorkoutSchedule(3, 1, today, false),
                    ),
                )
            val sessions = FakeWorkoutSessionRepository(active = session("p", scheduleId = 1, WorkoutSessionState.IN_PROGRESS, null))
            val vm = viewModel(schedules, sessions = sessions)
            advanceUntilIdle()

            assertEquals(
                listOf(false, false, true),
                vm.uiState.value.visibleItems
                    .map { it.canEdit },
            )
            vm.onScheduleClick(1)
            vm.onScheduleClick(2)
            assertNull(vm.uiState.value.sheet)

            // 옮기기 모드에 들어간 뒤 이 폰에서 시작했다
            startMoving(vm, 3, today)
            sessions.active = session("q", scheduleId = 3, WorkoutSessionState.IN_PROGRESS, null)
            vm.onMoveDateSelected(today.plusDays(1))
            vm.onMoveConfirm()
            advanceUntilIdle()

            assertTrue(schedules.writes.isEmpty())
            assertEquals(ScheduleNotice.COMPLETED, vm.uiState.value.notice)
        }

    /** T15. 서버가 이미 완료(409)라고 하면 안내하고 일정을 새로 받는다(결정 6) */
    @Test
    fun alreadyCompletedRefreshes() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()
            val refreshesBefore = schedules.refreshCount
            schedules.writeError = ApiException(409, "WORKOUT_SCHEDULE_ALREADY_COMPLETED")
            schedules.refreshed = listOf(WorkoutSchedule(1, 1, today, true))

            vm.onScheduleClick(1)
            vm.onDeleteClick()
            vm.onDeleteConfirm()
            advanceUntilIdle()

            assertEquals(ScheduleNotice.COMPLETED, vm.uiState.value.notice)
            assertEquals(refreshesBefore + 1, schedules.refreshCount)
            assertEquals(
                listOf(ScheduleStatus.COMPLETED),
                vm.uiState.value.visibleItems
                    .map { it.status },
            )
        }

    /** T16. 보내는 동안 같은 제출을 다시 받지 않는다(예약·이동·삭제) */
    @Test
    fun duplicateSubmitIsIgnored() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val gate = CompletableDeferred<Unit>()
            schedules.writeGate = gate
            val vm = viewModel(schedules)
            advanceUntilIdle()

            vm.onAddClick()
            advanceUntilIdle()
            vm.onRoutinePicked(1)
            vm.onAddConfirm()
            vm.onAddConfirm()
            assertTrue(vm.uiState.value.isSubmitting)
            vm.onScheduleClick(1)
            assertNull(vm.uiState.value.sheet)
            runCurrent()
            assertEquals(1, schedules.writes.size)
            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isSubmitting)

            schedules.writeGate = CompletableDeferred()
            startMoving(vm, 1, today)
            vm.onMoveDateSelected(today.plusDays(1))
            vm.onMoveConfirm()
            assertFalse(vm.uiState.value.canConfirmMove)
            vm.onMoveConfirm()
            runCurrent()
            assertEquals(2, schedules.writes.size)
            schedules.writeGate?.complete(Unit)
            advanceUntilIdle()

            schedules.writeGate = CompletableDeferred()
            vm.onDateSelected(today.plusDays(1))
            advanceUntilIdle()
            vm.onScheduleClick(1)
            vm.onDeleteClick()
            vm.onDeleteConfirm()
            vm.onDeleteConfirm()
            runCurrent()
            assertEquals(listOf("create 1 $today", "move 1 ${today.plusDays(1)}", "delete 1"), schedules.writes)
            schedules.writeGate?.complete(Unit)
            advanceUntilIdle()
        }

    /** T17. 옮기기 모드의 취소는 모드만 끝낸다 */
    @Test
    fun moveCancelSendsNothing() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()

            startMoving(vm, 1, today)
            vm.onMoveDateSelected(today.plusDays(1))
            vm.onMoveCancel()
            advanceUntilIdle()

            assertNull(vm.uiState.value.sheet)
            assertTrue(schedules.writes.isEmpty())
        }

    /** 리뷰 F3. 갱신 중에 409가 오면 그 갱신이 낡은 응답을 반영한 뒤 한 번 더 받아 "완료"로 보인다 */
    @Test
    fun alreadyCompletedDuringRefreshRefreshesAgain() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            // 진입 갱신은 아직 미완료인 서버 상태를 붙잡고 있다
            schedules.refreshed = listOf(WorkoutSchedule(1, 1, today, false))
            val gate = CompletableDeferred<Unit>()
            schedules.refreshGate = gate
            val vm = viewModel(schedules)
            runCurrent()
            assertTrue(vm.uiState.value.isRefreshing)

            schedules.writeError = ApiException(409, "WORKOUT_SCHEDULE_ALREADY_COMPLETED")
            schedules.refreshed = listOf(WorkoutSchedule(1, 1, today, true))
            vm.onScheduleClick(1)
            vm.onDeleteClick()
            vm.onDeleteConfirm()
            runCurrent()
            assertEquals(ScheduleNotice.COMPLETED, vm.uiState.value.notice)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(2, schedules.refreshCount)
            assertEquals(
                listOf(ScheduleStatus.COMPLETED),
                vm.uiState.value.visibleItems
                    .map { it.status },
            )
        }

    /** 리뷰 F4. onResume 없이 한국 자정을 넘기면 어제가 된 날짜에는 예약하지 않고, 이동은 새 기간으로 판단한다 */
    @Test
    fun midnightWithoutResumeBlocksPastDate() =
        runTest {
            val clock = MutableClock(Instant.parse("2026-10-28T14:59:00Z"))
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules, clock = clock)
            advanceUntilIdle()

            vm.onAddClick()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.sheet is ScheduleSheet.Add)
            clock.now = Instant.parse("2026-10-28T15:01:00Z")
            vm.onRoutinePicked(1)
            vm.onAddConfirm()
            advanceUntilIdle()

            assertTrue(schedules.writes.isEmpty())
            assertEquals(ScheduleNotice.INVALID_DATE, vm.uiState.value.notice)
            assertEquals(today.plusDays(1), vm.uiState.value.today)

            // 새 오늘 기준 기간의 첫날 하루 전(옛 기간의 첫날)으로는 옮기지 않는다
            startMoving(vm, 1, today)
            val oldWindowStart = scheduleWindow(today).start
            vm.onMoveDateSelected(oldWindowStart)
            clock.now = Instant.parse("2026-10-28T15:02:00Z")
            vm.onMoveConfirm()
            advanceUntilIdle()
            assertTrue(schedules.writes.isEmpty())
        }

    /** 리뷰 F5. 옮기기 모드·지우기 확인에 들어간 뒤 갱신으로 서버 완료가 되면 보내지 않는다 */
    @Test
    fun serverCompletedAfterEntryIsNotSent() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 1, today, false)))
            val vm = viewModel(schedules)
            advanceUntilIdle()

            startMoving(vm, 1, today)
            schedules.schedules[0] = WorkoutSchedule(1, 1, today, true)
            vm.onMoveDateSelected(today.plusDays(1))
            vm.onMoveConfirm()
            advanceUntilIdle()
            assertEquals(ScheduleNotice.COMPLETED, vm.uiState.value.notice)

            schedules.schedules[0] = WorkoutSchedule(1, 1, today, false)
            vm.onNoticeDismissed()
            vm.onDateSelected(today)
            advanceUntilIdle()
            vm.onScheduleClick(1)
            vm.onDeleteClick()
            schedules.schedules[0] = WorkoutSchedule(1, 1, today, true)
            vm.onDeleteConfirm()
            advanceUntilIdle()

            assertTrue(schedules.writes.isEmpty())
            assertEquals(ScheduleNotice.COMPLETED, vm.uiState.value.notice)
        }

    /** 리뷰 F6. 예약 응답이 유실되면 결과 미확인으로 안내하고, 새로고침하면 서버에 생긴 일정이 보인다 */
    @Test
    fun lostCreateResponseAsksToRefresh() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository()
            schedules.writeError = ApiException(null, ApiException.NETWORK)
            val vm = viewModel(schedules)
            advanceUntilIdle()

            vm.onAddClick()
            advanceUntilIdle()
            vm.onRoutinePicked(1)
            vm.onAddConfirm()
            advanceUntilIdle()
            assertEquals(ScheduleNotice.CREATE_UNCONFIRMED, vm.uiState.value.notice)

            schedules.refreshed = listOf(WorkoutSchedule(7, 1, today, false))
            vm.onNoticeDismissed()
            vm.onRefresh()
            advanceUntilIdle()

            assertEquals(
                listOf(7L),
                vm.uiState.value.visibleItems
                    .map { it.scheduleId },
            )
        }

    /** [date]에서 일정 줄을 눌러 날짜 옮기기 시트(W25)를 연다 */
    private fun TestScope.startMoving(
        vm: WorkoutScheduleViewModel,
        id: Long,
        date: LocalDate,
    ) {
        vm.onDateSelected(date)
        advanceUntilIdle()
        vm.onScheduleClick(id)
        vm.onMoveClick()
        assertEquals(
            id,
            (vm.uiState.value.sheet as? ScheduleSheet.Move)
                ?.item
                ?.scheduleId,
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
