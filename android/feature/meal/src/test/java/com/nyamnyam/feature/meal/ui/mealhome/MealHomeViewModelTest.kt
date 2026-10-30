package com.nyamnyam.feature.meal.ui.mealhome

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.FakeMealRepository
import com.nyamnyam.feature.meal.data.FakeMealRepository.Companion.meal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 플랜 S15P31E101-249의 인수 테스트 T3에서 T11까지. ViewModel은 Hilt 없이 생성자로 만든다(ADR-06).
 * 시계는 한국 시간 2026-10-26(월) 09:00에 고정한다. UTC로는 10-26 00:00이다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MealHomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 10, 26)
    private val clock = Clock.fixed(Instant.parse("2026-10-26T00:00:00Z"), ZoneOffset.UTC)
    private val repository = FakeMealRepository()

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) = MealHomeViewModel(repository, saved, clock)

    @Test
    fun loadsTodayOnStart() =
        runTest {
            repository.meals[today] = listOf(meal(1, "BREAKFAST"), meal(2, "LUNCH"))

            val viewModel = viewModel()
            assertTrue(viewModel.uiState.value.isLoading)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(today, state.selectedDate)
            assertTrue(state.isToday)
            assertFalse(state.isLoading)
            assertEquals(listOf(1L, 2L), state.day!!.meals.map { it.id })
            assertEquals(listOf("BREAKFAST", "LUNCH"), state.groups.map { it.mealType })
            assertEquals(listOf(today), repository.requests)
        }

    @Test
    fun selectingPastDateLoadsThatDay() =
        runTest {
            val past = LocalDate.of(2026, 10, 20)
            repository.meals[past] = listOf(meal(7))
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.onDateSelected(past)
            assertNull(viewModel.uiState.value.day)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(past, state.selectedDate)
            assertFalse(state.isToday)
            assertEquals(listOf(7L), state.day!!.meals.map { it.id })
            assertEquals(listOf(today, past), repository.requests)
        }

    @Test
    fun futureDateIsIgnored() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.onDateSelected(today.plusDays(1))
            viewModel.onNextWeek()
            advanceUntilIdle()

            assertEquals(today, viewModel.uiState.value.selectedDate)
            assertFalse(viewModel.uiState.value.canGoNextWeek)
            assertEquals(listOf(today), repository.requests)
        }

    @Test
    fun weekNavigationStopsAtToday() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.onPreviousWeek()
            assertEquals(LocalDate.of(2026, 10, 19), viewModel.uiState.value.selectedDate)
            viewModel.onDateSelected(LocalDate.of(2026, 10, 25))
            viewModel.onNextWeek()

            // 10-25(일)의 다음 주 같은 요일은 11-01이지만 오늘(10-26)을 넘지 않는다
            assertEquals(today, viewModel.uiState.value.selectedDate)
            viewModel.onPreviousWeek()
            viewModel.onToday()
            assertEquals(today, viewModel.uiState.value.selectedDate)
        }

    @Test
    fun emptyDayShowsEmpty() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.day!!.meals.isEmpty())
            assertTrue(state.groups.isEmpty())
            assertNull(state.failure)
            assertEquals(
                0,
                state.day!!
                    .total.kcal
                    .signum(),
            )
        }

    @Test
    fun failureThenRetry() =
        runTest {
            repository.failures[today] = ApiException(status = null, code = ApiException.NETWORK)
            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(MealHomeFailure.NETWORK, viewModel.uiState.value.failure)
            assertNull(viewModel.uiState.value.day)
            assertFalse(viewModel.uiState.value.isLoading)

            repository.failures.clear()
            repository.meals[today] = listOf(meal(3))
            viewModel.onRetry()
            assertTrue(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.failure)
            advanceUntilIdle()

            assertEquals(
                listOf(3L),
                viewModel.uiState.value.day!!
                    .meals
                    .map { it.id },
            )
        }

    @Test
    fun serverErrorIsOtherFailure() =
        runTest {
            repository.failures[today] = ApiException(status = 500, code = "INTERNAL_ERROR")
            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(MealHomeFailure.OTHER, viewModel.uiState.value.failure)
        }

    @Test
    fun lateResponseOfPreviousDateIsDropped() =
        runTest {
            val slow = LocalDate.of(2026, 10, 25)
            val fast = LocalDate.of(2026, 10, 24)
            repository.meals[slow] = listOf(meal(25))
            repository.meals[fast] = listOf(meal(24))
            val viewModel = viewModel()
            advanceUntilIdle()
            val gate = CompletableDeferred<Unit>()
            repository.gates[slow] = gate

            viewModel.onDateSelected(slow)
            advanceUntilIdle()
            viewModel.onDateSelected(fast)
            gate.complete(Unit)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(fast, state.selectedDate)
            assertEquals(fast, state.day!!.date)
            assertEquals(listOf(24L), state.day!!.meals.map { it.id })
        }

    @Test
    fun resumeReloadsSelectedDate() =
        runTest {
            repository.meals[today] = listOf(meal(1))
            val viewModel = viewModel()
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(1, repository.requests.size)

            // 식사를 저장하고 식단 탭으로 돌아온 경우
            repository.meals[today] = listOf(meal(1), meal(2, "DINNER"))
            viewModel.onResumed()
            assertFalse("보이던 목록을 지우지 않는다", viewModel.uiState.value.isLoading)
            advanceUntilIdle()

            assertEquals(
                listOf(1L, 2L),
                viewModel.uiState.value.day!!
                    .meals
                    .map { it.id },
            )
            assertEquals(2, repository.requests.size)
        }

    @Test
    fun refreshFailureKeepsShownMeals() =
        runTest {
            repository.meals[today] = listOf(meal(1))
            val viewModel = viewModel()
            viewModel.onResumed()
            advanceUntilIdle()

            repository.failures[today] = ApiException(status = null, code = ApiException.NETWORK)
            viewModel.onResumed()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(1L), state.day!!.meals.map { it.id })
            assertNull(state.failure)
            assertEquals(MealHomeEvent.RefreshFailed(MealHomeFailure.NETWORK), viewModel.events.first())
        }

    @Test
    fun selectedDateRestoredFromSavedState() =
        runTest {
            val past = LocalDate.of(2026, 10, 20)
            val viewModel = viewModel(SavedStateHandle(mapOf("selectedDate" to past.toString())))
            advanceUntilIdle()

            assertEquals(past, viewModel.uiState.value.selectedDate)
            assertEquals(listOf(past), repository.requests)
        }

    @Test
    fun selectedDateIsSavedAndFutureRestoreFallsBackToToday() =
        runTest {
            val saved = SavedStateHandle()
            val viewModel = viewModel(saved)
            viewModel.onDateSelected(LocalDate.of(2026, 10, 21))
            assertEquals("2026-10-21", saved.get<String>("selectedDate"))

            val restored = viewModel(SavedStateHandle(mapOf("selectedDate" to "2026-10-30")))
            assertEquals(today, restored.uiState.value.selectedDate)
        }

    // 플랜 S15P31E101-402의 인수 테스트 T1에서 T6까지. 오프라인이면 "기록하기"를 막는다(REQ-MEAL-13)

    @Test
    fun networkFailureMakesRecordUnavailable() =
        runTest {
            repository.failures[today] = ApiException(status = null, code = ApiException.NETWORK)
            val viewModel = viewModel()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isOffline)
            assertTrue(viewModel.uiState.value.isRecordUnavailable)
        }

    @Test
    fun serverErrorKeepsRecordAvailable() =
        runTest {
            repository.failures[today] = ApiException(status = 500, code = "INTERNAL_ERROR")
            val viewModel = viewModel()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isOffline)
            assertFalse(viewModel.uiState.value.isRecordUnavailable)
        }

    @Test
    fun reloadSuccessRestoresRecord() =
        runTest {
            repository.failures[today] = ApiException(status = null, code = ApiException.NETWORK)
            val viewModel = viewModel()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isRecordUnavailable)

            repository.failures.clear()
            viewModel.onRetry()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isOffline)
            assertFalse(viewModel.uiState.value.isRecordUnavailable)
        }

    @Test
    fun refreshNetworkFailureMakesRecordUnavailable() =
        runTest {
            repository.meals[today] = listOf(meal(1))
            val viewModel = viewModel()
            viewModel.onResumed()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isRecordUnavailable)

            repository.failures[today] = ApiException(status = null, code = ApiException.NETWORK)
            viewModel.onResumed()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(1L), state.day!!.meals.map { it.id })
            assertTrue(state.isRecordUnavailable)
        }

    @Test
    fun recordClickWhileOfflineSendsReasonNotNavigation() =
        runTest {
            repository.failures[today] = ApiException(status = null, code = ApiException.NETWORK)
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.onRecordClicked()

            val events = mutableListOf<MealHomeEvent>()
            val collector = launch { viewModel.events.toList(events) }
            advanceUntilIdle()
            collector.cancel()
            assertEquals(listOf<MealHomeEvent>(MealHomeEvent.RecordUnavailable), events)
        }

    @Test
    fun recordClickWhileOnlineNavigates() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.onRecordClicked()

            assertEquals(MealHomeEvent.NavigateToSearch, viewModel.events.first())
        }
}
