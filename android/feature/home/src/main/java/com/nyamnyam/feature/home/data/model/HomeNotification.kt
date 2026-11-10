package com.nyamnyam.feature.home.data.model

import java.time.OffsetDateTime

/**
 * 알림함의 알림 한 건(S15P31E101-603 응답을 옮긴 것). 같은 알림을 다시 보내면 서버가 덮어쓰므로 [id]가 같아도 내용과 [sentAt]이 바뀔 수 있다.
 *
 * @property type 알림 키의 콜론 앞부분. 지금은 [TYPE_LAST_MEAL], [TYPE_WEEKLY_REPORT]이고 늘어날 수 있다
 * @property data 화면을 열 때 쓰는 추가 데이터. 주간 리포트는 [DATA_WEEK_START_DATE]를 싣는다
 */
data class HomeNotification(
    val id: Long,
    val type: String,
    val title: String,
    val body: String,
    val data: Map<String, String>,
    val sentAt: OffsetDateTime,
    val read: Boolean,
) {
    companion object {
        const val TYPE_LAST_MEAL = "LAST_MEAL"
        const val TYPE_WEEKLY_REPORT = "WEEKLY_REPORT"
        const val TYPE_BADGE = "BADGE"
        const val DATA_WEEK_START_DATE = "weekStartDate"
    }
}

/** 알림함 한 페이지. [hasNext]이면 다음 페이지가 있다 */
data class HomeNotificationPage(
    val items: List<HomeNotification>,
    val page: Int,
    val hasNext: Boolean,
)
