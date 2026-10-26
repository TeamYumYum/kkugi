package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.FakeGrowthRepository
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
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

@OptIn(ExperimentalCoroutinesApi::class)
class StreakDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun loadsCurrentAndBestRecords() =
        runTest {
            val summary = GrowthSamples.ongoing.copy(dietStreak = DietStreak(0, 12, emptyMap()), workoutStreak = WorkoutStreak(2, 4, null))
            val viewModel = StreakDetailViewModel(FakeGrowthRepository(summary = summary))
            advanceUntilIdle()

            val content = checkNotNull(viewModel.uiState.value.content)
            assertEquals(0, content.dietCurrent)
            assertEquals(12, content.dietBest)
            assertEquals(2, content.workoutCurrent)
            assertEquals(4, content.workoutBest)
            assertFalse(viewModel.uiState.value.isLoading)
            assertFalse(viewModel.uiState.value.hasError)
        }

    @Test
    fun loadingFailureAndRetry() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeGrowthRepository(gate = gate, error = IOException("network"))
            val viewModel = StreakDetailViewModel(repository)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.content)

            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.hasError)
            assertFalse(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.content)

            repository.error = null
            viewModel.onRefresh()
            advanceUntilIdle()
            assertNotNull(viewModel.uiState.value.content)
            assertFalse(viewModel.uiState.value.hasError)
        }

    @Test
    fun refreshFailureKeepsPreviousRecords() =
        runTest {
            val repository = FakeGrowthRepository()
            val viewModel = StreakDetailViewModel(repository)
            advanceUntilIdle()
            val original = viewModel.uiState.value.content

            repository.error = IOException("network")
            viewModel.onRefresh()
            advanceUntilIdle()

            assertEquals(original, viewModel.uiState.value.content)
            assertTrue(viewModel.uiState.value.hasError)
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun cancelledRefreshDoesNotBecomeError() =
        runTest {
            val repository = FakeGrowthRepository(gate = CompletableDeferred())
            val viewModel = StreakDetailViewModel(repository)
            advanceUntilIdle()

            repository.gate = null
            viewModel.onRefresh()
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.content)
            assertFalse(viewModel.uiState.value.hasError)
            assertFalse(viewModel.uiState.value.isLoading)
        }
}
