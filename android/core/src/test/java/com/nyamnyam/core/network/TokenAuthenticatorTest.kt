package com.nyamnyam.core.network

import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemoryAuthTokenStore
import com.nyamnyam.core.auth.MemoryMemberSessionStore
import com.nyamnyam.core.auth.SignOutReason
import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import com.nyamnyam.core.network.service.AuthService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 401 재발급(인증 설계 5.3, S15P31E101-134 설계 결정 1~5). 서버는 MockWebServer, 저장소는 메모리 대역이다. */
class TokenAuthenticatorTest {
    private val server = MockWebServer()
    private val tokenStore = MemoryAuthTokenStore(AuthTokens(accessToken = "a1", refreshToken = "r1"))
    private val sessionStore =
        MemoryMemberSessionStore(MemberSession(onboarded = true, lastProvider = "kakao", socialName = "지현", memberId = 7))
    private val authSession = AuthSession(tokenStore, sessionStore)
    private lateinit var client: OkHttpClient
    private lateinit var service: TestService

    @Before
    fun setUp() {
        server.start()
        client = authenticatedClient(apiHost = server.hostName)
        service = testService(server, client)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /** 운영과 같이 Bearer 인터셉터와 인증기를 단 클라이언트. 재발급은 인증기가 없는 별도 클라이언트로 부른다 */
    private fun authenticatedClient(apiHost: String): OkHttpClient {
        val refreshService =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .client(OkHttpClient())
                .addConverterFactory(networkConverterFactory())
                .build()
                .create(AuthService::class.java)
        return OkHttpClient
            .Builder()
            .addInterceptor(BearerInterceptor(server.hostName) { tokenStore.accessTokenForRequest() })
            .authenticator(TokenAuthenticator(apiHost, tokenStore, authSession, refreshService))
            .build()
    }

    private suspend fun callProtected() = apiCallUnit { service.protected() }

    private suspend fun expectFailure(call: suspend () -> Unit): ApiException {
        try {
            call()
        } catch (e: ApiException) {
            return e
        }
        fail("ApiException이 나야 한다")
        error("unreachable")
    }

    private fun error(
        status: Int,
        code: String,
    ) = MockResponse().setResponseCode(status).setBody("""{"success":false,"data":null,"error":{"code":"$code","message":"x"}}""")

    private fun renewed(
        access: String = "a2",
        refresh: String = "r2",
    ) = MockResponse().setBody("""{"success":true,"data":{"accessToken":"$access","refreshToken":"$refresh"},"error":null}""")

    private fun ok() = MockResponse().setBody("""{"success":true,"data":null}""")

    private var taken = 0

    /** 지난번 이후 받은 요청을 모두 꺼낸다 */
    private fun takeAll(): List<RecordedRequest> =
        List(server.requestCount - taken) { server.takeRequest(1, TimeUnit.SECONDS)!! }.also { taken += it.size }

    private fun List<RecordedRequest>.refreshes() = filter { it.path == REFRESH_PATH }

    @Test
    fun refreshesAndRetriesOnce() =
        runTest {
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(renewed())
            server.enqueue(ok())

            callProtected()

            val requests = takeAll()
            assertEquals(3, requests.size)
            assertEquals("Bearer a1", requests[0].getHeader("Authorization"))
            assertEquals(REFRESH_PATH, requests[1].path)
            assertEquals("""{"refreshToken":"r1"}""", requests[1].body.readUtf8())
            assertNull(requests[1].getHeader("Authorization"))
            assertEquals("Bearer a2", requests[2].getHeader("Authorization"))
            assertEquals(AuthTokens("a2", "r2"), tokenStore.tokens)
        }

    @Test
    fun expiredCodeAlsoRefreshes() =
        runTest {
            server.enqueue(error(401, "AUTH_TOKEN_EXPIRED"))
            server.enqueue(renewed())
            server.enqueue(ok())

            callProtected()

            val requests = takeAll()
            assertEquals(1, requests.refreshes().size)
            assertEquals("Bearer a2", requests.last().getHeader("Authorization"))
        }

    @Test
    fun retryStillUnauthorizedDoesNotLoop() =
        runTest {
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(renewed())
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(renewed(access = "a3", refresh = "r3"))

            val e = expectFailure { callProtected() }

            assertEquals(401, e.status)
            val requests = takeAll()
            assertEquals(3, requests.size)
            assertEquals(1, requests.refreshes().size)
        }

    @Test
    fun refreshRejectedClearsAndSignalsExpired() =
        runTest {
            listOf(error(401, "AUTH_REFRESH_INVALID"), error(400, "INVALID_INPUT")).forEach { rejection ->
                authSession.signIn(AuthTokens("a1", "r1"), memberId = 7)
                sessionStore.session = MemberSession(onboarded = true, lastProvider = "kakao", socialName = "지현")
                server.enqueue(error(401, "UNAUTHORIZED"))
                server.enqueue(rejection)

                val e = expectFailure { callProtected() }

                assertEquals(401, e.status)
                assertEquals("UNAUTHORIZED", e.code)
                val requests = takeAll()
                assertEquals(2, requests.size)
                assertEquals(1, requests.refreshes().size)
                assertNull(tokenStore.tokens)
                assertEquals(MemberSession(onboarded = false, lastProvider = "kakao", socialName = null), sessionStore.session)
                assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), authSession.state.value)
            }
        }

    /** 플랜 S15P31E101-286 T5. 탈퇴한 회원의 401은 재발급하지 않고 탈퇴로 정리한다(설계 결정 7) */
    @Test
    fun memberWithdrawnSignsOutWithoutRefresh() =
        runTest {
            authSession.load()
            server.enqueue(error(401, "MEMBER_WITHDRAWN"))

            val e = expectFailure { callProtected() }

            assertEquals(401, e.status)
            assertEquals("MEMBER_WITHDRAWN", e.code)
            val requests = takeAll()
            assertEquals(1, requests.size)
            assertTrue(requests.refreshes().isEmpty())
            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(), sessionStore.session)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), authSession.state.value)
        }

    /** 플랜 S15P31E101-286 T24. 재발급 응답이 401 `MEMBER_WITHDRAWN`이어도 탈퇴로 정리한다(7장 U5) */
    @Test
    fun refreshMemberWithdrawnClearsAsWithdrawn() =
        runTest {
            authSession.load()
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(error(401, "MEMBER_WITHDRAWN"))

            val e = expectFailure { callProtected() }

            assertEquals(401, e.status)
            assertEquals("UNAUTHORIZED", e.code)
            val requests = takeAll()
            assertEquals(2, requests.size)
            assertEquals(1, requests.refreshes().size)
            assertNull(tokenStore.tokens)
            assertNull(sessionStore.session.memberId)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), authSession.state.value)
        }

    @Test
    fun refreshUnreachableKeepsTokens() =
        runTest {
            authSession.load()
            listOf(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START), error(500, "INTERNAL_ERROR")).forEach { failure ->
                server.enqueue(error(401, "UNAUTHORIZED"))
                server.enqueue(failure)

                val e = expectFailure { callProtected() }

                assertEquals(ApiException.NETWORK, e.code)
                assertEquals(AuthTokens("a1", "r1"), tokenStore.tokens)
                assertEquals(AuthState.SignedIn, authSession.state.value)
            }
        }

    @Test
    fun concurrentUnauthorizedRefreshOnce() =
        runTest {
            authSession.load()
            val refreshes = AtomicInteger()
            val retries = AtomicInteger()
            // 다섯 요청이 모두 a1로 도착한 뒤에 401을 돌려준다
            val allSent = CountDownLatch(CALLS)
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse =
                        when {
                            request.path == REFRESH_PATH ->
                                if (refreshes.incrementAndGet() == 1) renewed() else error(401, "AUTH_REFRESH_INVALID")
                            request.getHeader("Authorization") == "Bearer a1" -> {
                                allSent.countDown()
                                allSent.await(5, TimeUnit.SECONDS)
                                error(401, "UNAUTHORIZED")
                            }
                            request.getHeader("Authorization") == "Bearer a2" -> {
                                retries.incrementAndGet()
                                ok()
                            }
                            else -> error(401, "UNAUTHORIZED")
                        }
                }

            List(CALLS) { async(Dispatchers.IO) { callProtected() } }.awaitAll()

            assertEquals(1, refreshes.get())
            assertEquals(CALLS, retries.get())
            assertEquals(AuthTokens("a2", "r2"), tokenStore.tokens)
            assertEquals(AuthState.SignedIn, authSession.state.value)
        }

    @Test
    fun skipsPublicForeignAndTokenless() =
        runTest {
            // 로그인 경로의 401
            server.enqueue(error(401, "AUTH_SOCIAL_TOKEN_INVALID"))
            val login = expectFailure { apiCallUnit { service.login("kakao", SocialLoginRequest(providerToken = "t")) } }
            assertEquals("AUTH_SOCIAL_TOKEN_INVALID", login.code)

            // 다른 호스트로 본 요청. 헤더는 실렸지만 재발급하지 않는다
            server.enqueue(error(401, "UNAUTHORIZED"))
            val foreign = testService(server, authenticatedClient(apiHost = "api.other.invalid"))
            assertEquals(401, expectFailure { apiCallUnit { foreign.protected() } }.status)

            // code 없는 401
            server.enqueue(MockResponse().setResponseCode(401).setBody("<html>Unauthorized</html>"))
            assertEquals(401, expectFailure { callProtected() }.status)

            // 토큰 없이 보낸 401
            tokenStore.clear()
            server.enqueue(error(401, "UNAUTHORIZED"))
            assertEquals(401, expectFailure { callProtected() }.status)

            val requests = takeAll()
            assertEquals(4, requests.size)
            assertTrue(requests.refreshes().isEmpty())
            assertEquals("Bearer a1", requests[1].getHeader("Authorization"))
            assertNull(requests[3].getHeader("Authorization"))
        }

    @Test
    fun signOutDuringRefreshDoesNotRestore() =
        runTest {
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(renewed().setHeadersDelay(1, TimeUnit.SECONDS))
            server.enqueue(ok())

            val result = async(Dispatchers.IO) { runCatching { callProtected() }.exceptionOrNull() }
            server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals(REFRESH_PATH, server.takeRequest(5, TimeUnit.SECONDS)?.path)
            authSession.signOut(SignOutReason.LOGGED_OUT)

            val e = result.await() as ApiException
            assertEquals(401, e.status)
            assertNull(tokenStore.tokens)
            assertEquals(2, server.requestCount)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
        }

    @Test
    fun cancelledCallStillSavesRotatedTokens() {
        server.enqueue(error(401, "UNAUTHORIZED"))
        server.enqueue(renewed().setHeadersDelay(1, TimeUnit.SECONDS))
        server.enqueue(ok())
        val finished = CountDownLatch(1)
        val call = client.newCall(Request.Builder().url(server.url("/api/v1/growth/me")).build())
        call.enqueue(
            object : Callback {
                override fun onFailure(
                    call: Call,
                    e: IOException,
                ) = finished.countDown()

                override fun onResponse(
                    call: Call,
                    response: Response,
                ) {
                    response.close()
                    finished.countDown()
                }
            },
        )
        server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals(REFRESH_PATH, server.takeRequest(5, TimeUnit.SECONDS)?.path)

        call.cancel()

        assertTrue(finished.await(5, TimeUnit.SECONDS))
        assertEquals(AuthTokens("a2", "r2"), tokenStore.tokens)
    }

    /**
     * 요청 X([HELD_PATH])를 붙잡아 두는 서버(S15P31E101-267). X의 첫 요청은 [release]까지 기다렸다가 401이고, 다시 보낸 X는 200이다.
     * 다른 보호 요청은 [expired]에 든 토큰이면 401, 아니면 200이다. 재발급은 r1 → (a2, r2), r2 → (a3, r3)으로 회전한다
     */
    private inner class HeldServer : Dispatcher() {
        val arrived = CountDownLatch(1)
        val release = CountDownLatch(1)
        val expired: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val sentTokens: MutableList<String?> = Collections.synchronizedList(mutableListOf())
        val refreshes = AtomicInteger()

        override fun dispatch(request: RecordedRequest): MockResponse {
            if (request.path == REFRESH_PATH) {
                refreshes.incrementAndGet()
                val n =
                    request.body
                        .readUtf8()
                        .substringAfter(":\"r")
                        .substringBefore('"')
                        .toInt() + 1
                return renewed(access = "a$n", refresh = "r$n")
            }
            val token = request.getHeader("Authorization")?.removePrefix("Bearer ")
            sentTokens += token
            if (request.path == HELD_PATH && arrived.count > 0) {
                arrived.countDown()
                release.await(5, TimeUnit.SECONDS)
                return error(401, "UNAUTHORIZED")
            }
            return if (request.path != HELD_PATH && token in expired) error(401, "UNAUTHORIZED") else ok()
        }
    }

    /** X를 a1로 보내고 서버에 닿을 때까지 기다린다. 결과는 X의 최종 HTTP 상태다 */
    private fun CoroutineScope.sendHeld(held: HeldServer): Deferred<Int> {
        server.dispatcher = held
        val result =
            async(Dispatchers.IO) {
                client.newCall(Request.Builder().url(server.url(HELD_PATH)).build()).execute().use { it.code }
            }
        assertTrue(held.arrived.await(5, TimeUnit.SECONDS))
        return result
    }

    @Test
    fun waitingRequestResendsAfterSameLineageRefreshes() =
        runTest {
            authSession.load()
            val held = HeldServer().apply { expired += "a1" }
            val x = sendHeld(held)
            callProtected() // Y: a1 → 401 → 재발급(a2) → 200

            held.release.countDown()

            assertEquals(200, x.await())
            assertEquals("a2", held.sentTokens.last())
            assertEquals(1, held.refreshes.get())
            assertEquals(AuthTokens("a2", "r2"), tokenStore.tokens)
            assertEquals(AuthState.SignedIn, authSession.state.value)
        }

    @Test
    fun waitingRequestResendsAcrossTwoRefreshes() =
        runTest {
            val held = HeldServer().apply { expired += "a1" }
            val x = sendHeld(held)
            callProtected() // a1 → a2
            held.expired += "a2"
            callProtected() // a2 → a3

            held.release.countDown()

            assertEquals(200, x.await())
            assertEquals("a3", held.sentTokens.last())
            assertEquals(2, held.refreshes.get())
            assertEquals(AuthTokens("a3", "r3"), tokenStore.tokens)
        }

    @Test
    fun waitingRequestNotResentAfterOtherMemberSignsIn() =
        runTest {
            val held = HeldServer()
            val x = sendHeld(held)
            authSession.signOut(SignOutReason.LOGGED_OUT)
            authSession.signIn(AuthTokens("b1", "rb1"), memberId = 8)

            held.release.countDown()

            assertEquals(401, x.await())
            assertEquals(listOf<String?>("a1"), held.sentTokens)
            assertEquals(0, held.refreshes.get())
            assertEquals(AuthTokens("b1", "rb1"), tokenStore.tokens)
            assertEquals(AuthState.SignedIn, authSession.state.value)
        }

    @Test
    fun waitingRequestNotResentAfterSameMemberSignsInAgain() =
        runTest {
            val held = HeldServer()
            val x = sendHeld(held)
            authSession.signOut(SignOutReason.LOGGED_OUT)
            authSession.signIn(AuthTokens("a9", "r9"), memberId = 7)

            held.release.countDown()

            assertEquals(401, x.await())
            assertEquals(listOf<String?>("a1"), held.sentTokens)
            assertEquals(AuthTokens("a9", "r9"), tokenStore.tokens)
            assertEquals(AuthState.SignedIn, authSession.state.value)
        }

    @Test
    fun waitingRequestNotResentAfterSignOut() =
        runTest {
            val held = HeldServer()
            val x = sendHeld(held)
            authSession.signOut(SignOutReason.LOGGED_OUT)

            held.release.countDown()

            assertEquals(401, x.await())
            assertEquals(listOf<String?>("a1"), held.sentTokens)
            assertEquals(0, held.refreshes.get())
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
        }

    @Test
    fun refreshedLineageNotResentAfterOtherMemberSignsIn() =
        runTest {
            val held = HeldServer().apply { expired += "a1" }
            val x = sendHeld(held)
            callProtected() // a1 → a2
            authSession.signOut(SignOutReason.LOGGED_OUT)
            authSession.signIn(AuthTokens("b1", "rb1"), memberId = 8)

            held.release.countDown()

            assertEquals(401, x.await())
            assertTrue("b1" !in held.sentTokens)
            assertEquals(1, held.refreshes.get())
            assertEquals(AuthTokens("b1", "rb1"), tokenStore.tokens)
        }

    @Test
    fun otherMemberSignInDuringRefreshDoesNotResend() =
        runTest {
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(renewed().setHeadersDelay(1, TimeUnit.SECONDS))
            server.enqueue(ok())

            val result = async(Dispatchers.IO) { runCatching { callProtected() }.exceptionOrNull() }
            server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals(REFRESH_PATH, server.takeRequest(5, TimeUnit.SECONDS)?.path)
            authSession.signOut(SignOutReason.LOGGED_OUT)
            authSession.signIn(AuthTokens("b1", "rb1"), memberId = 8)

            val e = result.await() as ApiException
            assertEquals(401, e.status)
            assertEquals(2, server.requestCount)
            assertEquals(AuthTokens("b1", "rb1"), tokenStore.tokens)
            assertEquals(AuthState.SignedIn, authSession.state.value)
        }

    private companion object {
        const val REFRESH_PATH = "/api/v1/auth/refresh"
        const val CALLS = 5
        const val HELD_PATH = "/api/v1/held"
    }
}
