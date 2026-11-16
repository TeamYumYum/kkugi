package com.nyamnyam.feature.home.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.HomeRepository
import com.nyamnyam.feature.home.data.NotificationRepository
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.LastMealRefreshResult
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.data.model.TodayCalorie
import com.nyamnyam.feature.home.ui.notification.notificationDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/**
 * 홈 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 *
 * 만들어질 때 한 번 불러오고, 화면이 다시 보일 때([onResumed])와 당겨서 새로고침([onRefresh])에 다시 불러온다(D6).
 * 스트릭과 오늘 칼로리는 함께 부르되 따로 성공·실패한다(플랜 S15P31E101-208 D3).
 * 마지막 성공 값은 이 ViewModel 메모리에만 두며, 다시 불러오는 동안과 실패한 뒤에도 지우지 않는다(D5).
 * 연결 실패(`ApiException.NETWORK`)는 오프라인으로, 그 밖의 실패는 오류로 본다.
 *
 * 마지막 끼니 카드는 [HomeUiState.lastMealVisible]로 보일지 정한다. 받을 때 [clock]으로 판단하고, 거두는 시각
 * ([HomeLastMeal.expiresAt])에 맞춰 상태를 바꿔 새로고침 없이 사라지게 한다. 다시 추천은 [onLastMealRefresh]가 맡는다.
 *
 * @param clock 마지막 끼니 카드를 보일지 판단하는 현재 시각. 테스트가 고정한다
 */
