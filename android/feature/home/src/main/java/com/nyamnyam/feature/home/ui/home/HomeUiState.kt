package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.model.HomeStreaks
import java.time.Instant

/**
 * [HomeScreen]이 그리는 불변 상태(플랜 S15P31E101-194 D4).
 *
 * @property streaks 마지막으로 받은 스트릭 값. ViewModel 메모리에만 있으며, 처음 불러오기 전과 처음 불러오기에 실패했을 때는 null이다(D5)
 * @property isLoading 보여 줄 값 없이 불러오는 중
 * @property isRefreshing 당겨서 새로고침 표시를 보이는 중(D6)
 * @property isOffline 마지막 불러오기가 연결 실패(`ApiException.NETWORK`)로 끝났다(D5, REQ-HOME-06)
 * @property hasError 마지막 불러오기가 연결 실패가 아닌 오류(5xx, `UNKNOWN` 등)로 끝났다. 오프라인으로 보지 않는다
 */
data class HomeUiState(
    val streaks: HomeStreaks? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val hasError: Boolean = false,
) {
    /** 오프라인 배너의 기준 시각. 오프라인이고 마지막 값이 있을 때만 있다. 값이 없으면 배너는 연결 없음 안내를 보인다 */
    val offlineSince: Instant? get() = if (isOffline) streaks?.loadedAt else null

    /** 촬영 버튼을 비활성 모양으로 그릴지. 누름은 받되 이동하지 않고 이유를 알린다(D8, ADR-0023) */
    val isCaptureUnavailable: Boolean get() = isOffline
}

/** 화면이 한 번만 처리하는 일. [HomeViewModel.events]로 나간다. */
sealed interface HomeEvent {
    /** 촬영 버튼을 눌렀고 기록할 수 있다. :app이 식사 탭으로 보낸다(D8). -209가 목적지를 카메라 화면으로 바꾼다 */
    data object NavigateToCapture : HomeEvent

    /** 스낵바로 알릴 문구 */
    data class ShowMessage(
        val message: String,
    ) : HomeEvent
}
