package com.nyamnyam.feature.workout.ui.recordlist

import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** 플랜 S15P31E101-117 T14-T16. 오늘은 2026-10-28(한국)로 고정한다 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutRecordListViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = Clock.fixed(Instant.parse("2026-10-28T01:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val record =
        WorkoutRecordSummary(
            "a",
            null,
            "상체 A",
            Instant.parse("2026-10-27T10:00:00Z"),
            Instant.parse("2026-10-27T11:00:00Z"),
            WorkoutSessionState.PENDING_UPLOAD,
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
    fun movesBetweenMonthsAndStopsAtCurrentMonth() =
        runTest {
            val repository = FakeWorkoutRecordRepository()
            val viewModel = WorkoutRecordListViewModel(repository, clock)

            viewModel.onResume()
            advanceUntilIdle()
            assertEquals(YearMonth.of(2026, 10), viewModel.uiState.value.month)
            assertFalse(viewModel.uiState.value.canGoNext)

            viewModel.onNextMonth()
            viewModel.onPreviousMonth()
            advanceUntilIdle()

            assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 9)), repository.months)
            assertEquals(YearMonth.of(2026, 9), viewModel.uiState.value.month)
            assertTrue(viewModel.uiState.value.canGoNext)
        }

    @Test
    fun offlineShowsLocalRecordsWithBanner() =
        runTest {
            val repository = FakeWorkoutRecordRepository(records = { WorkoutRecordList(listOf(record), ServerRecordStatus.OFFLINE) })
            val viewModel = WorkoutRecordListViewModel(repository, clock)

            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(record), state.items)
            assertEquals(ServerRecordStatus.OFFLINE, state.server)
            assertFalse(state.isEmpty)
            assertFalse(state.isError)
        }

    /** 리뷰 F1. 연결이 없고 폰 기록도 없으면 빈 상태가 아니라 조회 실패이고, 연결이 돌아온 뒤 다시 시도하면 서버 기록이 보인다 */
    @Test
    fun offlineWithoutRecordsIsErrorAndRetrySucceeds() =
        runTest {
            val repository = FakeWorkoutRecordRepository(records = { WorkoutRecordList(emptyList(), ServerRecordStatus.OFFLINE) })
            val viewModel = WorkoutRecordListViewModel(repository, clock)

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isError)
            assertFalse(viewModel.uiState.value.isEmpty)

            repository.records = { WorkoutRecordList(listOf(record), ServerRecordStatus.LOADED) }
            viewModel.onRetry()
            advanceUntilIdle()
            assertEquals(listOf(record), viewModel.uiState.value.items)
            assertEquals(ServerRecordStatus.LOADED, viewModel.uiState.value.server)
            assertFalse(viewModel.uiState.value.isError)
        }

    @Test
    fun emptyAndErrorStatesAndRetry() =
        runTest {
            val repository = FakeWorkoutRecordRepository()
            val viewModel = WorkoutRecordListViewModel(repository, clock)

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isEmpty)

            repository.records = { WorkoutRecordList(emptyList(), ServerRecordStatus.FAILED) }
            viewModel.onRetry()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isError)
            assertFalse(viewModel.uiState.value.isEmpty)

            repository.records = { WorkoutRecordList(listOf(record), ServerRecordStatus.LOADED) }
            viewModel.onRetry()
            advanceUntilIdle()
            assertEquals(listOf(record), viewModel.uiState.value.items)
            assertEquals(3, repository.months.size)
        }
}
