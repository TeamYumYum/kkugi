package com.nyamnyam.feature.meal.ui.mealedit

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class MealDeleteViewModelTest {
    private fun test(block: suspend TestScope.() -> Unit) =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun deleteSucceedsOnlyAfterResponseAndIgnoresDuplicateTaps() =
        test {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMealMutationRepository().apply { delete = { gate.await() } }
            val viewModel = MealDeleteViewModel(repository, TestClock())

            viewModel.delete()
            viewModel.start(42)
            advanceUntilIdle()
            assertEquals(0, repository.deleteCalls)
            val ready = viewModel.uiState.value
            assertEquals(MealDeleteStatus.READY, ready.status)
            assertEquals(MealType.LUNCH, ready.mealType)
            assertEquals(BigDecimal("640"), ready.totalKcal)

            viewModel.delete()
            viewModel.delete()
            advanceUntilIdle()
            viewModel.delete()
            assertEquals(1, repository.deleteCalls)
            assertTrue(viewModel.uiState.value.isDeleting)
            assertFalse(viewModel.uiState.value.deleted)

            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.deleted)

            // 화면 회전으로 같은 식사로 다시 열려도 다시 읽지 않는다
            viewModel.start(42)
            assertEquals(1, repository.loadCalls)
        }

    @Test
    fun failureKeepsDialogWithoutRetrying() =
        test {
            val repository = FakeMealMutationRepository().apply { delete = { throw ApiException(null, ApiException.NETWORK) } }
            val viewModel = MealDeleteViewModel(repository, TestClock())
            viewModel.start(42)
            advanceUntilIdle()

            viewModel.delete()
            advanceUntilIdle()
            val state = viewModel.uiState.value
            assertEquals(MealDeleteStatus.READY, state.status)
            assertFalse(state.deleted)
            assertFalse(state.isDeleting)
            assertTrue(state.error!!.contains("인터넷"))
            assertEquals(1, repository.deleteCalls)

            repository.delete = { throw ApiException(409, "MEAL_PAST_DAY_LOCKED") }
            viewModel.delete()
            advanceUntilIdle()
            assertEquals(MealDeleteStatus.LOCKED, viewModel.uiState.value.status)
        }

    @Test
    fun pastDayAndMidnightBlockRequest() =
        test {
            val past = FakeMealMutationRepository(todayMeal(LocalDateTime.parse("2026-10-25T23:59:00")))
            val pastViewModel = MealDeleteViewModel(past, TestClock())
            pastViewModel.start(42)
            advanceUntilIdle()
            assertEquals(MealDeleteStatus.LOCKED, pastViewModel.uiState.value.status)
            pastViewModel.delete()
            advanceUntilIdle()
            assertEquals(0, past.deleteCalls)

            val clock = TestClock()
            val repository = FakeMealMutationRepository()
            val viewModel = MealDeleteViewModel(repository, clock)
            viewModel.start(42)
            advanceUntilIdle()
            clock.now = LocalDateTime.parse("2026-10-27T00:00:00")
            viewModel.delete()
            advanceUntilIdle()
            assertEquals(MealDeleteStatus.LOCKED, viewModel.uiState.value.status)
            assertEquals(0, repository.deleteCalls)
        }

    @Test
    fun cancelThenReopenReloadsChangedMeal() =
        test {
            val repository = FakeMealMutationRepository()
            val viewModel = MealDeleteViewModel(repository, TestClock())
            viewModel.start(42)
            advanceUntilIdle()
            repository.delete = { throw ApiException(null, ApiException.NETWORK) }
            viewModel.delete()
            advanceUntilIdle()
            assertTrue(viewModel.onDismissed())

            // 취소한 뒤 식사를 고치고 다시 열면 고친 내용을 새로 읽고, 이전 오류는 남지 않는다
            repository.meal = todayMeal().copy(mealType = "DINNER", items = todayMeal().items.take(1), totalKcal = BigDecimal("560"))
            viewModel.start(42)
            assertEquals(MealDeleteStatus.LOADING, viewModel.uiState.value.status)
            advanceUntilIdle()
            val reopened = viewModel.uiState.value
            assertEquals(2, repository.loadCalls)
            assertEquals(MealType.DINNER, reopened.mealType)
            assertEquals(listOf("비빔밥"), reopened.foodNames)
            assertEquals(BigDecimal("560"), reopened.totalKcal)
            assertEquals(null, reopened.error)
        }

    @Test
    fun dismissIsBlockedWhileDeleting() =
        test {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMealMutationRepository().apply { delete = { gate.await() } }
            val viewModel = MealDeleteViewModel(repository, TestClock())
            viewModel.start(42)
            advanceUntilIdle()
            viewModel.delete()
            advanceUntilIdle()

            assertFalse(viewModel.onDismissed())
            assertTrue(viewModel.uiState.value.isDeleting)
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.deleted)
        }

    @Test
    fun goneMealIsTreatedAsAlreadyDeleted() =
        test {
            val repository = FakeMealMutationRepository().apply { loadFailure = ApiException(404, "NOT_FOUND") }
            val viewModel = MealDeleteViewModel(repository, TestClock())
            viewModel.start(42)
            advanceUntilIdle()
            assertEquals(MealDeleteStatus.GONE, viewModel.uiState.value.status)
            assertEquals(0, repository.deleteCalls)
        }
}
