package com.nyamnyam.feature.workout.ui.workoutstart

import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import com.nyamnyam.feature.workout.ui.workouthome.WEDNESDAY
import com.nyamnyam.feature.workout.ui.workouthome.WEDNESDAY_CLOCK
import com.nyamnyam.feature.workout.ui.workouthome.routine
import com.nyamnyam.feature.workout.ui.workouthome.session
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** ViewModel 단위 테스트는 Hilt 없이 생성자로 만든다(ADR-06). 오늘은 [WEDNESDAY_CLOCK]으로 고정한다 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutStartViewModelTest {
    private val routines = FakeRoutineRepository()
    private val sessions = FakeWorkoutSessionRepository()
    private val schedules = FakeWorkoutScheduleRepository()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = WorkoutStartViewModel(routines, sessions, schedules, WEDNESDAY_CLOCK)

    @Test
    fun listsRoutinesFromCopyWithoutServer() =
        runTest {
            routines.routines += listOf(routine(2, "풀 데이", 4), routine(1, "푸시 데이", 5))
            val viewModel = viewModel()
            assertTrue(viewModel.uiState.value.isLoading)

            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertEquals(listOf(RoutineChoice(1, "푸시 데이", 5, 15), RoutineChoice(2, "풀 데이", 4, 12)), state.routines)
            assertNull(state.todaySchedule)
            assertNull(state.active)
            // 오프라인에서도 열리도록 사본만 읽는다. 갱신은 운동 탭이 맡는다
            assertEquals(0, routines.refreshCount)
            assertEquals(0, schedules.refreshCount)
        }

    @Test
    fun todayPlannedScheduleShownOnTop() =
        runTest {
            routines.routines += listOf(routine(1, "푸시 데이", 5), routine(2, "풀 데이", 4))
            schedules.schedules +=
                listOf(
                    WorkoutSchedule(9, 2, WEDNESDAY.minusDays(1), false),
                    WorkoutSchedule(10, 1, WEDNESDAY, false),
                )
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            assertEquals(TodayTile.Scheduled(10, 1, "푸시 데이", 5, 25), viewModel.uiState.value.todaySchedule)
        }

    @Test
    fun finishedTodayScheduleNotShown() =
        runTest {
            routines.routines += routine(1, "푸시 데이", 5)
            schedules.schedules += WorkoutSchedule(10, 1, WEDNESDAY, false)
            sessions.finishedScheduleSessions =
                listOf(session("done", exercises = 5, done = 5, scheduleId = 10, state = WorkoutSessionState.PENDING_UPLOAD))
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.todaySchedule)
            assertEquals(1, viewModel.uiState.value.routines.size)
        }

    @Test
    fun noRoutinesIsEmptyState() =
        runTest {
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertFalse(state.loadFailed)
            assertTrue(state.routines.isEmpty())
            assertNull(state.active)
        }

    @Test
    fun activeSessionShowsNotice() =
        runTest {
            routines.routines += routine(1, "푸시 데이", 5)
            sessions.active = session("active", exercises = 5, done = 2)
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            val active = viewModel.uiState.value.active
            assertEquals("active", active?.clientId)
            assertEquals("푸시 데이", active?.routineName)
            assertEquals(2, active?.completedSets)
        }

    @Test
    fun readFailureShowsErrorThenRetry() =
        runTest {
            routines.routines += routine(1, "푸시 데이", 5)
            routines.readError = IllegalStateException("읽기 실패")
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.loadFailed)

            routines.readError = null
            viewModel.onRetry()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.loadFailed)
            assertEquals(1, viewModel.uiState.value.routines.size)

            // 한 번 읽은 뒤의 읽기 실패는 마지막 목록을 그대로 보인다
            routines.readError = IllegalStateException("읽기 실패")
            viewModel.onResume()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.loadFailed)
            assertEquals(1, viewModel.uiState.value.routines.size)
        }
}
