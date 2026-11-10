package com.nyamnyam.feature.home.data

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.service.MemberNotificationService
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.HomeNotificationPage
import java.time.OffsetDateTime
import javax.inject.Inject

/**
 * [NotificationRepository] 구현. 알림함 API(`/api/v1/members/me/notifications`, S15P31E101-603)를 불러 모델로 옮긴다.
 * 다음 페이지 유무는 지금까지 받은 수와 전체 수로 정한다.
 */
class DefaultNotificationRepository
    @Inject
    constructor(
        private val service: MemberNotificationService,
    ) : NotificationRepository {
        override suspend fun loadPage(
            page: Int,
            size: Int,
        ): HomeNotificationPage {
            val response = apiCall({ service.getNotifications(page, size) }) { it.data }
            val items =
                response.items.map { item ->
                    HomeNotification(
                        id = item.id,
                        type = item.type,
                        title = item.title,
                        body = item.body,
                        data = item.`data`,
                        sentAt = OffsetDateTime.parse(item.sentAt),
                        read = item.read,
                    )
                }
            val seen = response.page.toLong() * response.propertySize + items.size
            return HomeNotificationPage(items = items, page = response.page, hasNext = seen < response.totalElements)
        }

        override suspend fun markRead(id: Long) {
            apiCallUnit { service.markRead(id) }
        }
    }
