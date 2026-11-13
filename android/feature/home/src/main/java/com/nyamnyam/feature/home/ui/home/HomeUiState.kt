package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import com.nyamnyam.feature.home.data.model.TodayCalorie
import com.nyamnyam.feature.home.ui.notification.NotificationInboxEvent
import java.time.Instant
import java.time.LocalDate

/**
 * [HomeScreen]이 그리는 불변 상태(플랜 S15P31E101-194 D4).
 * 스트릭과 오늘 칼로리는 따로 불러오고 따로 성공·실패한다(플랜 S15P31E101-208 D3).
 *
 * @property streaks 마지막으로 받은 스트릭 값. ViewModel 메모리에만 있으며, 처음 불러오기 전과 처음 불러오기에 실패했을 때는 null이다(D5)
 * @property calorie 마지막으로 받은 오늘 칼로리. 보관 방식은 [streaks]와 같다
 * @property isLoading 보여 줄 값 없이 불러오는 중
 * @property isRefreshing 당겨서 새로고침 표시를 보이는 중(D6)
 * @property isOffline 마지막 불러오기에서 스트릭이나 칼로리 중 하나라도 연결 실패(`ApiException.NETWORK`)로 끝났다(REQ-HOME-06)
 * @property hasError 마지막 스트릭 불러오기가 연결 실패가 아닌 오류(5xx, `UNKNOWN` 등)로 끝났다. 오프라인으로 보지 않는다
 * @property calorieError 마지막 칼로리 불러오기가 연결 실패가 아닌 오류로 끝났다
 * @property kkugiCheer 같은 날 섭취 칼로리가 늘어난 횟수. 값이 바뀔 때마다 꾸기가 한 번 뛴다(플랜 S15P31E101-208 D4, REQ-HOME-05)
 */
data class HomeUiState(
    val streaks: HomeStreaks? = null,
    val calorie: TodayCalorie? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val hasError: Boolean = false,
    val calorieError: Boolean = false,
    val kkugiCheer: Int = 0,
    val dietWeek: HomeDietWeek? = null,
    val workoutWeek: HomeWorkoutWeek? = null,
    val weeklySummaryError: Boolean = false,
    val lastMeal: HomeLastMeal? = null,
    /** 프로필이 바뀌어 다시 계산할지 묻는 중이다. 남은 칼로리 영역에 안내하고, 누르면 목표 칼로리 화면으로 간다(S15P31E101-577) */
    val recalcPending: Boolean = false,
    /** 가장 최근 주간 리포트의 주 시작일. 없으면 리포트 카드를 비활성으로 둔다(S15P31E101-601 D9) */
    val latestReportWeek: LocalDate? = null,
    /** 안 읽은 알림 수. 1 이상이면 종 아이콘에 점을 보인다. 읽지 못하면 0으로 둔다(S15P31E101-615 D5) */
    val unreadNotificationCount: Long = 0,
    val notifications: List<HomeNotification> = emptyList(),
) {
    /**
     * 오프라인 배너의 기준 시각. 오프라인이고 마지막 값이 있을 때만 있다. 값이 없으면 배너는 연결 없음 안내를 보인다.
     * 스트릭과 칼로리 중 더 오래된 값의 시각을 쓴다. 한쪽만 연결에 실패해도 화면에서 가장 오래된 값의 기준을 알린다(리뷰 F3)
     */
    val offlineSince: Instant?
        get() = if (isOffline) listOfNotNull(streaks?.loadedAt, calorie?.loadedAt).minOrNull() else null

    /** 촬영 버튼을 비활성 모양으로 그릴지. 누름은 받되 이동하지 않고 이유를 알린다(D8, ADR-0023) */
    val isCaptureUnavailable: Boolean get() = isOffline
}

/** 화면이 한 번만 처리하는 일. [HomeViewModel.events]로 나간다. */
sealed interface HomeEvent {
    /** 촬영 버튼을 눌렀고 기록할 수 있다. :app이 식사 탭으로 보낸다(D8). -209가 목적지를 카메라 화면으로 바꾼다 */
    data object NavigateToCapture : HomeEvent

    data class OpenNotification(
        val destination: NotificationInboxEvent,
    ) : HomeEvent

    /** 스낵바로 알릴 문구 */
    data class ShowMessage(
        val message: String,
    ) : HomeEvent
}
