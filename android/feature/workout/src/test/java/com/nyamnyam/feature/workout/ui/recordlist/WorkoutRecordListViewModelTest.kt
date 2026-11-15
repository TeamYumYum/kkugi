package com.nyamnyam.feature.workout.ui.recordlist

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.model.GoalHistoryWeek
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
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
import java.time.LocalDate
import java.time.ZoneId

/**
 * 플랜 S15P31E101-117 T14-T16과 S15P31E101-644 T21-T24·T28-T31.
 * 오늘은 기본 2026-10-28(수, 한국)이다. 앞 구간을 읽는 테스트는 기록 하한(2026-01-01)보다 1년 넘게 뒤인 2028-10-25(수)를 쓴다
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutRecordListViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = MutableClock(Instant.parse("2026-10-28T01:00:00Z"))
    private val weekly = FakeWeeklyWorkoutRepository(history = { throw ApiException(null, ApiException.NETWORK, "offline") })
    private val record = summary("a", "2026-10-27T11:00:00Z")
    private val recent = summary("recent", "2028-10-24T11:00:00Z")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** T21. 첫 구간은 이번 주를 포함한 52주이고, 더 보기는 그 앞 52주(364일)다 */
    @Test
    fun loadsFiftyTwoWeeksThenOlderPage() =
        runTest {
            clock.now = Instant.parse("2028-10-25T01:00:00Z")
            val repository = FakeWorkoutRecordRepository(records = { _, _ -> loaded(recent) })
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.canLoadMore)

            repository.records = { _, _ -> loaded(summary("old", "2027-06-01T01:00:00Z")) }
            viewModel.onLoadMore()
            advanceUntilIdle()

            assertEquals(
                listOf(
                    LocalDate.parse("2027-11-01") to LocalDate.parse("2028-10-25"),
                    LocalDate.parse("2026-11-02") to LocalDate.parse("2027-10-31"),
                ),
                repository.ranges,
            )
            assertEquals(
                listOf("recent", "old"),
                viewModel.uiState.value.items
                    .map { it.clientId },
            )
            assertTrue(viewModel.uiState.value.canLoadMore)
        }

    /** T22(리뷰 R2 F2로 바뀜). 앞 구간이 비어도 기록 하한 전이면 더 보기를 남기고, 하한까지 읽으면 감춘다 */
    @Test
    fun loadMoreStopsAtRecordFloor() =
        runTest {
            clock.now = Instant.parse("2028-10-25T01:00:00Z")
            val repository = FakeWorkoutRecordRepository(records = { _, _ -> loaded(recent) })
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)
            viewModel.onResume()
            advanceUntilIdle()

            repository.records = { _, _ -> loaded() }
            viewModel.onLoadMore()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.canLoadMore)

            viewModel.onLoadMore()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.canLoadMore)
            assertEquals(LocalDate.parse("2025-11-03"), repository.ranges.last().first)
            assertEquals(
                listOf("recent"),
                viewModel.uiState.value.items
                    .map { it.clientId },
            )
        }

    /** T28(리뷰 R2 F2). 첫 구간이 비었어도 더 앞을 읽을 수 있으면 빈 상태에서 더 보기를 쓸 수 있다. 지금은 하한 안이라 더 볼 것이 없다 */
    @Test
    fun emptyFirstRangeStillAllowsOlderRecordsBeforeFloor() =
        runTest {
            clock.now = Instant.parse("2028-10-25T01:00:00Z")
            val repository = FakeWorkoutRecordRepository()
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)
            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isEmpty)
            assertTrue(viewModel.uiState.value.canLoadMore)

            repository.records = { _, _ -> loaded(summary("old", "2027-06-01T01:00:00Z")) }
            viewModel.onLoadMore()
            advanceUntilIdle()
            assertEquals(
                listOf("old"),
                viewModel.uiState.value.items
                    .map { it.clientId },
            )

            clock.now = Instant.parse("2026-10-28T01:00:00Z")
            val now = WorkoutRecordListViewModel(FakeWorkoutRecordRepository(), weekly, clock)
            now.onResume()
            advanceUntilIdle()
            assertTrue(now.uiState.value.isEmpty)
            assertFalse(now.uiState.value.canLoadMore)
        }

    /** T29(리뷰 R1 F3). 더 보기 뒤 돌아오면 첫 구간만 다시 읽고, 앞 구간은 겹침 없이 남으며 더 보기도 유지된다 */
    @Test
    fun resumeAfterLoadMoreKeepsOlderRange() =
        runTest {
            clock.now = Instant.parse("2028-10-25T01:00:00Z")
            val repository = FakeWorkoutRecordRepository(records = { _, _ -> loaded(recent) })
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)
            viewModel.onResume()
            advanceUntilIdle()
            repository.records = { _, _ -> loaded(summary("old", "2027-06-01T01:00:00Z")) }
            viewModel.onLoadMore()
            advanceUntilIdle()

            repository.records = { _, _ -> loaded(recent.copy(state = WorkoutSessionState.SAVED)) }
            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf("recent", "old"), state.items.map { it.clientId })
            assertEquals(WorkoutSessionState.SAVED, state.items.first().state)
            assertTrue(state.canLoadMore)
            assertEquals(LocalDate.parse("2027-11-01") to LocalDate.parse("2028-10-25"), repository.ranges.last())
        }

    /** T30(리뷰 R1 F2·R2 F5). 날이 바뀐 뒤 돌아오면 오늘과 조회 끝 날짜가 새 날짜다 */
    @Test
    fun resumeRecomputesToday() =
        runTest {
            val repository = FakeWorkoutRecordRepository(records = { _, _ -> loaded(record) })
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)
            viewModel.onResume()
            advanceUntilIdle()

            clock.now = Instant.parse("2026-11-02T01:00:00Z")
            viewModel.onResume()
            advanceUntilIdle()

            assertEquals(LocalDate.parse("2026-11-02"), viewModel.uiState.value.today)
            assertEquals(LocalDate.parse("2025-11-10") to LocalDate.parse("2026-11-02"), repository.ranges.last())
            assertEquals(
                1,
                viewModel.uiState.value.weeks
                    .single()
                    .weeksAgo,
            )
        }

    /** T31(리뷰 R2 F4). 앞 구간의 서버 기록을 읽지 못하면 폰 기록이 있어도 붙이지 않고 실패를 알리며, 다시 누르면 같은 구간을 읽는다 */
    @Test
    fun olderRangeServerFailureShowsMoreFailedAndRetriesSameRange() =
        runTest {
            clock.now = Instant.parse("2028-10-25T01:00:00Z")
            val repository = FakeWorkoutRecordRepository(records = { _, _ -> loaded(recent) })
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)
            viewModel.onResume()
            advanceUntilIdle()

            repository.records =
                { _, _ -> WorkoutRecordList(listOf(summary("local-old", "2027-06-01T01:00:00Z")), ServerRecordStatus.FAILED) }
            viewModel.onLoadMore()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.moreFailed)
            assertEquals(
                listOf("recent"),
                viewModel.uiState.value.items
                    .map { it.clientId },
            )

            repository.records =
                { _, _ -> loaded(summary("local-old", "2027-06-01T01:00:00Z"), summary("server-old", "2027-05-01T01:00:00Z")) }
            viewModel.onLoadMore()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.moreFailed)
            assertEquals(
                listOf("recent", "local-old", "server-old"),
                viewModel.uiState.value.items
                    .map { it.clientId },
            )
            assertEquals(repository.ranges[1], repository.ranges[2])
        }

    /** T23(리뷰 R1 F1로 바뀜). 지난 주 목표·판정은 이력, 이번 주는 목표 조회의 목표와 진행 판정에서 오고, 둘 다 실패해도 목록은 보인다 */
    @Test
    fun goalsFromHistoryAndGoalAndFailureLeavesNull() =
        runTest {
            val repository = FakeWorkoutRecordRepository(records = { _, _ -> loaded(record) })
            weekly.history = {
                WeeklyGoalHistory(
                    LocalDate.parse("2026-10-28"),
                    listOf(
                        GoalHistoryWeek(LocalDate.parse("2026-10-19"), achieved = true, targetCount = 3),
                        GoalHistoryWeek(LocalDate.parse("2026-10-26"), achieved = null, targetCount = null),
                    ),
                )
            }
            weekly.goal = { FakeWeeklyWorkoutRepository.configured(thisWeek = 4, nextWeek = 4, counted = 4, achieved = true) }
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)

            viewModel.onResume()
            advanceUntilIdle()
            assertEquals(
                mapOf(
                    LocalDate.parse("2026-10-19") to RecordWeekGoal(3, true),
                    LocalDate.parse("2026-10-26") to RecordWeekGoal(4, true, counted = 4),
                ),
                viewModel.uiState.value.goals,
            )

            val failing =
                FakeWeeklyWorkoutRepository(
                    goal = { throw ApiException(null, ApiException.NETWORK, "offline") },
                    history = { throw ApiException(null, ApiException.NETWORK, "offline") },
                )
            val offline = WorkoutRecordListViewModel(repository, failing, clock)
            offline.onResume()
            advanceUntilIdle()
            assertEquals(emptyMap<LocalDate, RecordWeekGoal>(), offline.uiState.value.goals)
            assertEquals(listOf(record), offline.uiState.value.items)
            assertEquals(
                null,
                offline.uiState.value.weeks
                    .single()
                    .target,
            )
        }

    @Test
    fun offlineShowsLocalRecordsWithBanner() =
        runTest {
            val repository =
                FakeWorkoutRecordRepository(records = {
                    _,
                    _,
                    ->
                    WorkoutRecordList(listOf(record), ServerRecordStatus.OFFLINE)
                })
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)

            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(record), state.items)
            assertEquals(ServerRecordStatus.OFFLINE, state.server)
            assertFalse(state.isEmpty)
            assertFalse(state.isError)
        }

    /** S15P31E101-117 리뷰 F1. 연결이 없고 폰 기록도 없으면 빈 상태가 아니라 조회 실패이고, 다시 시도하면 서버 기록이 보인다 */
    @Test
    fun offlineWithoutRecordsIsErrorAndRetrySucceeds() =
        runTest {
            val repository = FakeWorkoutRecordRepository(records = { _, _ -> WorkoutRecordList(emptyList(), ServerRecordStatus.OFFLINE) })
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isError)
            assertFalse(viewModel.uiState.value.isEmpty)

            repository.records = { _, _ -> loaded(record) }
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
            val viewModel = WorkoutRecordListViewModel(repository, weekly, clock)

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isEmpty)
            assertFalse(viewModel.uiState.value.canLoadMore)

            repository.records = { _, _ -> WorkoutRecordList(emptyList(), ServerRecordStatus.FAILED) }
            viewModel.onRetry()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isError)
            assertFalse(viewModel.uiState.value.isEmpty)

            repository.records = { _, _ -> loaded(record) }
            viewModel.onRetry()
            advanceUntilIdle()
            assertEquals(listOf(record), viewModel.uiState.value.items)
            assertEquals(3, repository.ranges.size)
        }

    private fun loaded(vararg items: WorkoutRecordSummary) = WorkoutRecordList(items.toList(), ServerRecordStatus.LOADED)

    private fun summary(
        id: String,
        endedAt: String,
    ) = WorkoutRecordSummary(
        id,
        null,
        "상체 A",
        Instant.parse(endedAt).minusSeconds(3600),
        Instant.parse(endedAt),
        WorkoutSessionState.PENDING_UPLOAD,
    )

    /** 테스트 중에 시각을 옮길 수 있는 한국 시계 */
    private class MutableClock(
        var now: Instant,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Asia/Seoul")

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = now
    }
}
