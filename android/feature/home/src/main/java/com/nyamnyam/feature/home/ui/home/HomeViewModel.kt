package com.nyamnyam.feature.home.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.HomeRepository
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
import javax.inject.Inject

/**
 * 홈 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 *
 * 만들어질 때 한 번 불러오고, 화면이 다시 보일 때([onResumed])와 당겨서 새로고침([onRefresh])에 다시 불러온다(D6).
 * 마지막 성공 값은 이 ViewModel 메모리에만 두며, 다시 불러오는 동안과 실패한 뒤에도 지우지 않는다(D5).
 * 연결 실패(`ApiException.NETWORK`)는 오프라인으로, 그 밖의 실패는 오류로 본다. 오류일 때는 촬영 버튼을 막지 않는다.
 */
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val repository: HomeRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
        val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

        private val _events = Channel<HomeEvent>(Channel.BUFFERED)

        /** 화면이 한 번만 처리할 일(이동, 스낵바). 화면이 없을 때 생긴 일은 다음 수집 때 받는다 */
        val events: Flow<HomeEvent> = _events.receiveAsFlow()

        private var loadJob: Job? = null

        /** 만들어진 직후의 첫 RESUME은 [init]의 첫 불러오기와 겹치므로 건너뛴다 */
        private var resumedOnce = false

        init {
            load(userRefresh = false)
        }

        /** 화면이 다시 보인다(RESUMED). 다른 탭이나 화면에서 돌아오면 다시 불러온다(REQ-HOME-05의 스트릭 몫) */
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
         * 스트릭을 불러온다. 이미 불러오는 중이면 새로 보내지 않고 그 결과를 기다린다. 이때 [userRefresh]이면 새로고침 표시만 켠다.
         * 보여 줄 값이 없을 때만 불러오는 중([HomeUiState.isLoading])을 켜고, 값이 있으면 그대로 둔 채 뒤에서 불러온다.
         */
        private fun load(userRefresh: Boolean) {
            if (loadJob?.isActive == true) {
                if (userRefresh) _uiState.update { it.copy(isRefreshing = true) }
                return
            }
            _uiState.update { it.copy(isLoading = it.streaks == null, isRefreshing = userRefresh) }
            loadJob =
                viewModelScope.launch {
                    try {
                        val streaks = repository.loadStreaks()
                        _uiState.update { it.copy(streaks = streaks, isOffline = false, hasError = false) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        val offline = e.code == ApiException.NETWORK
                        _uiState.update { it.copy(isOffline = offline, hasError = !offline) }
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isOffline = false, hasError = true) }
                    }
                    _uiState.update { it.copy(isLoading = false, isRefreshing = false) }
                }
        }
    }
