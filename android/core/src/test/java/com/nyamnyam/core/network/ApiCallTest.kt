package com.nyamnyam.core.network

import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 응답 포장 해제와 오류 변환(API 규약 11장, 인증 설계 6장). */
class ApiCallTest {
    private val server = MockWebServer()
    private lateinit var service: TestService

    @Before
    fun setUp() {
        server.start()
        service = testService(server)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun login() = apiCall({ service.login("kakao", SocialLoginRequest(providerToken = "t")) }) { it.data }

    private suspend fun expectFailure(): ApiException {
        try {
            login()
        } catch (e: ApiException) {
            return e
        }
        fail("ApiException이 나야 한다")
        error("unreachable")
    }

    @Test
    fun returnsDataOnSuccess() =
        runTest {
            server.enqueue(
                MockResponse().setBody("""{"success":true,"data":{"accessToken":"a","refreshToken":"r","onboarded":true,"memberId":1}}"""),
            )

            val data = login()

            assertEquals("a", data.accessToken)
        }

    @Test
    fun throwsCodeOnErrorBody() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(401)
                    .setBody("""{"success":false,"data":null,"error":{"code":"AUTH_SOCIAL_TOKEN_INVALID","message":"소셜 토큰이 유효하지 않다"}}"""),
            )

            val e = expectFailure()

            assertEquals(401, e.status)
            assertEquals("AUTH_SOCIAL_TOKEN_INVALID", e.code)
        }

    @Test
    fun throwsUnknownOnMissingData() =
        runTest {
            server.enqueue(MockResponse().setBody("""{"success":false,"data":null,"error":null}"""))
            server.enqueue(MockResponse().setResponseCode(502).setBody("<html>Bad Gateway</html>"))

            val missingData = expectFailure()
            val notJson = expectFailure()

            assertEquals(ApiException.UNKNOWN, missingData.code)
            assertEquals(502, notJson.status)
            assertEquals(ApiException.UNKNOWN, notJson.code)
        }

    @Test
    fun unreadableBodyBecomesUnknown() =
        runTest {
            // 계약과 다른 값(새 enum 값, 타입 불일치)이 와도 앱이 죽지 않고 ApiException이 된다
            server.enqueue(
                MockResponse().setBody(
                    """{"success":true,"data":{"accessToken":"a","refreshToken":"r","onboarded":"maybe","memberId":1}}""",
                ),
            )

            val e = expectFailure()

            assertEquals(ApiException.UNKNOWN, e.code)
        }

    @Test
    fun wrapsNetworkFailure() =
        runTest {
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

            val e = expectFailure()

            assertNull(e.status)
            assertEquals(ApiException.NETWORK, e.code)
        }
}