@HiltViewModel
class HomeViewModel
    internal constructor(
        private val repository: HomeRepository,
        private val notificationRepository: NotificationRepository,
        private val clock: Clock,
    ) : ViewModel() {
        @Inject
        constructor(
            repository: HomeRepository,
            notificationRepository: NotificationRepository,
        ) : this(repository, notificationRepository, Clock.systemUTC())

        private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
        val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

        private val _events = Channel<HomeEvent>(Channel.BUFFERED)

        /** 화면이 한 번만 처리할 일(이동, 스낵바). 화면이 없을 때 생긴 일은 다음 수집 때 받는다 */
        val events: Flow<HomeEvent> = _events.receiveAsFlow()

        private var loadJob: Job? = null
        private var weekJob: Job? = null
        private var lastMealJob: Job? = null
        private var recalcJob: Job? = null
        private var reportJob: Job? = null
        private var unreadJob: Job? = null
        private var notificationsJob: Job? = null
        private var lastMealRefreshJob: Job? = null
        private var lastMealExpiryJob: Job? = null
        private var lastMealGeneration = 0L

        /** 만들어진 직후의 첫 RESUME은 [init]의 첫 불러오기와 겹치므로 건너뛴다 */
        private var resumedOnce = false

        init {
            load(userRefresh = false)
        }

        /** 화면이 다시 보인다(RESUMED). 다른 탭이나 화면에서 돌아오면 다시 불러온다. 식사를 저장하고 돌아오면 섭취가 반영된다(REQ-HOME-05) */
        fun onResumed() {
            if (!resumedOnce) {
                resumedOnce = true
                return
            }
            // 복귀 전 시작한 추천 조회를 버린다. 식사 저장 전 응답이 카드를 되살리지 않게 한다.
            lastMealGeneration++
            lastMealJob?.cancel()
            loadLastMeal(force = true)
            load(userRefresh = false)
        }

        /** 당겨서 새로고침. 불러오기가 끝나면 성공하든 실패하든 표시를 끈다(Q-HOME-02) */
        fun onRefresh() {
            load(userRefresh = true)
        }

        /** 처음 불러오기에 실패한 뒤의 "다시 시도" */
        fun onRetry() {
            load(userRefresh = false)
        }

        /**
         * 스트릭과 오늘 칼로리를 함께 불러온다. 이미 불러오는 중이면 새로 보내지 않고 그 결과를 기다린다. 이때 [userRefresh]이면 새로고침 표시만 켠다.
         * 보여 줄 값이 없을 때만 불러오는 중([HomeUiState.isLoading])을 켜고, 값이 있으면 그대로 둔 채 뒤에서 불러온다.
         * 실패한 쪽은 마지막 값을 지우지 않는다. 연결 실패가 하나라도 있으면 오프라인이다(D3).
         */
        private fun load(userRefresh: Boolean) {
            // 기본 조회가 지연되어도 저장 뒤 추천의 hidden 값을 다시 읽어야 한다.
            loadLastMeal()
            if (loadJob?.isActive == true) {
                if (userRefresh) _uiState.update { it.copy(isRefreshing = true) }
                return
            }
            _uiState.update { it.copy(isLoading = it.streaks == null && it.calorie == null, isRefreshing = userRefresh) }
            loadJob =
                viewModelScope.launch {
                    val streaks = async { fetch { repository.loadStreaks() } }
                    val calorie = async { fetch { repository.loadTodayCalorie() } }
                    val streakResult = streaks.await()
                    val calorieResult = calorie.await()
                    _uiState.update { state ->
                        val newCalorie = (calorieResult as? Fetch.Loaded)?.value
                        state.copy(
                            streaks = (streakResult as? Fetch.Loaded)?.value ?: state.streaks,
                            calorie = newCalorie ?: state.calorie,
                            isOffline = streakResult.isOffline || calorieResult.isOffline,
                            hasError = streakResult.isError,
                            calorieError = calorieResult.isError,
                            kkugiCheer = if (ateMore(state.calorie, newCalorie)) state.kkugiCheer + 1 else state.kkugiCheer,
                            isLoading = false,
                            isRefreshing = false,
                        )
                    }
                }
            loadWeek()
            loadRecalcPending()
            loadLatestReportWeek()
            loadUnreadNotificationCount()
            loadNotifications()
        }

        /** 최근 알림 열 건. 실패해도 홈의 다른 영역은 유지한다. */
        private fun loadNotifications() {
            if (notificationsJob?.isActive == true) return
            notificationsJob =
                viewModelScope.launch {
                    val page = (fetch { notificationRepository.loadPage(0, 10) } as? Fetch.Loaded)?.value
                    _uiState.update {
                        it.copy(
                            notifications =
                                page
                                    ?.items
                                    .orEmpty()
                                    .sortedByDescending { item ->
                                        item.sentAt.toInstant()
                                    }.take(10),
                        )
                    }
                }
        }

        fun onNotificationClicked(item: HomeNotification) {
            val current = _uiState.value.notifications.find { it.id == item.id } ?: return
            if (!current.read) {
                _uiState.update { state ->
                    state.copy(
                        notifications = state.notifications.map { if (it.id == item.id) it.copy(read = true) else it },
                        unreadNotificationCount = (state.unreadNotificationCount - 1).coerceAtLeast(0),
                    )
                }
                viewModelScope.launch { fetch { notificationRepository.markRead(item.id) } }
            }
            notificationDestination(current)?.let { _events.trySend(HomeEvent.OpenNotification(it)) }
        }

        /**
         * 홈 레일에서 주간 리포트를 열었다. 안 읽은 주간 리포트 알림을 읽음으로 바꿔 레일의 점과 종의 수를 맞춘다.
         * 화면을 먼저 바꾸고 서버에는 뒤에서 알린다. 실패해도 다음 불러오기에서 서버 값으로 돌아간다([onNotificationClicked]와 같다)
         */
        fun onWeeklyReportOpened() {
            val unread = _uiState.value.notifications.filter { it.type == HomeNotification.TYPE_WEEKLY_REPORT && !it.read }
            if (unread.isEmpty()) return
            val ids = unread.map { it.id }.toSet()
            _uiState.update { state ->
                state.copy(
                    notifications = state.notifications.map { if (it.id in ids) it.copy(read = true) else it },
                    unreadNotificationCount = (state.unreadNotificationCount - ids.size).coerceAtLeast(0),
                )
            }
            viewModelScope.launch { ids.forEach { id -> fetch { notificationRepository.markRead(id) } } }
        }

        /**
         * 종 아이콘의 안 읽은 알림 수. 알림함에서 돌아오면 화면 복귀로 다시 읽어 점을 맞춘다.
         * 실패하면 점을 숨기고 홈 오류로 번지지 않는다(S15P31E101-615 D5)
         */
        private fun loadUnreadNotificationCount() {
            if (unreadJob?.isActive == true) return
            unreadJob =
                viewModelScope.launch {
                    val count = (fetch { repository.loadUnreadNotificationCount() } as? Fetch.Loaded)?.value ?: 0
                    _uiState.update { it.copy(unreadNotificationCount = count) }
                }
        }

        /** 지난주 리포트 링크의 주. 실패하면 마지막 값을 두고 홈 오류로 번지지 않는다(S15P31E101-601 D9) */
        private fun loadLatestReportWeek() {
            if (reportJob?.isActive == true) return
            reportJob =
                viewModelScope.launch {
                    val result = fetch { repository.loadLatestReportWeek() } as? Fetch.Loaded ?: return@launch
                    _uiState.update { it.copy(latestReportWeek = result.value) }
                }
        }

        /** 재계산 대기 여부. 실패하면 마지막 값을 두고 홈의 다른 구역에 번지지 않는다(S15P31E101-577 D1). */
        private fun loadRecalcPending() {
            if (recalcJob?.isActive == true) return
            recalcJob =
                viewModelScope.launch {
                    val pending = (fetch { repository.loadRecalcPending() } as? Fetch.Loaded)?.value ?: return@launch
                    _uiState.update { it.copy(recalcPending = pending) }
                }
        }

        /**
         * 요약 펼침(H2)의 주간 식단 판정과 이번 주 운동 횟수를 불러온다. 기본 조회와 작업을 나눈다.
         * 주간 조회가 늦어도 기본 조회는 끝나므로, 그 사이의 새로고침과 화면 복귀가 스트릭·칼로리를 다시 부르고 새로고침 표시도 끝난다.
         * 이미 불러오는 중이면 새로 보내지 않는다. 실패해도 기본 화면 오류로 번지지 않고 요약만 숨긴다.
         */
        private fun loadWeek() {
            if (weekJob?.isActive == true) return
            weekJob =
                viewModelScope.launch {
                    val dietWeek = async { fetch { repository.loadDietWeek() } }
                    val workoutWeek = async { fetch { repository.loadWorkoutWeek() } }
                    val dietWeekResult = dietWeek.await()
                    val workoutWeekResult = workoutWeek.await()
                    _uiState.update { state ->
                        state.copy(
                            dietWeek = (dietWeekResult as? Fetch.Loaded)?.value,
                            workoutWeek = (workoutWeekResult as? Fetch.Loaded)?.value,
                            weeklySummaryError =
                                dietWeekResult.isError ||
                                    workoutWeekResult.isError ||
                                    dietWeekResult.isOffline ||
                                    workoutWeekResult.isOffline,
                        )
                    }
                }
        }

        /**
         * 추천 조회가 늦거나 실패해도 홈의 다른 영역은 그대로 보여 준다.
         * 다시 추천 중에는 중복 조회를 줄이되, 복귀 조회는 최신 숨김 판정을 읽도록 강제한다.
         */
        private fun loadLastMeal(force: Boolean = false) {
            if (lastMealJob?.isActive == true || (!force && lastMealRefreshJob?.isActive == true)) return
            val generation = lastMealGeneration
            lastMealJob =
                viewModelScope.launch {
                    val result = fetch { repository.loadLastMeal() }
                    if (generation == lastMealGeneration) applyLastMeal((result as? Fetch.Loaded)?.value)
                }
        }

        /**
         * 카드의 다른 장을 본다. 범위를 벗어나면 가장 가까운 장으로 맞춘다.
         * 장 넘김 상태는 ViewModel이 갖는다. 다시 추천이 성공하면 새 장으로 넘겨야 하는데, 그 시점은 ViewModel만 알기 때문이다.
         */
        fun onLastMealPageSelected(index: Int) {
            _uiState.update { state ->
                val last = state.lastMeal?.pages?.lastIndex ?: -1
                if (last < 0) state else state.copy(lastMealPage = index.coerceIn(0, last))
            }
        }

        /**
         * "다시 추천"을 누름(docs/design/last-meal-recommendation.md 2.1). 서버에 요청하고, 받아들여지면 끝날 때까지
         * [REFRESH_POLL_INTERVAL_MS]마다 조회해 상태를 바꾼다. 서버의 진행 만료(`refresh-timeout`, 기본 2분)만큼 기다린 뒤에는 멈춘다.
         *
         * 진행 중이거나 카드가 보이지 않거나 서버가 막은 경우([HomeLastMeal.canRefresh])에는 아무것도 보내지 않는다.
         * 거절(409)과 연결 실패는 [HomeEvent.ShowMessage]로 알리고, 홈의 다른 영역과 기존 장은 그대로 둔다.
         * 남은 횟수는 서버가 세므로([HomeLastMeal.refreshRemaining]) 앱이 줄이지 않는다.
         */
        fun onLastMealRefresh() {
            val state = _uiState.value
            val meal = state.lastMeal ?: return
            val date = meal.date ?: return
            if (lastMealRefreshJob?.isActive == true || !state.lastMealVisible || !meal.canRefresh) return
            // 화면 복귀 조회가 아직 오는 중이면 버린다. 늦게 온 그 결과가 다시 추천 상태를 덮어쓰지 않게 한다(리뷰 F4)
            lastMealJob?.cancel()
            val generation = ++lastMealGeneration
            _uiState.update { it.copy(lastMeal = it.lastMeal?.copy(refreshing = true)) }
            lastMealRefreshJob =
                viewModelScope.launch {
                    try {
                        val accepted = repository.refreshLastMeal(date)
                        if (generation == lastMealGeneration) applyLastMeal(accepted)
                        if (accepted.refreshing) {
                            pollLastMealRefresh(date)
                        } else if (generation == lastMealGeneration) {
                            announceRefreshResult(accepted)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        if (generation != lastMealGeneration) {
                            // 접수 응답이 유실돼도 서버에서 시작된 작업은 POST 없이 끝까지 확인한다.
                            pollLastMealRefresh(date)
                            return@launch
                        }
                        when (e.code) {
                            REFRESH_IN_PROGRESS -> {
                                _events.trySend(HomeEvent.ShowMessage(LastMealRefreshTexts.IN_PROGRESS))
                                pollLastMealRefresh(date)
                            }
                            REFRESH_UNAVAILABLE -> {
                                _events.trySend(HomeEvent.ShowMessage(LastMealRefreshTexts.UNAVAILABLE))
                                reloadAfterRejectedRefresh(date)
                            }
                            ApiException.NETWORK -> failRefresh(LastMealRefreshTexts.OFFLINE)
                            else -> failRefresh(LastMealRefreshTexts.FAILED)
                        }
                    } catch (e: Exception) {
                        if (generation != lastMealGeneration) {
                            pollLastMealRefresh(date)
                            return@launch
                        }
                        failRefresh(LastMealRefreshTexts.FAILED)
                    }
                }
        }

        /**
         * 다시 추천이 끝날 때까지 같은 날짜를 다시 읽는다. 조회가 한 번 실패해도 기한 안에서는 계속 읽는다.
         * 기한이 지나도 진행 중이면 진행 표시를 앱에서 내려 다시 누를 수 있게 한다. 서버도 이때쯤 진행을 만료시킨다.
         */
        private suspend fun pollLastMealRefresh(date: LocalDate) {
            var waited = 0L
            while (waited < REFRESH_TIMEOUT_MS) {
                delay(REFRESH_POLL_INTERVAL_MS)
                waited += REFRESH_POLL_INTERVAL_MS
                val generation = lastMealGeneration
                val meal = (fetch { repository.loadLastMeal(date) } as? Fetch.Loaded)?.value ?: continue
                if (generation != lastMealGeneration) continue
                applyLastMeal(meal)
                if (!meal.refreshing) {
                    announceRefreshResult(meal)
                    return
                }
            }
            failRefresh(LastMealRefreshTexts.TIMEOUT)
        }

        /** 409 UNAVAILABLE 뒤에 막힌 이유와 남은 횟수를 다시 읽는다. 읽지 못하면 진행 표시만 내린다 */
        private suspend fun reloadAfterRejectedRefresh(date: LocalDate) {
            val generation = lastMealGeneration
            val meal = (fetch { repository.loadLastMeal(date) } as? Fetch.Loaded)?.value
            if (generation != lastMealGeneration) return
            if (meal != null) applyLastMeal(meal) else clearRefreshing()
        }

        /** 끝난 다시 추천의 결과를 알린다. 성공하면 새 장으로 넘어가므로 따로 알리지 않는다 */
        private fun announceRefreshResult(meal: HomeLastMeal) {
            val message =
                when (meal.lastRefreshResult) {
                    LastMealRefreshResult.GOAL_MET -> LastMealRefreshTexts.GOAL_MET
                    LastMealRefreshResult.OVER_LIMIT -> LastMealRefreshTexts.OVER_LIMIT
                    LastMealRefreshResult.NO_CANDIDATE -> LastMealRefreshTexts.NO_CANDIDATE
                    LastMealRefreshResult.AI_FAILED -> LastMealRefreshTexts.AI_FAILED
                    LastMealRefreshResult.SUGGESTED, null -> null
                }
            message?.let { _events.trySend(HomeEvent.ShowMessage(it)) }
        }

        private fun failRefresh(message: String) {
            clearRefreshing()
            _events.trySend(HomeEvent.ShowMessage(message))
        }

        private fun clearRefreshing() {
            _uiState.update { it.copy(lastMeal = it.lastMeal?.copy(refreshing = false)) }
        }

        /**
         * 받은 추천을 상태에 넣는다. 숨김과 준비 전은 기존처럼 비운다. 카드를 보일지는 [clock]의 지금으로 정한다.
         * 장 수가 바뀌면(처음 받음, 다시 추천 성공) 가장 최근 장을 보이고, 같으면 보던 장을 유지한다.
         */
        private fun applyLastMeal(received: HomeLastMeal?) {
            val meal = received?.takeUnless { it.hidden || it.status == LastMealStatus.NOT_READY }
            val now = clock.instant()
            val visible = meal?.isVisibleAt(now) == true
            _uiState.update { state ->
                val pageCount = meal?.pages?.size ?: 0
                val page =
                    when {
                        pageCount == 0 -> 0
                        state.lastMeal?.pages?.size != pageCount -> pageCount - 1
                        else -> state.lastMealPage.coerceIn(0, pageCount - 1)
                    }
                state.copy(lastMeal = meal, lastMealVisible = visible, lastMealPage = page)
            }
            scheduleLastMealExpiry(meal?.expiresAt?.takeIf { visible }, now)
        }

        /**
         * [expiresAt]에 카드를 거둔다. 이전 예약은 지운다. 기다린 뒤 시계를 다시 읽지 않고 바로 거둔다.
         * 기기 시계를 바꾸면 예약 시각이 어긋날 수 있지만, 화면 복귀나 새로고침에서 다시 판단한다.
         */
        private fun scheduleLastMealExpiry(
            expiresAt: Instant?,
            now: Instant,
        ) {
            lastMealExpiryJob?.cancel()
            if (expiresAt == null) return
            lastMealExpiryJob =
                viewModelScope.launch {
                    delay(Duration.between(now, expiresAt).toMillis())
                    _uiState.update { it.copy(lastMealVisible = false) }
                }
        }

        /** 조회 하나를 부르고 결과를 [Fetch]로 돌려준다. 연결 실패(`ApiException.NETWORK`)만 오프라인으로 본다 */
        private suspend fun <T> fetch(block: suspend () -> T): Fetch<T> =
            try {
                Fetch.Loaded(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.code == ApiException.NETWORK) Fetch.Offline else Fetch.Failed
            } catch (e: Exception) {
                Fetch.Failed
            }

        /** 같은 날 섭취 칼로리가 늘었는지. 처음 불러오기와 날짜가 바뀐 경우는 늘지 않은 것으로 본다(D4) */
        private fun ateMore(
            before: TodayCalorie?,
            after: TodayCalorie?,
        ): Boolean = before != null && after != null && before.date == after.date && after.intakeKcal > before.intakeKcal

        private companion object {
            /** 다시 추천 진행을 다시 읽는 간격 */
            const val REFRESH_POLL_INTERVAL_MS = 2_000L

            /** 진행을 기다리는 최대 시간. 서버 `refresh-timeout` 기본값(2분)과 같다 */
            const val REFRESH_TIMEOUT_MS = 120_000L

            const val REFRESH_IN_PROGRESS = "LAST_MEAL_REFRESH_IN_PROGRESS"
            const val REFRESH_UNAVAILABLE = "LAST_MEAL_REFRESH_UNAVAILABLE"
        }

        /** 조회 하나의 결과 */
        private sealed interface Fetch<out T> {
            data class Loaded<T>(
                val value: T,
            ) : Fetch<T>

            data object Offline : Fetch<Nothing>

            data object Failed : Fetch<Nothing>

            val isOffline: Boolean get() = this == Offline
            val isError: Boolean get() = this == Failed
        }
    }
