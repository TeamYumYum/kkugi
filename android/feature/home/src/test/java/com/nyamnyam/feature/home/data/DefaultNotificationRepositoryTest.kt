package com.nyamnyam.feature.home.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseMemberNotificationPageResponse
import com.nyamnyam.core.network.generated.model.ApiResponseUnreadNotificationCountResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.service.MemberNotificationService
import com.nyamnyam.feature.home.data.model.HomeNotification
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.time.OffsetDateTime

/**
 * 플랜 S15P31E101-615 T1·T2. 알림함 응답을 모델로 옮기는지, 다음 페이지 유무를 바르게 정하는지, 읽음 요청과 안 읽은 수를 그대로 쓰는지 본다.
 * 응답은 서버가 보내는 JSON 문자열을 [NetworkJson]으로 읽어 만든다.
 */
class DefaultNotificationRepositoryTest {
    private val pageBody =
        """
        {"success":true,"data":{"items":[
        {"id":12,"type":"WEEKLY_REPORT","title":"지난주 리포트가 도착했어요","body":"지난주 식단과 운동을 한눈에 확인해 보세요.",
         "data":{"weekStartDate":"2026-11-02"},"sentAt":"2026-11-09T09:00:00+09:00","read":false},
        {"id":11,"type":"LAST_MEAL","title":"오늘의 마지막 끼니","body":"비빔밥 어때요?",
         "data":{"type":"LAST_MEAL","date":"2026-11-08"},"sentAt":"2026-11-08T18:00:00+09:00","read":true}],
        "page":0,"size":2,"totalElements":3},"error":null}
        """.trimIndent()

    // T1
    @Test
    fun mapsPageAndKnowsThereIsMore() =
        runTest {
            val service =
                FakeService(page = { Response.success(NetworkJson.decodeFromString<ApiResponseMemberNotificationPageResponse>(pageBody)) })
            val page = DefaultNotificationRepository(service).loadPage(0, 2)

            assertEquals(listOf(0 to 2), service.pageCalls)
            assertEquals(2, page.items.size)
            val first = page.items.first()
            assertEquals(12L, first.id)
            assertEquals(HomeNotification.TYPE_WEEKLY_REPORT, first.type)
            assertEquals("지난주 리포트가 도착했어요", first.title)
            assertEquals(mapOf("weekStartDate" to "2026-11-02"), first.data)
            assertEquals(OffsetDateTime.parse("2026-11-09T09:00:00+09:00"), first.sentAt)
            assertFalse(first.read)
            assertTrue(page.items[1].read)
            // 0쪽 2개를 받았고 전체가 3개라 다음 쪽이 있다
            assertTrue(page.hasNext)
        }

    @Test
    fun lastPageHasNoNext() =
        runTest {
            val body = pageBody.replace("\"page\":0,\"size\":2,\"totalElements\":3", "\"page\":1,\"size\":2,\"totalElements\":4")
            val service =
                FakeService(page = { Response.success(NetworkJson.decodeFromString<ApiResponseMemberNotificationPageResponse>(body)) })

            assertFalse(DefaultNotificationRepository(service).loadPage(1, 2).hasNext)
        }

    // T2
    @Test
    fun marksReadByIdAndReadsUnreadCount() =
        runTest {
            val service =
                FakeService(
                    unread = {
                        Response.success(
                            NetworkJson.decodeFromString<ApiResponseUnreadNotificationCountResponse>(
                                """{"success":true,"data":{"unreadCount":2},"error":null}""",
                            ),
                        )
                    },
                )
            DefaultNotificationRepository(service).markRead(12)
            assertEquals(listOf(12L), service.readCalls)

            val home = DefaultHomeRepository(unused(), unused(), java.time.Clock.systemUTC(), null, service)
            assertEquals(2L, home.loadUnreadNotificationCount())
        }

    @Test
    fun failuresAreApiExceptions() =
        runTest {
            val service =
                FakeService(
                    page = {
                        Response.error(
                            500,
                            """{"success":false,"data":null,"error":{"code":"INTERNAL_ERROR","message":"x"}}""".toResponseBody(
                                "application/json".toMediaType(),
                            ),
                        )
                    },
                )
            val error = runCatching { DefaultNotificationRepository(service).loadPage(0, 20) }.exceptionOrNull()
            assertTrue(error is ApiException)
        }

    private class FakeService(
        private val page: suspend () -> Response<ApiResponseMemberNotificationPageResponse> = { error("unused") },
        private val unread: suspend () -> Response<ApiResponseUnreadNotificationCountResponse> = { error("unused") },
    ) : MemberNotificationService {
        val pageCalls = mutableListOf<Pair<Int, Int>>()
        val readCalls = mutableListOf<Long>()

        override suspend fun getNotifications(
            page: Int,
            size: Int,
        ): Response<ApiResponseMemberNotificationPageResponse> {
            pageCalls += page to size
            return this.page()
        }

        override suspend fun getUnreadCount(): Response<ApiResponseUnreadNotificationCountResponse> = unread()

        override suspend fun markRead(notificationId: Long): Response<ApiResponseVoid> {
            readCalls += notificationId
            return Response.success(NetworkJson.decodeFromString<ApiResponseVoid>("""{"success":true,"data":null,"error":null}"""))
        }
    }

    /** 이 테스트에서 부르지 않는 서비스. 부르면 실패한다 */
    private inline fun <reified T> unused(): T =
        java.lang.reflect.Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            error("unused: ${method.name}")
        } as T
}
