package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GWorkoutHomeViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun loadsRepositoryOverview() =
        runTest {
            val today = LocalDate.now(SCHEDULE_ZONE)
            val routine = Routine(7, "실제 루틴", emptyList())
            val schedule = WorkoutSchedule(12, routine.id, today, false)
            val weekly = FakeWeeklyWorkoutRepository(goal = { FakeWeeklyWorkoutRepository.configured(3, 3) })
            val viewModel =
                WorkoutHomeViewModel(
                    FakeExerciseCatalogRepository(),
                    FakeRoutineRepository(mutableListOf(routine)),
                    FakeWorkoutSessionRepository(),
                    FakeWorkoutScheduleRepository(mutableListOf(schedule, schedule.copy(id = 13, scheduledDate = today.plusDays(1)))),
                    weekly,
                )
            viewModel.onGResume()
            advanceUntilIdle()

            assertEquals(listOf(routine), viewModel.gOverview.value.routines)
            assertEquals(listOf(schedule), viewModel.gOverview.value.todaySchedules)
            assertEquals(
                3,
                viewModel.gOverview.value.goal
                    ?.thisWeek
                    ?.targetCount,
            )
            assertTrue(viewModel.gOverview.value.schedulesLoaded)
        }

    @Test
    fun keepsOverviewOnFailure() =
        runTest {
            val routines = FakeRoutineRepository(mutableListOf(Routine(7, "보존할 루틴", emptyList())))
            val schedules = FakeWorkoutScheduleRepository()
            val weekly = FakeWeeklyWorkoutRepository()
            val viewModel =
                WorkoutHomeViewModel(FakeExerciseCatalogRepository(), routines, FakeWorkoutSessionRepository(), schedules, weekly)
            viewModel.onGResume()
            advanceUntilIdle()
            val before = viewModel.gOverview.value

            routines.readError = IllegalStateException("읽기 실패")
            schedules.readError = IllegalStateException("읽기 실패")
            weekly.goal = { throw IllegalStateException("연결 실패") }
            weekly.streak = { throw IllegalStateException("연결 실패") }
            viewModel.onGResume()
            advanceUntilIdle()

            assertEquals(before, viewModel.gOverview.value)
        }
}
