package com.nyamnyam.feature.home.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.HomeRepository
import com.nyamnyam.feature.home.data.NotificationRepository
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.data.model.TodayCalorie
import com.nyamnyam.feature.home.ui.notification.notificationDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 홈 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 *
 * 만들어질 때 한 번 불러오고, 화면이 다시 보일 때([onResumed])와 당겨서 새로고침([onRefresh])에 다시 불러온다(D6).
 * 스트릭과 오늘 칼로리는 함께 부르되 따로 성공·실패한다(플랜 S15P31E101-208 D3).
 * 마지막 성공 값은 이 ViewModel 메모리에만 두며, 다시 불러오는 동안과 실패한 뒤에도 지우지 않는다(D5).
 * 연결 실패(`ApiException.NETWORK`)는 오프라인으로, 그 밖의 실패는 오류로 본다. 오류일 때는 촬영 버튼을 막지 않는다.
 */
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val repository: HomeRepository,
        private val notificationRepository: NotificationRepository,
    ) : ViewModel() {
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

        /** 촬영 버튼. 오프라인이면 이동하지 않고 이유를 알린다(D8, ADR-0023) */
        fun onCaptureClicked() {
            val event =
                if (_uiState.value.isCaptureUnavailable) {
                    HomeEvent.ShowMessage(HomeTexts.CAPTURE_OFFLINE_REASON)
                } else {
                    HomeEvent.NavigateToCapture
                }
            _events.trySend(event)
        }

        /**
         * 스트릭과 오늘 칼로리를 함께 불러온다. 이미 불러오는 중이면 새로 보내지 않고 그 결과를 기다린다. 이때 [userRefresh]이면 새로고침 표시만 켠다.
         * 보여 줄 값이 없을 때만 불러오는 중([HomeUiState.isLoading])을 켜고, 값이 있으면 그대로 둔 채 뒤에서 불러온다.
         * 실패한 쪽은 마지막 값을 지우지 않는다. 연결 실패가 하나라도 있으면 오프라인이다(D3).
         */
        private fun load(userRefresh: Boolean) {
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
            loadLastMeal()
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

        /** 추천 조회가 늦거나 실패해도 홈의 다른 영역은 그대로 보여 준다. */
        private fun loadLastMeal() {
            if (lastMealJob?.isActive == true) return
            lastMealJob =
                viewModelScope.launch {
                    val result = fetch { repository.loadLastMeal() }
                    val lastMeal = (result as? Fetch.Loaded)?.value
                    _uiState.update { state ->
                        state.copy(
                            lastMeal =
                                lastMeal?.takeUnless {
                                    it.hidden || it.status == LastMealStatus.NOT_READY
                                },
                        )
                    }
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
