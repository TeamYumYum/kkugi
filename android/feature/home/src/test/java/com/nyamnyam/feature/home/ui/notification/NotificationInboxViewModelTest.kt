package com.nyamnyam.feature.home.ui.notification

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.HomeNotificationPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

/** 플랜 S15P31E101-615 T5~T10. ViewModel은 Hilt 없이 생성자로 만들고 가짜 저장소를 넘긴다(ADR-06) */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationInboxViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private val report =
        notification(
            12,
            "2026-11-09T09:00:00+09:00",
            type = HomeNotification.TYPE_WEEKLY_REPORT,
            data = mapOf(HomeNotification.DATA_WEEK_START_DATE to "2026-11-02"),
        )
    private val lastMeal = notification(11, "2026-11-08T18:00:00+09:00", type = HomeNotification.TYPE_LAST_MEAL)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // T5
    @Test
    fun loadsFirstPage() =
        runTest(dispatcher) {
            val repository = FakeNotificationRepository(pages = mapOf(0 to HomeNotificationPage(listOf(report, lastMeal), 0, false)))
            val viewModel = NotificationInboxViewModel(repository)
            assertTrue(viewModel.uiState.value.isLoading)

            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertFalse(state.error)
            assertEquals(listOf(12L, 11L), state.items.map { it.id })
            assertFalse(state.hasNext)
        }

    // T6
    @Test
    fun loadsNextPageOnceAndAppends() =
        runTest(dispatcher) {
            val first = (40L downTo 21L).map { notification(it, "2026-11-11T09:00:00+09:00") }
            val repository =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to HomeNotificationPage(first, 0, true),
                            1 to HomeNotificationPage(listOf(notification(20, "2026-11-10T09:00:00+09:00")), 1, false),
                        ),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onLoadMore()
            viewModel.onLoadMore()
            advanceUntilIdle()
            viewModel.onLoadMore()
            advanceUntilIdle()

            assertEquals(listOf(0, 1), repository.pageCalls)
            assertEquals(21, viewModel.uiState.value.items.size)
            assertFalse(viewModel.uiState.value.hasNext)
        }

    @Test
    fun nextPageFailureKeepsListAndAllowsRetry() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to HomeNotificationPage(listOf(report), 0, true),
                            1 to HomeNotificationPage(listOf(lastMeal), 1, false),
                        ),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()
            repository.pageError = ApiException(status = 500, code = ApiException.UNKNOWN)

            viewModel.onLoadMore()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.loadMoreError)
            assertEquals(1, viewModel.uiState.value.items.size)

            repository.pageError = null
            viewModel.onLoadMore()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.loadMoreError)
            assertEquals(
                listOf(12L, 11L),
                viewModel.uiState.value.items
                    .map { it.id },
            )
        }

    // T7, S15P31E101-736 T2. 누른 알림은 읽음으로 남지 않고 목록에서 빠진다
    @Test
    fun clickRemovesItemAndOpensReport() =
        runTest(dispatcher) {
            val repository = FakeNotificationRepository(pages = mapOf(0 to HomeNotificationPage(listOf(report, lastMeal), 0, false)))
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onClick(report)
            advanceUntilIdle()

            assertEquals(
                listOf(11L),
                viewModel.uiState.value.items
                    .map { it.id },
            )
            assertEquals(listOf(12L), repository.readCalls)
            assertEquals(NotificationInboxEvent.OpenWeeklyReport(LocalDate.parse("2026-11-02")), viewModel.events.first())
        }

    @Test
    fun clickOnReadItemDoesNotCallServerAgain() =
        runTest(dispatcher) {
            val read = report.copy(read = true)
            val repository = FakeNotificationRepository(pages = mapOf(0 to HomeNotificationPage(listOf(read), 0, false)))
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onClick(read)
            advanceUntilIdle()

            assertEquals(emptyList<Long>(), repository.readCalls)
            assertEquals(NotificationInboxEvent.OpenWeeklyReport(LocalDate.parse("2026-11-02")), viewModel.events.first())
        }

    // T8
    @Test
    fun readFailureStillNavigates() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages = mapOf(0 to HomeNotificationPage(listOf(report), 0, false)),
                    readError = ApiException(status = 500, code = ApiException.UNKNOWN),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onClick(report)
            advanceUntilIdle()

            assertEquals(NotificationInboxEvent.OpenWeeklyReport(LocalDate.parse("2026-11-02")), viewModel.events.first())
        }

    // T9
    @Test
    fun lastMealGoesHomeAndUnknownTypeStays() =
        runTest(dispatcher) {
            val unknown = notification(10, "2026-11-08T09:00:00+09:00", type = "SOMETHING_NEW")
            val repository = FakeNotificationRepository(pages = mapOf(0 to HomeNotificationPage(listOf(lastMeal, unknown), 0, false)))
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onClick(lastMeal)
            advanceUntilIdle()
            assertEquals(NotificationInboxEvent.BackToHome, viewModel.events.first())

            viewModel.onClick(unknown)
            advanceUntilIdle()
            assertNull(withTimeoutOrNull(100) { viewModel.events.first() })
            // 모르는 종류도 읽음은 처리한다
            assertEquals(listOf(11L, 10L), repository.readCalls)
        }

    // 리뷰 F1. 홈으로 돌아가는 알림은 읽음 요청이 끝난 뒤에 이동한다. 홈이 돌아와 안 읽은 수를 읽을 때 이미 읽음이어야 점이 사라진다
    @Test
    fun backToHomeWaitsForReadRequest() =
        runTest(dispatcher) {
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val repository =
                FakeNotificationRepository(pages = mapOf(0 to HomeNotificationPage(listOf(lastMeal), 0, false)), readGate = gate)
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()
            val events = mutableListOf<NotificationInboxEvent>()
            val collector = launch { viewModel.events.collect { events += it } }

            viewModel.onClick(lastMeal)
            dispatcher.scheduler.advanceTimeBy(500)
            dispatcher.scheduler.runCurrent()
            assertEquals(emptyList<NotificationInboxEvent>(), events)

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, repository.readsDone)
            assertEquals(listOf(NotificationInboxEvent.BackToHome), events)
            collector.cancel()
        }

    // 리뷰 F1. 읽음 요청이 오래 걸려도 이동을 오래 막지 않는다
    @Test
    fun backToHomeStopsWaitingAfterTimeout() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages = mapOf(0 to HomeNotificationPage(listOf(lastMeal), 0, false)),
                    readGate = kotlinx.coroutines.CompletableDeferred(),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onClick(lastMeal)
            dispatcher.scheduler.advanceTimeBy(NotificationInboxViewModel.READ_WAIT_MILLIS + 1)
            dispatcher.scheduler.runCurrent()

            assertEquals(NotificationInboxEvent.BackToHome, viewModel.events.first())
        }

    // 리뷰 F2. 다시 보낸 알림이 앞 페이지에서 밀려 다음 페이지에 또 오면 한 번만 보인다
    @Test
    fun nextPageSkipsAlreadyShownIds() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to HomeNotificationPage(listOf(report, lastMeal), 0, true),
                            1 to HomeNotificationPage(listOf(lastMeal, notification(9, "2026-11-07T09:00:00+09:00")), 1, false),
                        ),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onLoadMore()
            advanceUntilIdle()

            assertEquals(
                listOf(12L, 11L, 9L),
                viewModel.uiState.value.items
                    .map { it.id },
            )
        }

    // S15P31E101-616. 배지 알림은 성장 탭을 연다
    @Test
    fun badgeOpensGrowth() =
        runTest(dispatcher) {
            val badge = notification(13, "2026-11-10T21:00:00+09:00", type = HomeNotification.TYPE_BADGE)
            val repository = FakeNotificationRepository(pages = mapOf(0 to HomeNotificationPage(listOf(badge), 0, false)))
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onClick(badge)
            advanceUntilIdle()

            assertEquals(NotificationInboxEvent.OpenGrowth, viewModel.events.first())
            assertEquals(listOf(13L), repository.readCalls)
        }

    // T10
    @Test
    fun firstLoadFailureShowsErrorAndRetryRecovers() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(pageError = ApiException(status = null, code = ApiException.NETWORK, cause = IOException("끊김")))
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.error)
            assertTrue(viewModel.uiState.value.isOffline)

            repository.pageError = null
            repository.pages = mapOf(0 to HomeNotificationPage(listOf(report), 0, false))
            viewModel.onRetry()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.error)
            assertEquals(1, viewModel.uiState.value.items.size)
        }

    // S15P31E101-736 T1. 읽은 알림은 보이지 않는다
    @Test
    fun firstPageHidesReadItems() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(pages = mapOf(0 to HomeNotificationPage(listOf(report, lastMeal.copy(read = true)), 0, false)))
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            assertEquals(
                listOf(12L),
                viewModel.uiState.value.items
                    .map { it.id },
            )
        }

    // S15P31E101-736 T3. 첫 페이지가 모두 읽은 알림이면 다음 페이지를 이어 받는다. 화면이 불러오는 중에서 멈추지 않는다
    @Test
    fun allReadFirstPageLoadsNextPage() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to HomeNotificationPage(listOf(report.copy(read = true)), 0, true),
                            1 to HomeNotificationPage(listOf(lastMeal), 1, false),
                        ),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(0, 1), repository.pageCalls)
            assertFalse(state.isLoading)
            assertEquals(listOf(11L), state.items.map { it.id })
            assertFalse(state.hasNext)
        }

    // S15P31E101-736 T4. 모두 읽었으면 빈 상태다
    @Test
    fun allReadPagesShowEmptyState() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to HomeNotificationPage(listOf(report.copy(read = true)), 0, true),
                            1 to HomeNotificationPage(listOf(lastMeal.copy(read = true)), 1, false),
                        ),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isEmpty)
            assertFalse(viewModel.uiState.value.hasNext)
        }

    // S15P31E101-736 T5. 다음 페이지가 모두 읽은 알림이면 한 번의 요청 안에서 그다음 페이지까지 받는다
    @Test
    fun loadMoreSkipsAllReadPage() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to HomeNotificationPage(listOf(report), 0, true),
                            1 to HomeNotificationPage(listOf(lastMeal.copy(read = true)), 1, true),
                            2 to HomeNotificationPage(listOf(notification(9, "2026-11-07T09:00:00+09:00")), 2, false),
                        ),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onLoadMore()
            advanceUntilIdle()

            assertEquals(listOf(0, 1, 2), repository.pageCalls)
            assertEquals(
                listOf(12L, 9L),
                viewModel.uiState.value.items
                    .map { it.id },
            )
            assertFalse(viewModel.uiState.value.isLoadingMore)
            assertFalse(viewModel.uiState.value.hasNext)
        }

    // S15P31E101-736 T6. 누른 알림이 서버에 읽음으로 닿기 전에 다음 페이지로 또 와도 다시 보이지 않는다
    @Test
    fun clickedItemStaysHiddenOnNextPage() =
        runTest(dispatcher) {
            val repository =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to HomeNotificationPage(listOf(report, lastMeal), 0, true),
                            1 to HomeNotificationPage(listOf(lastMeal, notification(9, "2026-11-07T09:00:00+09:00")), 1, false),
                        ),
                    readGate = kotlinx.coroutines.CompletableDeferred(),
                )
            val viewModel = NotificationInboxViewModel(repository)
            advanceUntilIdle()

            viewModel.onClick(lastMeal)
            viewModel.onLoadMore()
            advanceUntilIdle()

            assertEquals(
                listOf(12L, 9L),
                viewModel.uiState.value.items
                    .map { it.id },
            )
        }

    @Test
    fun emptyListIsEmptyState() =
        runTest(dispatcher) {
            val viewModel = NotificationInboxViewModel(FakeNotificationRepository())
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isEmpty)
        }
}
