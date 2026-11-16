package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.FakeHomeRepository
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeLastMealPage
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
import com.nyamnyam.feature.home.data.model.LastMealRefreshBlockedReason
import com.nyamnyam.feature.home.data.model.LastMealRefreshResult
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.ui.notification.FakeNotificationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 마지막 끼니 카드의 5시간 표시와 다시 추천(docs/design/last-meal-recommendation.md 2.1).
 * 시각은 고정한 시계로 정하고, 진행 확인 간격(2초)과 기한(2분), 카드를 거두는 예약은 테스트 디스패처의 가상 시간으로 넘긴다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeLastMealRefreshTest {
    private val dispatcher = StandardTestDispatcher()

    private val date = LocalDate.parse("2026-11-14")

    /** 추천이 온 시각, 한국 시간 17:00 */
    private val arrivedAt = Instant.parse("2026-11-14T08:00:00Z")

    /** 한국 시간 18:00. 카드를 거둘 때(22:00)까지 4시간 남았다 */
    private val at1800 = Clock.fixed(Instant.parse("2026-11-14T09:00:00Z"), ZoneOffset.UTC)

    private fun food(
        id: Long,
        name: String,
    ): HomeLastMealFood {
        val nutrition = HomeMealNutrition(BigDecimal("300"), BigDecimal("40"), BigDecimal("15"), BigDecimal("8"))
        return HomeLastMealFood(id, name, 200, nutrition, nutrition)
    }

    private fun page(
        name: String,
        createdAt: Instant = arrivedAt,
    ) = HomeLastMealPage(createdAt, listOf(food(1, name), food(2, "달걀")), "단백질 보충", false, false, emptyList())

    private fun meal(
        pages: List<HomeLastMealPage> = listOf(page("김밥")),
        refreshRemaining: Int = 3,
        refreshing: Boolean = false,
        lastRefreshResult: LastMealRefreshResult? = null,
        blocked: LastMealRefreshBlockedReason? = null,
    ) = HomeLastMeal(
        status = LastMealStatus.RECOMMENDED,
        hidden = false,
        food = pages.firstOrNull()?.foods?.first(),
        reason = "단백질 보충",
        pages = pages,
        refreshRemaining = refreshRemaining,
        refreshing = refreshing,
        lastRefreshResult = lastRefreshResult,
        refreshBlockedReason = blocked,
        date = date,
    )

    private fun TestScope.start(
        repository: FakeHomeRepository,
        clock: Clock = at1800,
    ): Pair<HomeViewModel, MutableList<HomeEvent>> {
        val viewModel = HomeViewModel(repository, FakeNotificationRepository(), clock)
        val events = mutableListOf<HomeEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect { events += it } }
        runCurrent()
        return viewModel to events
    }

    private fun messages(events: List<HomeEvent>) = events.filterIsInstance<HomeEvent.ShowMessage>().map { it.message }

    @Test
    fun lostAcceptanceAfterResumePollsUntilDoneWithoutAnotherPost() =
        runTest {
            assertLostAcceptanceRecovers(
                error = ApiException(null, ApiException.NETWORK),
                result = meal(pages = listOf(page("김밥"), page("두부")), lastRefreshResult = LastMealRefreshResult.SUGGESTED),
            )
        }

    @Test
    fun lostAcceptanceAfterResumeAnnouncesServerFailureWithoutAnotherPost() =
        runTest {
            assertLostAcceptanceRecovers(
                error = ApiException(null, ApiException.NETWORK),
                result = meal(lastRefreshResult = LastMealRefreshResult.AI_FAILED),
                expectedMessages = listOf(LastMealRefreshTexts.AI_FAILED),
            )
        }

    @Test
    fun lostAcceptanceAfterResumeTimesOutWithoutAnotherPost() =
        runTest {
            assertLostAcceptanceRecovers(
                error = ApiException(null, ApiException.NETWORK),
                result = meal(refreshing = true),
                waitMillis = 120_001,
                expectedMessages = listOf(LastMealRefreshTexts.TIMEOUT),
            )
        }

    @Test
    fun unexpectedAcceptanceErrorAfterResumePollsUntilDoneWithoutAnotherPost() =
        runTest {
            assertLostAcceptanceRecovers(error = IOException("응답 유실"), result = meal())
        }

    private fun TestScope.assertLostAcceptanceRecovers(
        error: Exception,
        result: HomeLastMeal,
        waitMillis: Long = 2_001,
        expectedMessages: List<String> = emptyList(),
    ) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val repository = FakeHomeRepository(lastMeal = meal(), refreshGate = gate, refreshError = error)
        val (viewModel, events) = start(repository)
        viewModel.onResumed()
        viewModel.onLastMealRefresh()
        runCurrent()
        repository.lastMeal = meal(refreshing = true)
        viewModel.onResumed()
        runCurrent()
        assertEquals(2, repository.lastMealCalls)
        assertEquals(
            true,
            viewModel.uiState.value.lastMeal
                ?.refreshing,
        )
        repository.lastMeal = result
        gate.complete(Unit)
        runCurrent()
        viewModel.onLastMealRefresh()
        advanceTimeBy(waitMillis)
        runCurrent()
        assertEquals(
            false,
            viewModel.uiState.value.lastMeal
                ?.refreshing,
        )
        assertEquals(
            true,
            viewModel.uiState.value.lastMeal
                ?.canRefresh,
        )
        assertEquals(
            result.pages,
            viewModel.uiState.value.lastMeal
                ?.pages,
        )
        assertEquals(result.pages.lastIndex, viewModel.uiState.value.lastMealPage)
        assertEquals(expectedMessages, messages(events))
        assertEquals(listOf(date), repository.refreshDates)
        val pollCount = repository.pollDates.size
        assertEquals(if (waitMillis > 120_000) 60 else 1, pollCount)
        advanceTimeBy(4_000)
        runCurrent()
        assertEquals(pollCount, repository.pollDates.size)
    }

    @Test
    fun resumeReadsHiddenWhileRefreshAcceptanceIsPendingAndDiscardsOldAcceptance() =
        runTest {
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val repository = FakeHomeRepository(lastMeal = meal(), refreshResult = meal(refreshing = true), refreshGate = gate)
            val (viewModel, _) = start(repository)
            viewModel.onResumed()
            viewModel.onLastMealRefresh()
            runCurrent()
            repository.lastMeal = meal().copy(hidden = true)
            viewModel.onResumed()
            runCurrent()
            assertEquals(2, repository.lastMealCalls)
            assertFalse(viewModel.uiState.value.lastMealVisible)
            gate.complete(Unit)
            runCurrent()
            assertFalse(viewModel.uiState.value.lastMealVisible)
            assertNull(viewModel.uiState.value.lastMeal)
            advanceTimeBy(2_001)
            assertFalse(viewModel.uiState.value.lastMealVisible)
            assertEquals(listOf(date), repository.refreshDates)
        }

    @Test
    fun resumeReadsHiddenWhilePollIsPendingAndDiscardsOldPoll() =
        runTest {
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val repository =
                FakeHomeRepository(
                    lastMeal = meal(),
                    refreshResult = meal(refreshing = true),
                    polls = ArrayDeque(listOf(meal(lastRefreshResult = LastMealRefreshResult.SUGGESTED))),
                    pollGate = gate,
                )
            val (viewModel, _) = start(repository)
            viewModel.onResumed()
            viewModel.onLastMealRefresh()
            advanceTimeBy(2_001)
            assertEquals(listOf(date), repository.pollDates)
            repository.lastMeal = meal().copy(hidden = true)
            viewModel.onResumed()
            runCurrent()
            assertEquals(2, repository.lastMealCalls)
            assertFalse(viewModel.uiState.value.lastMealVisible)
            gate.complete(Unit)
            runCurrent()
            assertFalse(viewModel.uiState.value.lastMealVisible)
            assertNull(viewModel.uiState.value.lastMeal)
            advanceTimeBy(2_001)
            assertFalse(viewModel.uiState.value.lastMealVisible)
            assertEquals(listOf(date), repository.refreshDates)
        }

    @Test
    fun dinnerRecordedWhileBasicLoadIsPendingHidesCardOnResume() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = meal())
            val (viewModel, _) = start(repository)
            viewModel.onResumed()
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            repository.gate = gate
            viewModel.onRefresh()
            runCurrent()
            assertTrue(viewModel.uiState.value.lastMealVisible)

            repository.lastMeal = meal().copy(hidden = true)
            viewModel.onResumed()
            runCurrent()
            assertFalse(viewModel.uiState.value.lastMealVisible)
            assertNull(viewModel.uiState.value.lastMeal)
            gate.complete(Unit)
            runCurrent()
        }

    @Test
    fun resumeReplacesPendingRecommendationReadAfterDinnerIsSaved() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = meal())
            val (viewModel, _) = start(repository)
            viewModel.onResumed()
            val stale = kotlinx.coroutines.CompletableDeferred<Unit>()
            repository.lastMealGate = stale
            viewModel.onRefresh()
            runCurrent()

            repository.lastMealGate = null
            repository.lastMeal = meal().copy(hidden = true)
            viewModel.onResumed()
            runCurrent()
            assertFalse(viewModel.uiState.value.lastMealVisible)
            stale.complete(Unit)
            runCurrent()
            assertFalse(viewModel.uiState.value.lastMealVisible)
        }

    @Test
    fun lateLunchKeepsCardAndDeletingDinnerRestoresCardOnResume() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = meal())
            val (viewModel, _) = start(repository)
            viewModel.onResumed()
            // 점심을 늦게 기록하면 서버는 hidden=false를 돌려준다.
            viewModel.onResumed()
            runCurrent()
            assertTrue(viewModel.uiState.value.lastMealVisible)
            repository.lastMeal = meal().copy(hidden = true)
            viewModel.onResumed()
            runCurrent()
            assertFalse(viewModel.uiState.value.lastMealVisible)
            repository.lastMeal = meal()
            viewModel.onResumed()
            runCurrent()
            assertTrue(viewModel.uiState.value.lastMealVisible)
        }

    @Test
    fun cardExpiresFiveHoursAfterFirstPageAndIsVisibleUntilThen() {
        val meal = meal()
        assertEquals(Instant.parse("2026-11-14T13:00:00Z"), meal.expiresAt)
        assertTrue(meal.isVisibleAt(Instant.parse("2026-11-14T12:59:59Z")))
        assertFalse(meal.isVisibleAt(Instant.parse("2026-11-14T13:00:00Z")))
        assertFalse(meal.copy(hidden = true).isVisibleAt(Instant.parse("2026-11-14T09:00:00Z")))
        assertFalse(meal.copy(status = LastMealStatus.GOAL_MET).isVisibleAt(Instant.parse("2026-11-14T09:00:00Z")))
        // 장이 없으면 거둘 시각을 모르므로 보이지 않는다
        assertNull(meal(pages = emptyList()).expiresAt)
        assertFalse(meal(pages = emptyList()).isVisibleAt(Instant.parse("2026-11-14T09:00:00Z")))
        // 다시 추천 장이 늘어도 첫 장 기준이다
        assertEquals(meal.expiresAt, meal(pages = listOf(page("김밥"), page("두부", arrivedAt.plusSeconds(3600)))).expiresAt)
    }

    @Test
    fun cardDisappearsAtExpiryWithoutReload() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = meal())
            val (viewModel, _) = start(repository)
            assertTrue(viewModel.uiState.value.lastMealVisible)

            advanceTimeBy(Duration.ofHours(4).toMillis() - 1)
            runCurrent()
            assertTrue(viewModel.uiState.value.lastMealVisible)

            advanceTimeBy(2)
            runCurrent()
            assertFalse(viewModel.uiState.value.lastMealVisible)
            // 데이터는 남고, 다시 불러오지 않았다
            assertNotNull(viewModel.uiState.value.lastMeal)
            assertTrue(repository.pollDates.isEmpty())
        }

    @Test
    fun expiredCardIsNotVisibleAndRefreshIsNotSent() =
        runTest {
            val at2230 = Clock.fixed(Instant.parse("2026-11-14T13:30:00Z"), ZoneOffset.UTC)
            val repository = FakeHomeRepository(lastMeal = meal(), refreshResult = meal(refreshing = true))
            val (viewModel, _) = start(repository, at2230)
            assertFalse(viewModel.uiState.value.lastMealVisible)
            viewModel.onLastMealRefresh()
            runCurrent()
            assertTrue(repository.refreshDates.isEmpty())
        }

    @Test
    fun lateResumeLoadDoesNotOverwriteRefreshResult() =
        runTest {
            val done =
                meal(pages = listOf(page("김밥"), page("두부", arrivedAt.plusSeconds(3600))), refreshRemaining = 2)
                    .copy(lastRefreshResult = LastMealRefreshResult.SUGGESTED)
            val repository = FakeHomeRepository(lastMeal = meal(), refreshResult = done)
            val (viewModel, _) = start(repository)

            // 화면 복귀 조회가 느린 연결에 걸린 사이에 다시 추천을 누른다
            val slow = kotlinx.coroutines.CompletableDeferred<Unit>()
            repository.lastMealGate = slow
            viewModel.onResumed() // 처음 복귀는 만들어질 때 불러온 것과 같아 건너뛴다
            viewModel.onResumed()
            runCurrent()
            viewModel.onLastMealRefresh()
            runCurrent()
            assertEquals(
                2,
                viewModel.uiState.value.lastMeal
                    ?.pages
                    ?.size,
            )

            // 늦게 온 조회(장 1개, 남은 3회)는 버려지고 새 장과 남은 횟수가 남는다
            slow.complete(Unit)
            runCurrent()
            assertEquals(
                2,
                viewModel.uiState.value.lastMeal
                    ?.pages
                    ?.size,
            )
            assertEquals(
                2,
                viewModel.uiState.value.lastMeal
                    ?.refreshRemaining,
            )
            assertEquals(1, viewModel.uiState.value.lastMealPage)
        }

    @Test
    fun acceptedRefreshPollsUntilDoneAndMovesToNewPage() =
        runTest {
            val done =
                meal(pages = listOf(page("김밥"), page("두부", arrivedAt.plusSeconds(3600))), refreshRemaining = 2)
                    .copy(lastRefreshResult = LastMealRefreshResult.SUGGESTED)
            val repository =
                FakeHomeRepository(
                    lastMeal = meal(),
                    refreshResult = meal(refreshing = true),
                    polls = ArrayDeque(listOf(meal(refreshing = true), done)),
                )
            val (viewModel, events) = start(repository)

            viewModel.onLastMealRefresh()
            // 서버 응답 전에도 진행 중으로 보이고, 진행 중에는 다시 눌러도 보내지 않는다
            assertEquals(
                true,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )
            viewModel.onLastMealRefresh()
            runCurrent()
            viewModel.onLastMealRefresh()
            runCurrent()
            assertEquals(listOf(date), repository.refreshDates)
            assertEquals(
                true,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )

            advanceTimeBy(2_001)
            assertEquals(listOf(date), repository.pollDates)
            assertEquals(
                true,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )

            advanceTimeBy(2_000)
            val state = viewModel.uiState.value
            assertEquals(listOf(date, date), repository.pollDates)
            assertEquals(false, state.lastMeal?.refreshing)
            assertEquals(2, state.lastMeal?.refreshRemaining)
            assertEquals(1, state.lastMealPage)
            assertEquals(
                "두부",
                state.lastMealCurrentPage
                    ?.foods
                    ?.first()
                    ?.name,
            )
            assertTrue(state.lastMealVisible)
            assertTrue(messages(events).isEmpty())

            // 끝난 뒤에는 더 읽지 않는다
            advanceTimeBy(10_000)
            assertEquals(2, repository.pollDates.size)

            // 지난 장으로 넘겨 볼 수 있고, 범위 밖은 끝 장으로 맞춘다
            viewModel.onLastMealPageSelected(0)
            assertEquals(
                "김밥",
                viewModel.uiState.value.lastMealCurrentPage
                    ?.foods
                    ?.first()
                    ?.name,
            )
            viewModel.onLastMealPageSelected(9)
            assertEquals(1, viewModel.uiState.value.lastMealPage)
        }

    @Test
    fun finishedWithoutNewPageAnnouncesResultAndKeepsPages() =
        runTest {
            val repository =
                FakeHomeRepository(
                    lastMeal = meal(),
                    refreshResult = meal(refreshing = true),
                    polls = ArrayDeque(listOf(meal(refreshRemaining = 2, lastRefreshResult = LastMealRefreshResult.NO_CANDIDATE))),
                )
            val (viewModel, events) = start(repository)
            viewModel.onLastMealRefresh()
            advanceTimeBy(2_001)
            assertEquals(listOf(LastMealRefreshTexts.NO_CANDIDATE), messages(events))
            assertEquals(
                1,
                viewModel.uiState.value.lastMeal
                    ?.pages
                    ?.size,
            )
            assertEquals(0, viewModel.uiState.value.lastMealPage)
        }

    @Test
    fun executorRejectionIsAiFailedWithoutPolling() =
        runTest {
            val repository =
                FakeHomeRepository(
                    lastMeal = meal(),
                    refreshResult = meal(lastRefreshResult = LastMealRefreshResult.AI_FAILED),
                )
            val (viewModel, events) = start(repository)
            viewModel.onLastMealRefresh()
            advanceTimeBy(10_000)
            assertEquals(listOf(LastMealRefreshTexts.AI_FAILED), messages(events))
            assertTrue(repository.pollDates.isEmpty())
            assertEquals(
                false,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )
            // 횟수를 쓰지 않았으니 다시 누를 수 있다
            assertEquals(
                true,
                viewModel.uiState.value.lastMeal
                    ?.canRefresh,
            )
        }

    @Test
    fun inProgressConflictKeepsWaitingForTheRunningRefresh() =
        runTest {
            val repository =
                FakeHomeRepository(
                    lastMeal = meal(),
                    refreshError = ApiException(409, "LAST_MEAL_REFRESH_IN_PROGRESS"),
                    polls =
                        ArrayDeque(
                            listOf(
                                meal(pages = listOf(page("김밥"), page("두부")), refreshRemaining = 2)
                                    .copy(lastRefreshResult = LastMealRefreshResult.SUGGESTED),
                            ),
                        ),
                )
            val (viewModel, events) = start(repository)
            viewModel.onLastMealRefresh()
            runCurrent()
            assertEquals(listOf(LastMealRefreshTexts.IN_PROGRESS), messages(events))
            assertEquals(
                true,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )
            advanceTimeBy(2_001)
            assertEquals(
                false,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )
            assertEquals(1, viewModel.uiState.value.lastMealPage)
        }

    @Test
    fun unavailableConflictReloadsBlockedReason() =
        runTest {
            val repository =
                FakeHomeRepository(
                    lastMeal = meal(),
                    refreshError = ApiException(409, "LAST_MEAL_REFRESH_UNAVAILABLE"),
                    polls = ArrayDeque(listOf(meal(refreshRemaining = 0, blocked = LastMealRefreshBlockedReason.NO_REMAINING))),
                )
            val (viewModel, events) = start(repository)
            viewModel.onLastMealRefresh()
            runCurrent()
            assertEquals(listOf(LastMealRefreshTexts.UNAVAILABLE), messages(events))
            val meal = requireNotNull(viewModel.uiState.value.lastMeal)
            assertFalse(meal.refreshing)
            assertEquals(LastMealRefreshBlockedReason.NO_REMAINING, meal.refreshBlockedReason)
            assertFalse(meal.canRefresh)

            // 막힌 뒤에는 눌러도 보내지 않는다
            viewModel.onLastMealRefresh()
            runCurrent()
            assertEquals(1, repository.refreshDates.size)
        }

    @Test
    fun networkErrorKeepsHomeAndCard() =
        runTest {
            val repository =
                FakeHomeRepository(
                    lastMeal = meal(),
                    refreshError = ApiException(status = null, code = ApiException.NETWORK, cause = IOException("연결 끊김")),
                )
            val (viewModel, events) = start(repository)
            viewModel.onLastMealRefresh()
            runCurrent()
            val state = viewModel.uiState.value
            assertEquals(listOf(LastMealRefreshTexts.OFFLINE), messages(events))
            assertEquals(false, state.lastMeal?.refreshing)
            assertEquals(1, state.lastMeal?.pages?.size)
            assertTrue(state.lastMealVisible)
            assertEquals(repository.streaks, state.streaks)
            assertEquals(repository.calorie, state.calorie)
            assertFalse(state.isOffline)
            assertFalse(state.hasError)
        }

    @Test
    fun otherErrorIsReportedAsFailure() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = meal(), refreshError = ApiException(500, ApiException.UNKNOWN))
            val (viewModel, events) = start(repository)
            viewModel.onLastMealRefresh()
            runCurrent()
            assertEquals(listOf(LastMealRefreshTexts.FAILED), messages(events))
            assertEquals(
                false,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )
        }

    @Test
    fun pollingStopsAfterTwoMinutes() =
        runTest {
            val stuck = meal(refreshing = true)
            val polls = ArrayDeque<Any>()
            repeat(100) { polls += if (it == 3) IOException("잠깐 끊김") else stuck }
            val repository = FakeHomeRepository(lastMeal = meal(), refreshResult = stuck, polls = polls)
            val (viewModel, events) = start(repository)
            viewModel.onLastMealRefresh()
            runCurrent()

            advanceTimeBy(120_000 - 1)
            assertTrue(messages(events).isEmpty())
            assertEquals(59, repository.pollDates.size)

            advanceTimeBy(2)
            assertEquals(60, repository.pollDates.size)
            assertEquals(listOf(LastMealRefreshTexts.TIMEOUT), messages(events))
            assertEquals(
                false,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )

            advanceTimeBy(60_000)
            assertEquals(60, repository.pollDates.size)
        }

    @Test
    fun refreshIsIgnoredWithoutRemainingCount() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = meal(refreshRemaining = 0), refreshResult = meal(refreshing = true))
            val (viewModel, _) = start(repository)
            viewModel.onLastMealRefresh()
            runCurrent()
            assertTrue(repository.refreshDates.isEmpty())
            assertEquals(
                false,
                viewModel.uiState.value.lastMeal
                    ?.refreshing,
            )
        }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }
}
