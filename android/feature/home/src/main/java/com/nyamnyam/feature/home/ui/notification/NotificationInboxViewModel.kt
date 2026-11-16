package com.nyamnyam.feature.home.ui.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.NotificationRepository
import com.nyamnyam.feature.home.data.model.HomeNotification
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

/**
 * 알림함 화면(H4)의 상태(S15P31E101-615 D6·D9).
 *
 * @property items 지금까지 받은 알림 중 안 읽은 것. 최신순이다. 읽은 알림은 보이지 않는다(S15P31E101-736)
 * @property isLoading 보여 줄 알림 없이 첫 페이지를 받는 중
 * @property error 첫 페이지를 받지 못했다. 목록 대신 오류와 다시 시도를 보인다
 * @property isOffline [error]의 원인이 연결 실패다
 * @property hasNext 다음 페이지가 있다
 * @property isLoadingMore 다음 페이지를 받는 중
 * @property loadMoreError 다음 페이지를 받지 못했다. 목록은 두고 끝에 다시 시도를 보인다
 */
data class NotificationInboxUiState(
    val items: List<HomeNotification> = emptyList(),
    val isLoading: Boolean = false,
    val error: Boolean = false,
    val isOffline: Boolean = false,
    val hasNext: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadMoreError: Boolean = false,
) {
    val isEmpty: Boolean get() = !isLoading && !error && items.isEmpty()
}

/** 알림함이 한 번만 처리하는 이동. :app이 경로를 연다 */
sealed interface NotificationInboxEvent {
    /** 그 주의 주간 리포트를 연다 */
    data class OpenWeeklyReport(
        val weekStartDate: LocalDate,
    ) : NotificationInboxEvent

    /** 끼니 추천 알림. 홈으로 돌아가 말풍선의 추천을 보게 한다 */
    data object BackToHome : NotificationInboxEvent

    /** 새 배지 알림. 성장 탭에서 받은 배지를 보게 한다(S15P31E101-616) */
    data object OpenGrowth : NotificationInboxEvent
}

