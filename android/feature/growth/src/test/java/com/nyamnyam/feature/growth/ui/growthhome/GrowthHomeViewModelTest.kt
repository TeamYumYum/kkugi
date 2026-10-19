package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.FakeGrowthRepository
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

/**
 * ViewModel 단위 테스트는 Hilt 없이 생성자로 만든다(ADR-06). Repository는 테스트 소스의 Fake 구현을 넘긴다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GrowthHomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadsStreaksWhenCreated() {
        runTest {
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.ongoing))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertFalse(state.hasError)
            val content = checkNotNull(state.content)
            assertEquals("지현", content.nickname)
            assertEquals(7, content.dietStreakDays)
            assertEquals(2, content.workoutStreakWeeks)
            assertEquals(3, content.workoutGoal)
            assertEquals(2, content.workoutDoneThisWeek)
        }
    }

    @Test
    fun showsLoadingUntilStreaksArrive() {
        runTest {
            val gate = CompletableDeferred<Unit>()
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(gate = gate))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.content)

            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isLoading)
            assertNotNull(viewModel.uiState.value.content)
        }
    }

    @Test
    fun showsErrorWhenLoadingFails() {
        runTest {
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(error = IOException("network")))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertTrue(state.hasError)
            assertNull(state.content)
        }
    }

    @Test
    fun refreshAfterErrorShowsStreaks() {
        runTest {
            val repository = FakeGrowthRepository(error = IOException("network"))
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            repository.error = null
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.hasError)
            assertEquals(7, checkNotNull(state.content).dietStreakDays)
        }
    }

    @Test
    fun refreshFailureKeepsShownStreaks() {
        runTest {
            val repository = FakeGrowthRepository()
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            repository.error = IOException("network")
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.hasError)
            assertEquals(7, checkNotNull(state.content).dietStreakDays)
        }
    }

    @Test
    fun justStartedMemberSeesZeroStreaks() {
        runTest {
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.justStarted))
            advanceUntilIdle()

            val content = checkNotNull(viewModel.uiState.value.content)
            assertEquals(0, content.dietStreakDays)
            assertEquals(0, content.workoutStreakWeeks)
            // 판정 결과가 하나도 없으므로 놓친 날로 보이지 않는다
            assertEquals(
                listOf(DayMark.EMPTY, DayMark.EMPTY, DayMark.IN_PROGRESS, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY),
                content.dietWeek.map { it.mark },
            )
        }
    }

    @Test
    fun weekRunsFromMondayToSundayAndMarksToday() {
        runTest {
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.ongoing))
            advanceUntilIdle()

            val content = checkNotNull(viewModel.uiState.value.content)
            val days = listOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY)
            assertEquals(days, content.dietWeek.map { it.dayOfWeek })
            assertEquals(days, content.workoutWeek.map { it.dayOfWeek })
            assertEquals(listOf(WEDNESDAY), content.dietWeek.filter { it.isToday }.map { it.dayOfWeek })
            assertEquals(listOf(WEDNESDAY), content.workoutWeek.filter { it.isToday }.map { it.dayOfWeek })
        }
    }

    @Test
    fun dietWeekShowsAchievedMissedAndTodayInProgress() {
        runTest {
            // 월 달성, 화 놓침, 수 달성, 오늘 목요일
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.afterMiss))
            advanceUntilIdle()

            val dietWeek = checkNotNull(viewModel.uiState.value.content).dietWeek
            assertEquals(
                listOf(DayMark.DONE, DayMark.MISSED, DayMark.DONE, DayMark.IN_PROGRESS, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY),
                dietWeek.map { it.mark },
            )
        }
    }

    @Test
    fun workoutWeekShowsWorkoutDaysAndRestDaysAsEmpty() {
        runTest {
            // 월·수(오늘) 운동, 화는 쉰 날
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.ongoing))
            advanceUntilIdle()

            val workoutWeek = checkNotNull(viewModel.uiState.value.content).workoutWeek
            assertEquals(
                listOf(DayMark.DONE, DayMark.EMPTY, DayMark.DONE, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY, DayMark.EMPTY),
                workoutWeek.map { it.mark },
            )
        }
    }

    @Test
    fun workoutTodayIsInProgressBeforeWorkingOut() {
        runTest {
            // 오늘 목요일, 이번 주에는 화요일만 운동
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.afterMiss))
            advanceUntilIdle()

            val today = checkNotNull(viewModel.uiState.value.content).workoutWeek.single { it.isToday }
            assertEquals(DayOfWeek.THURSDAY, today.dayOfWeek)
            assertEquals(DayMark.IN_PROGRESS, today.mark)
        }
    }
}
