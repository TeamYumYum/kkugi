package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.FakeHomeRepository
import com.nyamnyam.feature.home.data.HomeRepository
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import com.nyamnyam.feature.home.ui.notification.FakeNotificationRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class HomeWeekViewModelTest {
    private val today = LocalDate.parse("2026-10-21")
    private val at = Instant.parse("2026-10-21T03:05:00Z")

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun cleanup() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadsOptionalWeeklyValues() =
        runTest {
            val repository =
                object : HomeRepository by FakeHomeRepository() {
                    override suspend fun loadDietWeek() = HomeDietWeek(today, mapOf(today.minusDays(1) to true), at)

                    override suspend fun loadWorkoutWeek() = HomeWorkoutWeek(today.minusDays(2), 2, 3, at)
                }
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertEquals(
                2,
                viewModel.uiState.value.workoutWeek
                    ?.countedCount,
            )
            assertEquals(
                true,
                viewModel.uiState.value.dietWeek
                    ?.judgments
                    ?.get(today.minusDays(1)),
            )
            assertFalse(viewModel.uiState.value.weeklySummaryError)
        }

    @Test
    fun optionalFailurePreservesIndependentHomeValues() =
        runTest {
            val repository =
                object : HomeRepository by FakeHomeRepository() {
                    override suspend fun loadDietWeek(): HomeDietWeek = error("optional source failed")

                    override suspend fun loadWorkoutWeek() = HomeWorkoutWeek(today.minusDays(2), 2, 3, at)
                }
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            val state = viewModel.uiState.value
            assertEquals(7, state.streaks?.dietDays)
            assertEquals(1280, state.calorie?.intakeKcal)
            assertEquals(2, state.workoutWeek?.countedCount)
            assertNull(state.dietWeek)
            assertTrue(state.weeklySummaryError)
            assertFalse(state.hasError)
            assertFalse(state.isOffline)
        }

    @Test
    fun optionalSlowSourceDoesNotDelayMainHome() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository =
                object : HomeRepository by FakeHomeRepository() {
                    override suspend fun loadDietWeek(): HomeDietWeek {
                        gate.await()
                        return HomeDietWeek(today, emptyMap(), at)
                    }
                }
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(
                7,
                viewModel.uiState.value.streaks
                    ?.dietDays,
            )
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                today,
                viewModel.uiState.value.dietWeek
                    ?.today,
            )
        }

    /** 주간 조회가 늦는 동안 당겨서 새로고침하면 스트릭·칼로리를 다시 부르고, 표시도 그 조회가 끝나면 꺼진다(리뷰 F1) */
    @Test
    fun refreshWhileWeeklySourceIsSlowReloadsMainHomeAndStopsIndicator() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            var streakCalls = 0
            val fake = FakeHomeRepository()
            val repository =
                object : HomeRepository by fake {
                    override suspend fun loadStreaks() = fake.loadStreaks().also { streakCalls++ }

                    override suspend fun loadDietWeek(): HomeDietWeek {
                        gate.await()
                        return HomeDietWeek(today, emptyMap(), at)
                    }
                }
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertEquals(1, streakCalls)

            viewModel.onRefresh()
            advanceUntilIdle()

            assertEquals(2, streakCalls)
            assertFalse(viewModel.uiState.value.isRefreshing)

            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isRefreshing)
            assertEquals(
                today,
                viewModel.uiState.value.dietWeek
                    ?.today,
            )
        }
}