@HiltViewModel
class NotificationInboxViewModel
    @Inject
    constructor(
        private val repository: NotificationRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(NotificationInboxUiState(isLoading = true))
        val uiState: StateFlow<NotificationInboxUiState> = _uiState.asStateFlow()

        private val _events = Channel<NotificationInboxEvent>(Channel.BUFFERED)
        val events: Flow<NotificationInboxEvent> = _events.receiveAsFlow()

        private var nextPage = 0
        private var loadJob: Job? = null

        /** 이 화면에서 누른 알림. 읽음 요청이 서버에 닿기 전에 다음 페이지로 또 와도 다시 보이지 않게 한다 */
        private val dismissed = mutableSetOf<Long>()

        init {
            loadFirst()
        }

        /** 첫 페이지를 받지 못한 뒤의 "다시 시도" */
        fun onRetry() {
            loadFirst()
        }

        /** 목록 끝에 닿았다. 다음 페이지가 있고 받는 중이 아니면 한 번만 받는다 */
        fun onLoadMore() {
            val state = _uiState.value
            if (!state.hasNext || loadJob?.isActive == true) return
            _uiState.update { it.copy(isLoadingMore = true, loadMoreError = false) }
            loadJob =
                viewModelScope.launch {
                    try {
                        val known =
                            _uiState.value.items
                                .map { it.id }
                                .toSet()
                        val (items, hasNext) = loadVisible(nextPage, known)
                        _uiState.update { current ->
                            // 그 사이에 다시 보낸 알림이 앞 페이지에서 밀려 오면 같은 ID가 두 번 보이지 않게 한다
                            val shown = current.items.map { it.id }.toSet()
                            current.copy(
                                items = current.items + items.filterNot { it.id in shown },
                                hasNext = hasNext,
                                isLoadingMore = false,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isLoadingMore = false, loadMoreError = true) }
                    }
                }
        }

        /**
         * 항목을 눌렀다. 화면에서 먼저 목록에서 빼고 서버에 읽음을 알린다(S15P31E101-736). 서버 실패는 이동을 막지 않는다(D8).
         * 다음에 열 때 서버의 상태로 다시 맞춰져, 읽음이 저장되지 않았으면 다시 보인다.
         *
         * 홈으로 돌아가는 알림은 이 화면을 닫으므로 읽음 요청을 [READ_WAIT_MILLIS]까지 기다린 뒤 이동한다.
         * 기다리지 않으면 화면이 닫히며 요청이 취소되거나, 홈이 먼저 안 읽은 수를 읽어 점이 남는다(리뷰 F1)
         */
        fun onClick(item: HomeNotification) {
            val destination = notificationDestination(item)
            val read =
                if (item.read) {
                    null
                } else {
                    dismissed += item.id
                    _uiState.update { state -> state.copy(items = state.items.filterNot { it.id == item.id }) }
                    viewModelScope.launch { markReadQuietly(item.id) }
                }
            if (destination == null) return
            if (read == null || destination != NotificationInboxEvent.BackToHome) {
                _events.trySend(destination)
                return
            }
            viewModelScope.launch {
                withTimeoutOrNull(READ_WAIT_MILLIS) { read.join() }
                _events.send(destination)
            }
        }

        private suspend fun markReadQuietly(id: Long) {
            try {
                repository.markRead(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 다시 보내지 않는다. 다음에 열면 서버 기준으로 안 읽음이 다시 보인다
            }
        }

        private fun loadFirst() {
            loadJob?.cancel()
            _uiState.value = NotificationInboxUiState(isLoading = true)
            loadJob =
                viewModelScope.launch {
                    try {
                        val (items, hasNext) = loadVisible(0, emptySet())
                        _uiState.value = NotificationInboxUiState(items = items, hasNext = hasNext)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val offline = (e as? ApiException)?.code == ApiException.NETWORK
                        _uiState.value = NotificationInboxUiState(error = true, isOffline = offline)
                    }
                }
        }

        /**
         * [start] 페이지부터 받아 보여 줄 알림이 하나라도 생기거나 마지막 페이지에 닿을 때까지 이어 받는다.
         * 화면 끝의 다음 페이지 요청은 목록 길이가 바뀔 때만 다시 불리므로, 모두 읽은 페이지에서 멈추지 않게 여기서 넘긴다.
         * 받은 다음 페이지 번호는 [nextPage]에 남긴다.
         */
        private suspend fun loadVisible(
            start: Int,
            known: Set<Long>,
        ): Pair<List<HomeNotification>, Boolean> {
            var page = start
            while (true) {
                val result = repository.loadPage(page, PAGE_SIZE)
                nextPage = result.page + 1
                val visible = result.items.filter { !it.read && it.id !in dismissed && it.id !in known }
                if (visible.isNotEmpty() || !result.hasNext) return visible to result.hasNext
                page = nextPage
            }
        }

        companion object {
            /** 한 번에 받는 알림 수 */
            const val PAGE_SIZE = 20

            /** 홈으로 돌아가기 전에 읽음 요청을 기다리는 최대 시간. 느린 연결에서도 이동이 오래 막히지 않게 짧게 둔다 */
            const val READ_WAIT_MILLIS = 1_500L
        }
    }

internal fun notificationDestination(item: HomeNotification): NotificationInboxEvent? =
    when (item.type) {
        HomeNotification.TYPE_WEEKLY_REPORT ->
            item.data[HomeNotification.DATA_WEEK_START_DATE]?.let { week ->
                try {
                    NotificationInboxEvent.OpenWeeklyReport(LocalDate.parse(week))
                } catch (e: DateTimeParseException) {
                    null
                }
            }
        HomeNotification.TYPE_LAST_MEAL -> NotificationInboxEvent.BackToHome
        HomeNotification.TYPE_BADGE -> NotificationInboxEvent.OpenGrowth
        else -> null
    }
