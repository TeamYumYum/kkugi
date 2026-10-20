package com.nyamnyam.core.network

import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 보호 API에만 Bearer 헤더를 싣는다(인증 설계 3·4장). */
class BearerInterceptorTest {
    private val server = MockWebServer()
    private var token: String? = null
    private lateinit var service: TestService

    @Before
    fun setUp() {
        server.start()
        val client = OkHttpClient.Builder().addInterceptor(BearerInterceptor(server.hostName) { token }).build()
        service = testService(server, client)
        repeat(3) { server.enqueue(MockResponse().setBody("""{"success":true,"data":null}""")) }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun addsAccessToken() =
        runTest {
            token = "a"

            service.protected()

            assertEquals("Bearer a", server.takeRequest().getHeader("Authorization"))
        }

    @Test
    fun skipsPublicPaths() =
        runTest {
            token = "a"

            service.login("kakao", SocialLoginRequest(providerToken = "t"))
            service.refresh()

            assertNull(server.takeRequest().getHeader("Authorization"))
            assertNull(server.takeRequest().getHeader("Authorization"))
        }

    @Test
    fun noTokenNoHeader() =
        runTest {
            token = null

            service.protected()

            val request = server.takeRequest()
            assertEquals("/api/v1/growth/me", request.path)
            assertNull(request.getHeader("Authorization"))
        }

    @Test
    fun otherHostNoHeader() =
        runTest {
            token = "a"
            val otherHostClient = OkHttpClient.Builder().addInterceptor(BearerInterceptor("api.other.invalid") { token }).build()

            testService(server, otherHostClient).protected()

            assertNull(server.takeRequest().getHeader("Authorization"))
        }
}
