package com.nyamnyam.core.push

import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemoryMemberSessionStore
import com.nyamnyam.core.auth.SignOutReason
import com.nyamnyam.core.network.networkConverterFactory
import com.nyamnyam.core.network.service.MemberService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

/** 알림 기기 등록·해제(플랜 S15P31E101-363 T1-T9). 서버는 MockWebServer, 토큰은 가짜 [PushTokenSource]다. */
class PushDeviceSyncTest {
    private val server = MockWebServer()
    private val authState = MutableStateFlow<AuthState>(AuthState.SignedIn)
    private val sessionStore = MemoryMemberSessionStore(MemberSession(onboarded = true, memberId = 7))
    private val tokenSource = FakeTokenSource()
    private val failures = mutableListOf<String>()
    private lateinit var memberService: MemberService

    @Before
    fun setUp() {
        server.start()
        memberService =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .client(OkHttpClient())
                .addConverterFactory(networkConverterFactory())
                .build()
                .create(MemberService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /** 로그인 상태 확인 대역. 확인 전이면 [loadedState]로 바꾼다. 운영의 `AuthSession.load`처럼 이미 정해진 상태는 바꾸지 않는다 */
    private var loadedState: AuthState = AuthState.SignedIn
    private var loads = 0
    private var loadFailure: Exception? = null

    private fun sync(scope: CoroutineScope) =
        PushDeviceSync(
            memberService = memberService,
            authState = authState,
            loadAuthState = {
                loads += 1
                loadFailure?.let { throw it }
                authState.compareAndSet(AuthState.Unknown, loadedState)
            },
            sessionStore = sessionStore,
            tokenSource = tokenSource,
            scope = scope,
        ) { message, _ -> failures += message }

    private fun ok() = MockResponse().setBody("""{"success":true,"data":null}""")

    private fun error(
        status: Int,
        code: String,
    ) = MockResponse().setResponseCode(status).setBody("""{"success":false,"data":null,"error":{"code":"$code","message":"x"}}""")

    private fun takeAll(): List<RecordedRequest> = List(server.requestCount) { server.takeRequest(1, TimeUnit.SECONDS)!! }

    /** T1 */
    @Test
    fun registersWhenSignedInAndOnboarded() =
        runTest {
            server.enqueue(ok())

            sync(this).sync()

            val request = takeAll().single()
            assertEquals("PUT", request.method)
            assertEquals("/api/v1/members/me/devices/fid-1", request.path)
            assertEquals("""{"fcmToken":"t1"}""", request.body.readUtf8())
        }

    /** T2 */
    @Test
    fun doesNotRegisterBeforeOnboarding() =
        runTest {
            sessionStore.session = MemberSession(onboarded = false, memberId = 7)

            sync(this).sync()

            assertEquals(0, server.requestCount)
            assertEquals(0, tokenSource.reads)
        }

    /** T3 */
    @Test
    fun doesNotRegisterWhenSignedOut() =
        runTest {
            authState.value = AuthState.SignedOut(SignOutReason.LOGGED_OUT)

            sync(this).sync()

            assertEquals(0, server.requestCount)
        }

    /** T4 */
    @Test
    fun serverFailureDoesNotThrowAndNextSyncRetries() =
        runTest {
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            server.enqueue(error(500, "INTERNAL_ERROR"))
            server.enqueue(ok())
            val sync = sync(this)

            sync.sync()
            sync.sync()
            sync.sync()

            assertEquals(3, server.requestCount)
            assertEquals(2, failures.size)
        }

    /** T5 */
    @Test
    fun rejectionsDoNotThrow() =
        runTest {
            server.enqueue(error(403, "MEMBER_NOT_ONBOARDED"))
            server.enqueue(error(401, "MEMBER_WITHDRAWN"))
            val sync = sync(this)

            sync.sync()
            sync.sync()

            assertEquals(2, server.requestCount)
            assertEquals(2, failures.size)
        }

    /** T6 */
    @Test
    fun unreadableTokenDoesNotThrowOrCallServer() =
        runTest {
            tokenSource.failToken = true

            sync(this).sync()

            assertEquals(0, server.requestCount)
            assertEquals(1, failures.size)
        }

    /** T7. 도는 중에 두 번 더 요청하면 끝난 뒤 한 번만 더 돈다 */
    @Test
    fun overlappingRequestsAreMerged() =
        runTest(UnconfinedTestDispatcher()) {
            val gate = CompletableDeferred<Unit>()
            tokenSource.beforeToken = { if (tokenSource.reads == 1) gate.await() }
            server.enqueue(ok())
            server.enqueue(ok())
            val sync = sync(this)

            val first = async { sync.sync() }
            launch { sync.sync() }
            launch { sync.sync() }
            gate.complete(Unit)
            first.await()

            assertEquals(2, server.requestCount)
            assertTrue(takeAll().all { it.method == "PUT" })
        }

    /** T8 */
    @Test
    fun unregisterDeletesByInstallIdAndSwallowsFailure() =
        runTest {
            server.enqueue(error(500, "INTERNAL_ERROR"))
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            val sync = sync(this)

            sync.unregister()
            // 연결이 끊겨도 던지지 않는다. 끊긴 요청은 서버가 읽기 전이라 경로를 확인하지 않는다
            sync.unregister()

            val request = server.takeRequest(1, TimeUnit.SECONDS)!!
            assertEquals("DELETE", request.method)
            assertEquals("/api/v1/members/me/devices/fid-1", request.path)
            assertEquals(2, failures.size)
        }

    /** T9 */
    @Test
    fun registersWhenStateBecomesSignedIn() =
        runTest(UnconfinedTestDispatcher()) {
            authState.value = AuthState.Unknown
            server.enqueue(ok())
            val sync = sync(this)
            val following = launch { sync.followAuthState(authState) }

            assertEquals(0, server.requestCount)
            authState.value = AuthState.SignedIn

            // 등록 요청은 OkHttp 스레드에서 나가므로 도착을 기다려 확인한다
            assertEquals("PUT", server.takeRequest(5, TimeUnit.SECONDS)?.method)
            following.cancel()
        }

    /** 리뷰 W1. FCM 서비스로만 깨어나 로그인 상태가 확인 전이면, 먼저 상태를 읽고 로그인이면 등록한다 */
    @Test
    fun loadsAuthStateBeforeRegisteringWhenUnknown() =
        runTest {
            authState.value = AuthState.Unknown
            server.enqueue(ok())

            sync(this).sync()

            assertEquals(1, loads)
            assertEquals("PUT", takeAll().single().method)
        }

    /** 리뷰 W1. 확인해 보니 로그아웃이거나 상태를 읽지 못하면 등록하지 않고 던지지 않는다 */
    @Test
    fun skipsWhenLoadedStateIsSignedOutOrUnreadable() =
        runTest {
            authState.value = AuthState.Unknown
            loadedState = AuthState.SignedOut(SignOutReason.NONE)
            sync(this).sync()

            authState.value = AuthState.Unknown
            loadFailure = IllegalStateException("저장소 오류")
            sync(this).sync()

            assertEquals(0, server.requestCount)
            assertEquals(2, loads)
        }

    /** 리뷰 W2. 진행 중인 등록이 있으면 해제는 그 등록이 끝난 뒤에 나간다. 서버에는 PUT 다음에 DELETE가 도착한다 */
    @Test
    fun unregisterWaitsForInFlightRegistration() =
        runTest(UnconfinedTestDispatcher()) {
            val gate = CompletableDeferred<Unit>()
            tokenSource.beforeToken = { gate.await() }
            server.enqueue(ok())
            server.enqueue(ok())
            val sync = sync(this)

            val registering = async { sync.sync() }
            val unregistering = async { sync.unregister() }
            assertEquals(0, server.requestCount)
            gate.complete(Unit)
            registering.await()
            unregistering.await()

            assertEquals(listOf("PUT", "DELETE"), takeAll().map { it.method })
        }

    /** S15P31E101-632 리뷰 R1·R2 F1. 삭제 중에 다른 회원이 로그인해도 등록은 삭제가 끝난 뒤 새 토큰으로 나간다 */
    @Test
    fun registrationWaitsForTokenDeletionAndUsesNewToken() =
        runTest(UnconfinedTestDispatcher()) {
            val gate = CompletableDeferred<Unit>()
            tokenSource.beforeDelete = { gate.await() }
            server.enqueue(ok())
            val sync = sync(this)

            sync.deleteTokenInBackground()
            sync.sync()
            assertEquals(0, server.requestCount)
            gate.complete(Unit)

            // 등록은 OkHttp 스레드에서 나가므로 도착을 기다린다
            val request = server.takeRequest(5, TimeUnit.SECONDS)!!
            assertEquals("PUT", request.method)
            assertEquals("""{"fcmToken":"t2"}""", request.body.readUtf8())
            assertEquals(1, server.requestCount)
        }

    /** S15P31E101-632. 삭제가 실패해도 던지지 않고 실패만 알린다. 로그아웃 상태면 뒤이은 동기화는 아무것도 보내지 않는다 */
    @Test
    fun tokenDeletionFailureIsReported() =
        runTest(UnconfinedTestDispatcher()) {
            authState.value = AuthState.SignedOut(SignOutReason.LOGGED_OUT)
            tokenSource.failDelete = true

            sync(this).deleteTokenInBackground()

            assertEquals(listOf("FCM 토큰을 지우지 못했다"), failures)
            assertEquals(0, server.requestCount)
        }

    private class FakeTokenSource : PushTokenSource {
        var reads = 0
        var failToken = false
        var beforeToken: suspend () -> Unit = {}
        var beforeDelete: suspend () -> Unit = {}
        var failDelete = false
        private var current = "t1"

        override suspend fun installId(): String = "fid-1"

        override suspend fun token(): String {
            reads += 1
            beforeToken()
            check(!failToken) { "Firebase 초기화 전" }
            return current
        }

        /** Firebase처럼 지운 뒤 다음 [token]은 새 값을 준다 */
        override suspend fun deleteToken() {
            beforeDelete()
            check(!failDelete) { "Firebase 오프라인" }
            current = "t2"
        }
    }
}
