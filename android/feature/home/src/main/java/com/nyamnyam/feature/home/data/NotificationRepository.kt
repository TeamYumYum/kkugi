package com.nyamnyam.feature.home.data

import com.nyamnyam.feature.home.data.model.HomeNotificationPage

/**
 * 알림함 화면(H4)의 데이터 창구(S15P31E101-615 D3). 알림은 Member 컨텍스트가 남기고 폰은 읽고 읽음으로만 한다.
 * 실패는 모두 `ApiException`으로 던진다. 연결 실패는 `ApiException.NETWORK`다.
 */
interface NotificationRepository {
    /** 보낸 시각 최신순 한 페이지. [page]는 0부터다 */
    suspend fun loadPage(
        page: Int,
        size: Int,
    ): HomeNotificationPage

    /** 그 알림을 읽음으로 한다. 이미 읽었어도 성공한다 */
    suspend fun markRead(id: Long)
}
