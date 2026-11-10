package com.nyamnyam.feature.home.ui.notification

import com.nyamnyam.feature.home.data.NotificationRepository
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.HomeNotificationPage
import java.time.OffsetDateTime

/** 알림함 테스트의 알림 한 건. 시각은 한국 시간 문자열이다 */
internal fun notification(
    id: Long,
    sentAt: String,
    type: String = HomeNotification.TYPE_LAST_MEAL,
    read: Boolean = false,
    data: Map<String, String> = emptyMap(),
): HomeNotification =
    HomeNotification(
        id = id,
        type = type,
        title = "제목 $id",
        body = "본문 $id",
        data = data,
        sentAt = OffsetDateTime.parse(sentAt),
        read = read,
    )

/** 페이지마다 정해 둔 결과를 돌려주는 저장소. 부른 페이지와 읽음 요청을 남긴다 */
internal class FakeNotificationRepository(
    var pages: Map<Int, HomeNotificationPage> = emptyMap(),
    var pageError: Exception? = null,
    var readError: Exception? = null,
    var readGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null,
) : NotificationRepository {
    val pageCalls = mutableListOf<Int>()
    val readCalls = mutableListOf<Long>()

    /** 끝난 읽음 요청 수. [readGate]가 열려야 늘어난다 */
    var readsDone: Int = 0
        private set

    override suspend fun loadPage(
        page: Int,
        size: Int,
    ): HomeNotificationPage {
        pageCalls += page
        pageError?.let { throw it }
        return pages[page] ?: HomeNotificationPage(emptyList(), page, hasNext = false)
    }

    override suspend fun markRead(id: Long) {
        readCalls += id
        readGate?.await()
        readsDone++
        readError?.let { throw it }
    }
}
