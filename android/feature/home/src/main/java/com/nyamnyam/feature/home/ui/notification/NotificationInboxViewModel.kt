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
 * @property items 지금까지 받은 알림. 최신순이다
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

    /** 새 뱃지 알림. 성장 탭에서 받은 뱃지를 보게 한다(S15P31E101-616) */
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
                        val page = repository.loadPage(nextPage, PAGE_SIZE)
                        nextPage = page.page + 1
                        _uiState.update { current ->
                            // 그 사이에 다시 보낸 알림이 앞 페이지에서 밀려 오면 같은 ID가 두 번 보이지 않게 한다
                            val known = current.items.map { it.id }.toSet()
                            current.copy(
                                items = current.items + page.items.filterNot { it.id in known },
                                hasNext = page.hasNext,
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
         * 항목을 눌렀다. 화면에서 먼저 읽음으로 바꾸고 서버에 알린다. 서버 실패는 이동을 막지 않는다(D8).
         * 다음에 열 때 서버의 상태로 다시 맞춰진다.
         *
         * 홈으로 돌아가는 알림은 이 화면을 닫으므로 읽음 요청을 [READ_WAIT_MILLIS]까지 기다린 뒤 이동한다.
         * 기다리지 않으면 화면이 닫히며 요청이 취소되거나, 홈이 먼저 안 읽은 수를 읽어 점이 남는다(리뷰 F1)
         */
        fun onClick(item: HomeNotification) {
            val destination = destinationOf(item)
            val read =
                if (item.read) {
                    null
                } else {
                    _uiState.update { state ->
                        state.copy(items = state.items.map { if (it.id == item.id) it.copy(read = true) else it })
                    }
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
                        val page = repository.loadPage(0, PAGE_SIZE)
                        nextPage = page.page + 1
                        _uiState.value = NotificationInboxUiState(items = page.items, hasNext = page.hasNext)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val offline = (e as? ApiException)?.code == ApiException.NETWORK
                        _uiState.value = NotificationInboxUiState(error = true, isOffline = offline)
                    }
                }
        }

        private fun destinationOf(item: HomeNotification): NotificationInboxEvent? =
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

        companion object {
            /** 한 번에 받는 알림 수 */
            const val PAGE_SIZE = 20

            /** 홈으로 돌아가기 전에 읽음 요청을 기다리는 최대 시간. 느린 연결에서도 이동이 오래 막히지 않게 짧게 둔다 */
            const val READ_WAIT_MILLIS = 1_500L
        }
    }
