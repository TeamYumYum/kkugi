package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.FakeHomeRepository
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.streaksAt
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.ui.notification.FakeNotificationRepository
import com.nyamnyam.feature.home.ui.notification.NotificationInboxEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.math.BigDecimal
import java.time.Instant

/**
 * 플랜 S15P31E101-194 T3~T11, T18~T20, 플랜 S15P31E101-208 T4~T10. ViewModel은 Hilt 없이 생성자로 만든다(ADR-06). Repository는 테스트 소스의 Fake 구현을 넘긴다.
 * 연결 실패는 `apiCall`이 IOException을 바꾼 `ApiException.NETWORK`로 흉내 낸다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private val networkError = ApiException(status = null, code = ApiException.NETWORK, cause = IOException("연결 끊김"))
    private val serverError = ApiException(status = 500, code = ApiException.UNKNOWN)

    private val at1205 = Instant.parse("2026-10-21T03:05:00Z")
    private val at1240 = Instant.parse("2026-10-21T03:40:00Z")

    private fun lastMeal(
        status: LastMealStatus = LastMealStatus.RECOMMENDED,
        hidden: Boolean = false,
    ): HomeLastMeal {
        val per100 = HomeMealNutrition(BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4"))
        val portion = HomeMealNutrition(BigDecimal("350"), BigDecimal("50"), BigDecimal("12.5"), BigDecimal("10"))
        return HomeLastMeal(status, hidden, HomeLastMealFood(42, "김밥", 250, portion, per100), "부족한 영양 보충")
    }

    @Test
    fun notificationFailureDoesNotFailHome() =
        runTest {
            val notifications = FakeNotificationRepository(pageError = networkError)
            val vm = HomeViewModel(FakeHomeRepository(), notifications)
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.notifications
                    .isEmpty(),
            )
            assertFalse(vm.uiState.value.hasError)
            assertFalse(vm.uiState.value.isOffline)
            assertNotNull(vm.uiState.value.calorie)
            assertNotNull(vm.uiState.value.streaks)
        }

    // E05 레일의 리포트 단추. 안 읽은 주간 리포트 알림이 있으면 점을 보이고, 리포트를 열면 그 알림을 읽음으로 바꾼다
    @Test
    fun openingWeeklyReportMarksUnreadReportNotificationsRead() =
        runTest {
            val report =
                com.nyamnyam.feature.home.ui.notification
                    .notification(7, "2026-11-10T09:00:00+09:00", type = "WEEKLY_REPORT")
            val badge =
                com.nyamnyam.feature.home.ui.notification
                    .notification(8, "2026-11-11T09:00:00+09:00", type = "BADGE")
            val notifications =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to
                                com.nyamnyam.feature.home.data.model
                                    .HomeNotificationPage(listOf(report, badge), 0, false),
                        ),
                )
            val repository = FakeHomeRepository(unreadCount = 2)
            val vm = HomeViewModel(repository, notifications)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.hasUnreadReport)

            vm.onWeeklyReportOpened()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.hasUnreadReport)
            assertEquals(listOf(7L), notifications.readCalls)
            assertEquals(1L, vm.uiState.value.unreadNotificationCount)
            // 이미 읽었으면 다시 보내지 않는다
            vm.onWeeklyReportOpened()
            advanceUntilIdle()
            assertEquals(listOf(7L), notifications.readCalls)
        }

    @Test
    fun notificationClickReusesInboxDestinationAndMarksReadOnce() =
        runTest {
            val item =
                com.nyamnyam.feature.home.ui.notification
                    .notification(42, "2026-11-12T12:00:00+09:00", type = "BADGE")
            val notifications =
                FakeNotificationRepository(
                    pages =
                        mapOf(
                            0 to
                                com.nyamnyam.feature.home.data.model
                                    .HomeNotificationPage(listOf(item), 0, false),
                        ),
                    readError = serverError,
                )
            val vm = HomeViewModel(FakeHomeRepository(), notifications)
            val events = mutableListOf<HomeEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { events += it } }
            advanceUntilIdle()
            vm.onNotificationClicked(item)
            vm.onNotificationClicked(item)
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.notifications
                    .single()
                    .read,
            )
            assertEquals(listOf(42L), notifications.readCalls)
            assertEquals(
                List(2) {
                    HomeEvent.OpenNotification(
                        NotificationInboxEvent.OpenGrowth,
                    )
                },
                events,
            )
        }

    // S15P31E101-615 T11. 안 읽은 알림 수를 읽고, 실패하면 점을 숨기되 홈 오류로 보지 않는다
    @Test
    fun loadsUnreadNotificationCount() =
        runTest {
            val repository = FakeHomeRepository(unreadCount = 2)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertEquals(2L, viewModel.uiState.value.unreadNotificationCount)

            repository.unreadError = serverError
            viewModel.onRefresh()
            advanceUntilIdle()
            assertEquals(0L, viewModel.uiState.value.unreadNotificationCount)
            assertFalse(viewModel.uiState.value.hasError)
            assertFalse(viewModel.uiState.value.isOffline)
        }

    // S15P31E101-577 T1. 프로필이 바뀌어 묻는 중이면 칼로리 카드에 안내한다
    @Test
    fun recalcPendingShowsPrompt() =
        runTest {
            val repository = FakeHomeRepository(recalcPending = true)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.recalcPending)

            // 목표 칼로리 화면에서 고른 뒤 돌아오면 다시 읽어 안내가 사라진다
            repository.recalcPending = false
            viewModel.onRefresh()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.recalcPending)
        }

    // S15P31E101-577 리뷰 F3. 다시 읽다 실패하면 마지막 값을 둔다
    @Test
    fun recalcPendingKeepsLastValueOnFailure() =
        runTest {
            val repository = FakeHomeRepository(recalcPending = true)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            repository.recalcPendingError =
                com.nyamnyam.core.network
                    .ApiException(null, com.nyamnyam.core.network.ApiException.NETWORK, "x")
            viewModel.onRefresh()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.recalcPending)
        }

    // S15P31E101-601 T21. 지난주 리포트 주를 읽고, 실패해도 홈 오류로 번지지 않는다
    @Test
    fun reportWeekFailureDoesNotMarkError() =
        runTest {
            val repository = FakeHomeRepository(reportWeek = java.time.LocalDate.parse("2026-10-12"))
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertEquals(java.time.LocalDate.parse("2026-10-12"), viewModel.uiState.value.latestReportWeek)

            val failing = FakeHomeRepository(reportWeekError = serverError)
            val failed = HomeViewModel(failing, FakeNotificationRepository())
            advanceUntilIdle()
            val state = failed.uiState.value
            assertNull(state.latestReportWeek)
            assertFalse(state.hasError)
            assertFalse(state.isOffline)
        }

    // S15P31E101-577 T2. 대기 조회가 실패해도 홈의 다른 구역은 그대로다
    @Test
    fun recalcPendingFailureKeepsHome() =
        runTest {
            val repository =
                FakeHomeRepository(
                    recalcPendingError =
                        com.nyamnyam.core.network
                            .ApiException(500, "INTERNAL_ERROR", "x"),
                )
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.recalcPending)
            assertFalse(state.hasError)
            assertFalse(state.calorieError)
            assertNotNull(state.calorie)
        }

    @Test
    fun lastMealRecommended() =
        runTest {
            val recommendation = lastMeal()
            val repository = FakeHomeRepository(lastMeal = recommendation)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertEquals(recommendation, viewModel.uiState.value.lastMeal)
            assertEquals(
                "김밥",
                viewModel.uiState.value.lastMeal
                    ?.food
                    ?.name,
            )
            assertEquals(
                250,
                viewModel.uiState.value.lastMeal
                    ?.food
                    ?.grams,
            )
            assertEquals(
                BigDecimal("350"),
                viewModel.uiState.value.lastMeal
                    ?.food
                    ?.nutrition
                    ?.kcal,
            )
            assertEquals(
                "부족한 영양 보충",
                viewModel.uiState.value.lastMeal
                    ?.reason,
            )
            repository.lastMeal = null
            viewModel.onRefresh()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.lastMeal)
        }

    @Test
    fun lastMealHiddenOrNotReady() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = lastMeal(hidden = true))
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.lastMeal)
            repository.lastMeal = lastMeal(LastMealStatus.NOT_READY)
            viewModel.onRefresh()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.lastMeal)
        }

    @Test
    fun lastMealGoalMetAndUnavailable() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = lastMeal(LastMealStatus.GOAL_MET))
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertEquals(HomeTexts.LAST_MEAL_GOAL_MET, HomeTexts.lastMealMessage(requireNotNull(viewModel.uiState.value.lastMeal).status))
            repository.lastMeal = lastMeal(LastMealStatus.UNAVAILABLE)
            viewModel.onRefresh()
            advanceUntilIdle()
            assertEquals(
                HomeTexts.LAST_MEAL_UNAVAILABLE,
                HomeTexts.lastMealMessage(requireNotNull(viewModel.uiState.value.lastMeal).status),
            )
        }

    @Test
    fun lastMealFailureDoesNotBreakHome() =
        runTest {
            val repository = FakeHomeRepository(lastMeal = lastMeal())
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            for (error in listOf(serverError, networkError)) {
                repository.lastMealError = error
                viewModel.onRefresh()
                advanceUntilIdle()
                val state = viewModel.uiState.value
                assertNull(state.lastMeal)
                assertEquals(repository.streaks, state.streaks)
                assertEquals(repository.calorie, state.calorie)
                assertFalse(state.hasError)
                assertFalse(state.calorieError)
                assertFalse(state.isOffline)
            }
        }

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
    fun loadsStreaksOnStart() =
        runTest {
            val viewModel =
                HomeViewModel(FakeHomeRepository(streaks = streaksAt(7, 2, "2026-10-21T03:05:00Z")), FakeNotificationRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(7, state.streaks?.dietDays)
            assertEquals(2, state.streaks?.workoutWeeks)
            assertFalse(state.isOffline)
            assertFalse(state.hasError)
            assertFalse(state.isLoading)
        }

    @Test
    fun keepsLastValueWhenOffline() =
        runTest {
            val repository = FakeHomeRepository(streaks = streaksAt(7, 2, "2026-10-21T03:05:00Z"))
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            repository.error = networkError
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(7, state.streaks?.dietDays)
            assertEquals(2, state.streaks?.workoutWeeks)
            assertTrue(state.isOffline)
            assertEquals(at1205, state.offlineSince)
        }

    @Test
    fun offlineOnFirstLoad() =
        runTest {
            val viewModel = HomeViewModel(FakeHomeRepository(error = networkError), FakeNotificationRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.streaks)
            assertTrue(state.isOffline)
            assertNull(state.offlineSince)
            assertFalse(state.isLoading)
        }

    @Test
    fun serverErrorIsNotOffline() =
        runTest {
            val repository = FakeHomeRepository()
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            repository.error = serverError
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(7, state.streaks?.dietDays)
            assertTrue(state.hasError)
            assertFalse(state.isOffline)
        }

    @Test
    fun recoversWhenOnlineAgain() =
        runTest {
            val repository = FakeHomeRepository(error = networkError)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isOffline)

            repository.error = null
            repository.streaks = streaksAt(8, 2, "2026-10-21T03:40:00Z")
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isOffline)
            assertEquals(8, state.streaks?.dietDays)
            assertEquals(at1240, state.streaks?.loadedAt)
            assertNull(state.offlineSince)
        }

    @Test
    fun resumeReloadsOnce() =
        runTest {
            val repository = FakeHomeRepository()
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            // 만들어진 직후의 첫 RESUME은 첫 불러오기와 겹치므로 다시 부르지 않는다
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(1, repository.calls)

            // 다른 탭이나 화면에서 돌아온 RESUME
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(2, repository.calls)
        }

    @Test
    fun pullRefreshEndsOnSuccessAndFailure() =
        runTest {
            val repository = FakeHomeRepository()
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            val success = CompletableDeferred<Unit>()
            repository.gate = success
            viewModel.onRefresh()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isRefreshing)
            assertEquals(
                7,
                viewModel.uiState.value.streaks
                    ?.dietDays,
            )
            success.complete(Unit)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isRefreshing)

            val failure = CompletableDeferred<Unit>()
            repository.gate = failure
            repository.error = networkError
            viewModel.onRefresh()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isRefreshing)
            failure.complete(Unit)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isRefreshing)
            assertEquals(7, state.streaks?.dietDays)
        }

    @Test
    fun refreshJoinsInFlightLoad() =
        runTest {
            // 첫 불러오기를 붙잡아 둔 채 당긴다(돌아왔을 때의 불러오기 도중 당기는 경우와 같은 분기)
            val gate = CompletableDeferred<Unit>()
            val repository = FakeHomeRepository(gate = gate)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isRefreshing)

            viewModel.onRefresh()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isRefreshing)
            assertEquals(1, repository.calls)

            gate.complete(Unit)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isRefreshing)
            assertEquals(1, repository.calls)
            assertEquals(7, state.streaks?.dietDays)
        }

    @Test
    fun firstLoadErrorThenRetrySucceeds() =
        runTest {
            val repository = FakeHomeRepository(error = serverError)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            val failed = viewModel.uiState.value
            assertNull(failed.streaks)
            assertTrue(failed.hasError)
            assertFalse(failed.isOffline)
            assertFalse(failed.isLoading)

            repository.error = null
            viewModel.onRetry()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(2, repository.calls)
            assertEquals(7, state.streaks?.dietDays)
            assertFalse(state.hasError)
            assertFalse(state.isLoading)
        }

    @Test
    fun nonApiExceptionIsErrorNotOffline() =
        runTest {
            val viewModel = HomeViewModel(FakeHomeRepository(error = IllegalStateException("응답 해석 실패")), FakeNotificationRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.streaks)
            assertTrue(state.hasError)
            assertFalse(state.isOffline)
            assertFalse(state.isLoading)
        }

    @Test
    fun loadsStreaksAndCalorieOnStart() =
        runTest {
            val viewModel = HomeViewModel(FakeHomeRepository(calorie = calorieOf(intakeKcal = 1280)), FakeNotificationRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(7, state.streaks?.dietDays)
            assertEquals(1280, state.calorie?.intakeKcal)
            assertEquals(820, state.calorie?.remainingKcal)
            assertFalse(state.hasError)
            assertFalse(state.calorieError)
            assertFalse(state.isOffline)
            assertEquals(0, state.kkugiCheer)
        }

    @Test
    fun calorieFailureKeepsStreaks() =
        runTest {
            val viewModel = HomeViewModel(FakeHomeRepository(calorieError = serverError), FakeNotificationRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(7, state.streaks?.dietDays)
            assertNull(state.calorie)
            assertTrue(state.calorieError)
            assertFalse(state.hasError)
            assertFalse(state.isOffline)
            assertFalse(state.isLoading)
        }

    @Test
    fun streakFailureKeepsCalorie() =
        runTest {
            val viewModel = HomeViewModel(FakeHomeRepository(streakError = serverError), FakeNotificationRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.streaks)
            assertEquals(1280, state.calorie?.intakeKcal)
            assertTrue(state.hasError)
            assertFalse(state.calorieError)
            assertFalse(state.isOffline)
        }

    @Test
    fun offlineKeepsLastCalorie() =
        runTest {
            val repository = FakeHomeRepository()
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            repository.error = networkError
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(1280, state.calorie?.intakeKcal)
            assertTrue(state.isOffline)
            assertFalse(state.calorieError)
            assertEquals(at1205, state.offlineSince)
        }

    @Test
    fun oneSideOfflineUsesOlderStamp() =
        runTest {
            val repository = FakeHomeRepository()
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            // 칼로리만 연결 실패. 스트릭은 12:40 값으로 새로 받지만 화면의 칼로리는 12:05 값이다
            repository.streaks = streaksAt(7, 2, "2026-10-21T03:40:00Z")
            repository.calorieError = networkError
            viewModel.onRefresh()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isOffline)
            assertEquals(at1205, viewModel.uiState.value.offlineSince)

            // 스트릭만 연결 실패. 칼로리는 12:40 값으로 새로 받지만 화면의 스트릭은 12:40 값이라 칼로리와 같다
            repository.calorieError = null
            repository.calorie = calorieOf(intakeKcal = 1280, loadedAt = "2026-10-21T03:40:00Z")
            repository.streakError = networkError
            viewModel.onRefresh()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isOffline)
            assertEquals(at1240, viewModel.uiState.value.offlineSince)
        }

    @Test
    fun intakeIncreaseCheersOnce() =
        runTest {
            val repository = FakeHomeRepository(calorie = calorieOf(intakeKcal = 650))
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            // 처음 불러오기는 늘어난 것으로 보지 않는다
            assertEquals(0, viewModel.uiState.value.kkugiCheer)

            repository.calorie = calorieOf(intakeKcal = 1280)
            viewModel.onRefresh()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.kkugiCheer)
            assertEquals(
                1280,
                viewModel.uiState.value.calorie
                    ?.intakeKcal,
            )
        }

    @Test
    fun noCheerWithoutIncrease() =
        runTest {
            val repository = FakeHomeRepository(calorie = calorieOf(intakeKcal = 1280))
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()

            // 같은 값
            viewModel.onRefresh()
            advanceUntilIdle()
            // 줄어든 값(식사를 지움)
            repository.calorie = calorieOf(intakeKcal = 900)
            viewModel.onRefresh()
            advanceUntilIdle()
            // 날짜가 바뀌어 섭취가 다시 쌓임. 어제보다 많아도 같은 날이 아니다
            repository.calorie = calorieOf(intakeKcal = 1500, date = "2026-10-22")
            viewModel.onRefresh()
            advanceUntilIdle()
            // 칼로리 불러오기 실패. 지난 값은 그대로이고 뛰지 않는다
            repository.calorieError = serverError
            viewModel.onRefresh()
            advanceUntilIdle()

            assertEquals(0, viewModel.uiState.value.kkugiCheer)
            assertEquals(
                1500,
                viewModel.uiState.value.calorie
                    ?.intakeKcal,
            )
        }

    @Test
    fun retryReloadsCalorie() =
        runTest {
            val repository = FakeHomeRepository(calorieError = serverError)
            val viewModel = HomeViewModel(repository, FakeNotificationRepository())
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.calorieError)

            repository.calorieError = null
            viewModel.onRetry()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(2, repository.calorieCalls)
            assertEquals(2, repository.calls)
            assertEquals(1280, state.calorie?.intakeKcal)
            assertFalse(state.calorieError)
        }
}
