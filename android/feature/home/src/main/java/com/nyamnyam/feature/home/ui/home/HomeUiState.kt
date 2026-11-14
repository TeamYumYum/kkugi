package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealPage
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import com.nyamnyam.feature.home.data.model.TodayCalorie
import com.nyamnyam.feature.home.ui.notification.NotificationInboxEvent
import java.time.Instant
import java.time.LocalDate

/**
 * [GHomeScreen]이 그리는 불변 상태(플랜 S15P31E101-194 D4).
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
    /**
     * 마지막 끼니 카드를 지금 보일지([HomeLastMeal.isVisibleAt]). ViewModel이 받을 때 시계로 정하고, 거두는 시각
     * ([HomeLastMeal.expiresAt])이 되면 false로 바꾼다. [lastMeal]은 그대로 남으므로 카드는 이 값을 봐야 한다
     */
    val lastMealVisible: Boolean = false,
    /** 카드가 보이는 장의 순서(0부터, [HomeLastMeal.pages]). 다시 추천이 성공하면 새 장으로 넘어간다 */
    val lastMealPage: Int = 0,
    /** 프로필이 바뀌어 다시 계산할지 묻는 중이다(S15P31E101-577). E05 홈은 남은 칼로리를 보이지 않아 쓰지 않는다 */
    val recalcPending: Boolean = false,
    /** 가장 최근 주간 리포트의 주 시작일. 없으면 레일의 리포트 단추를 비활성으로 둔다(S15P31E101-601 D9) */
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

    /** 카드가 지금 보이는 추천 장. 장이 없으면 null이다 */
    val lastMealCurrentPage: HomeLastMealPage?
        get() = lastMeal?.pages?.getOrNull(lastMealPage)

    /** 안 읽은 주간 리포트 알림이 있다. 홈 레일의 "리포트" 단추에 점을 보인다(E05). [notifications]는 최근 열 건이다 */
    val hasUnreadReport: Boolean
        get() = notifications.any { it.type == HomeNotification.TYPE_WEEKLY_REPORT && !it.read }
}

/** 화면이 한 번만 처리하는 일. [HomeViewModel.events]로 나간다. */
sealed interface HomeEvent {
    data class OpenNotification(
        val destination: NotificationInboxEvent,
    ) : HomeEvent

    /** 스낵바로 알릴 문구 */
    data class ShowMessage(
        val message: String,
    ) : HomeEvent
}

/**
 * 다시 추천을 누른 뒤 스낵바로 알리는 문구(docs/design/last-meal-recommendation.md 2.1의 "다시 추천 화면과 조회" 표).
 * 성공은 새 장으로 넘어가므로 문구가 없다. 홈 문구 모음([HomeTexts])으로 옮겨도 된다
 */
internal object LastMealRefreshTexts {
    const val IN_PROGRESS = "이미 다른 조합을 찾고 있어요"
    const val UNAVAILABLE = "지금은 다시 추천할 수 없어요"
    const val GOAL_MET = "오늘 목표를 거의 채워서 새 추천은 없어요"
    const val OVER_LIMIT = "남은 칼로리가 많아 새 조합을 만들지 않았어요"
    const val NO_CANDIDATE = "다른 조합을 찾지 못했어요"
    const val AI_FAILED = "추천을 만들지 못했어요. 잠시 뒤 다시 눌러 주세요"
    const val TIMEOUT = "추천이 늦어지고 있어요. 잠시 뒤 다시 눌러 주세요"
    const val OFFLINE = "연결이 없어 다시 추천하지 못했어요"
    const val FAILED = "다시 추천을 요청하지 못했어요"
}
