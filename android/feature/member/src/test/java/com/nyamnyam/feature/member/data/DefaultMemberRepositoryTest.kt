package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.SignOutReason
import com.nyamnyam.core.network.BearerInterceptor
import com.nyamnyam.core.network.TokenAuthenticator
import com.nyamnyam.core.network.networkConverterFactory
import com.nyamnyam.core.network.service.AuthService
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.LoginFailure
import com.nyamnyam.feature.member.data.model.LoginResult
import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.OnboardingResult
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.data.model.StartDestination
import com.nyamnyam.feature.member.data.model.WithdrawalResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds

/**
 * 로그인, 온보딩 제출, 시작 화면 결정, 로그아웃(REQ-MEMBER-01·02·04·05·06·07). 서버는 MockWebServer, 저장소는 메모리 대역이다.
 * [repository]는 인증기 없는 클라이언트를 쓰고, 로그인 유지와 로그아웃은 운영과 같이 401 인증기를 단 [authenticatedRepository]로 본다.
 */
class DefaultMemberRepositoryTest {
    private val server = MockWebServer()
    private val tokenStore = FakeAuthTokenStore()
    private val sessionStore = FakeMemberSessionStore()
    private val cleaner = RecordingCleaner()
    private val authSession = AuthSession(tokenStore, sessionStore) { setOf(cleaner) }
    private val kakaoSignOut = FakeKakaoSignOut()
    private val pushDevices = FakePushDeviceRegistrar()
    private lateinit var repository: DefaultMemberRepository

    @Before
    fun setUp() {
        server.start()
        repository = repositoryWith(OkHttpClient())
    }

    private fun repositoryWith(client: OkHttpClient): DefaultMemberRepository {
        val retrofit =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .client(client)
                .addConverterFactory(networkConverterFactory())
                .build()
        return DefaultMemberRepository(
            retrofit.create(AuthService::class.java),
            retrofit.create(MemberService::class.java),
            retrofit.create(CoachingService::class.java),
            tokenStore,
            sessionStore,
            startCheckTimeout = START_CHECK_TIMEOUT,
            authSession = authSession,
            kakaoSignOut = kakaoSignOut,
            logoutTimeout = LOGOUT_TIMEOUT,
            unregisterTimeout = UNREGISTER_TIMEOUT,
            pushDevices = pushDevices,
        )
    }

    /** 운영과 같이 Bearer 헤더와 401 인증기를 단 클라이언트의 Repository. 재발급은 인증기가 없는 별도 클라이언트로 부른다 */
    private fun authenticatedRepository(): DefaultMemberRepository {
        val refreshService =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(networkConverterFactory())
                .build()
                .create(AuthService::class.java)
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(BearerInterceptor(server.hostName) { tokenStore.accessTokenForRequest() })
                .authenticator(TokenAuthenticator(server.hostName, tokenStore, authSession, refreshService))
                .build()
        return repositoryWith(client)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun error(
        status: Int,
        code: String,
    ) = MockResponse().setResponseCode(status).setBody("""{"success":false,"data":null,"error":{"code":"$code","message":"x"}}""")

    private fun profileResponse(nickname: String = "지현") =
        MockResponse().setBody(
            """{"success":true,"data":{"nickname":"$nickname","healthGoal":"LOSE","gender":"FEMALE","birthDate":"1998-03-14",""" +
                """"heightCm":163.0,"startWeightKg":61.4,"activityLevel":"MODERATE","avatar":"FRONT","onboardedAt":"2026-10-20T10:00:00+09:00"},"error":null}""",
        )

    private fun renewed() = MockResponse().setBody("""{"success":true,"data":{"accessToken":"a2","refreshToken":"r2"},"error":null}""")

    private fun ok() = MockResponse().setBody("""{"success":true,"data":null}""")

    /** 받은 요청을 모두 꺼낸다 */
    private fun takeAll(): List<RecordedRequest> = List(server.requestCount) { server.takeRequest(1, TimeUnit.SECONDS)!! }

    private fun loginResponse(onboarded: Boolean) =
        MockResponse().setBody(
            """{"success":true,"data":{"accessToken":"a","refreshToken":"r","onboarded":$onboarded,"memberId":$MEMBER_ID},"error":null}""",
        )

    @Test
    fun loginSendsProviderTokenAndSavesResult() =
        runTest {
            server.enqueue(loginResponse(onboarded = false))

            val result = repository.login(SocialProvider.KAKAO, providerToken = "t", socialName = "지현")

            val request = server.takeRequest()
            assertEquals("/api/v1/auth/login/kakao", request.path)
            assertEquals("""{"providerToken":"t"}""", request.body.readUtf8())
            assertEquals(LoginResult.Success(onboarded = false), result)
            assertEquals(AuthTokens("a", "r"), tokenStore.tokens)
            assertEquals(
                MemberSession(onboarded = false, lastProvider = "kakao", socialName = "지현", memberId = MEMBER_ID),
                sessionStore.session,
            )
            assertEquals(MEMBER_ID, authSession.currentMemberId())
        }

    @Test
    fun onboardedLoginDropsSocialName() =
        runTest {
            server.enqueue(loginResponse(onboarded = true))

            repository.login(SocialProvider.GOOGLE, providerToken = "id-token", socialName = "지현")

            assertEquals(
                MemberSession(onboarded = true, lastProvider = "google", socialName = null, memberId = MEMBER_ID),
                sessionStore.session,
            )
        }

    @Test
    fun invalidSocialTokenIsFailureAndSavesNothing() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(401)
                    .setBody("""{"success":false,"data":null,"error":{"code":"AUTH_SOCIAL_TOKEN_INVALID","message":"x"}}"""),
            )

            val result = repository.login(SocialProvider.KAKAO, providerToken = "bad", socialName = null)

            assertEquals(LoginResult.Failure(LoginFailure.INVALID_SOCIAL_TOKEN), result)
            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(), sessionStore.session)
        }

    /** 플랜 S15P31E101-312 T8. 심사용 계정도 소셜 로그인과 같이 토큰을 저장하고, 제공자는 review로 남겨 최근 로그인에 잡히지 않는다 */
    @Test
    fun reviewLoginSavesTokensAndReviewProvider() =
        runTest {
            server.enqueue(loginResponse(onboarded = false))

            val result = repository.loginWithReviewAccount(loginId = "test", password = "pw-1234")

            val request = server.takeRequest()
            assertEquals("/api/v1/auth/login/review", request.path)
            assertEquals("""{"loginId":"test","password":"pw-1234"}""", request.body.readUtf8())
            assertEquals(LoginResult.Success(onboarded = false), result)
            assertEquals(AuthTokens("a", "r"), tokenStore.tokens)
            assertEquals(MemberSession(onboarded = false, lastProvider = "review", memberId = MEMBER_ID), sessionStore.session)
            assertNull(repository.lastLoginProvider())
        }

    /** 플랜 S15P31E101-312 T9. 틀린 계정, 꺼진 서버, 네트워크 실패를 구분하고 아무것도 저장하지 않는다 */
    @Test
    fun reviewLoginFailuresMapByReason() =
        runTest {
            // 끊긴 연결을 다음 요청이 다시 쓰지 않게 네트워크 실패를 먼저 확인한다
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            assertEquals(LoginResult.Failure(LoginFailure.NETWORK), repository.loginWithReviewAccount("test", "test"))
            server.enqueue(error(401, "AUTH_REVIEW_LOGIN_INVALID"))
            assertEquals(
                LoginResult.Failure(LoginFailure.INVALID_REVIEW_CREDENTIALS),
                repository.loginWithReviewAccount("test", "wrong"),
            )
            server.enqueue(error(404, "NOT_FOUND"))
            assertEquals(
                LoginResult.Failure(LoginFailure.REVIEW_LOGIN_UNAVAILABLE),
                repository.loginWithReviewAccount("test", "test"),
            )

            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(), sessionStore.session)
        }

    @Test
    fun suggestedNicknameFromSession() =
        runTest {
            sessionStore.session = MemberSession(socialName = "지현")

            assertEquals("지현", repository.suggestedNickname())
        }

    @Test
    fun noTokenGoesToLogin() =
        runTest {
            sessionStore.session = MemberSession(onboarded = true)

            assertEquals(StartDestination.LOGIN, repository.startDestination())
        }

    @Test
    fun startAsksServerWhenTokenExists() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")
            sessionStore.session = MemberSession(memberId = MEMBER_ID)
            server.enqueue(profileResponse())

            assertEquals(StartDestination.HOME, repository.startDestination())
            assertEquals("/api/v1/members/me/profile", server.takeRequest().path)
            assertEquals(true, sessionStore.session.onboarded)
        }

    @Test
    fun startGoesOnboardingWhenServerSaysNotOnboarded() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")
            sessionStore.session = MemberSession(onboarded = true, memberId = MEMBER_ID)
            server.enqueue(error(403, "MEMBER_NOT_ONBOARDED"))

            assertEquals(StartDestination.ONBOARDING, repository.startDestination())
            assertEquals(false, sessionStore.session.onboarded)
        }

    @Test
    fun startGoesLoginWhenTokenRejected() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")
            sessionStore.session = MemberSession(onboarded = true, memberId = MEMBER_ID)
            server.enqueue(error(401, "UNAUTHORIZED"))

            assertEquals(StartDestination.LOGIN, repository.startDestination())
        }

    /** 연결이 안 되거나 늦으면 폰의 온보딩 여부로 고른다 */
    @Test
    fun startFallsBackToSessionWhenOffline() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")
            sessionStore.session = MemberSession(memberId = MEMBER_ID)
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            assertEquals(StartDestination.ONBOARDING, repository.startDestination())

            sessionStore.session = MemberSession(onboarded = true, memberId = MEMBER_ID)
            server.enqueue(profileResponse().setHeadersDelay(2, TimeUnit.SECONDS))
            assertEquals(StartDestination.HOME, repository.startDestination())
            assertEquals(true, sessionStore.session.onboarded)
        }

    /** 회원 ID를 받기 전에 로그인한 상태는 서버에 묻지 않고 로그아웃해 로그인 화면으로 간다(S15P31E101-250) */
    @Test
    fun startGoesLoginWhenMemberIdMissing() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")
            sessionStore.session = MemberSession(onboarded = true, lastProvider = "kakao")

            assertEquals(StartDestination.LOGIN, repository.startDestination())
            assertNull(tokenStore.tokens)
            assertEquals(0, server.requestCount)
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), authSession.state.value)
        }

    @Test
    fun unreadableTokenGoesToLogin() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")
            tokenStore.unreadable = true
            sessionStore.session = MemberSession(onboarded = true)

            assertEquals(StartDestination.LOGIN, repository.startDestination())
        }

    @Test
    fun lastLoginProviderFromSession() =
        runTest {
            sessionStore.session = MemberSession(lastProvider = "google")

            assertEquals(SocialProvider.GOOGLE, repository.lastLoginProvider())
        }

    @Test
    fun networkFailureMapsToNetwork() =
        runTest {
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

            val result = repository.login(SocialProvider.KAKAO, providerToken = "t", socialName = null)

            assertEquals(LoginResult.Failure(LoginFailure.NETWORK), result)
        }

    @Test
    fun serverErrorMapsToUnknown() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(500)
                    .setBody("""{"success":false,"data":null,"error":{"code":"INTERNAL_ERROR","message":"x"}}"""),
            )

            val result = repository.login(SocialProvider.GOOGLE, providerToken = "t", socialName = null)

            assertEquals(LoginResult.Failure(LoginFailure.UNKNOWN), result)
        }

    @Test
    fun storageFailureIsFailureAndLeavesNoTokens() =
        runTest {
            server.enqueue(loginResponse(onboarded = false))
            tokenStore.failSave = true

            val result = repository.login(SocialProvider.KAKAO, providerToken = "t", socialName = "지현")

            assertEquals(LoginResult.Failure(LoginFailure.UNKNOWN), result)
            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(), sessionStore.session)
        }

    /** 로그인 응답의 저장이 중간에 실패하면 로컬에서 로그아웃해 토큰과 회원 ID를 남기지 않는다(리뷰 R1 F1, R2 F2) */
    @Test
    fun sessionSaveFailureAtLoginSignsOut() =
        runTest {
            server.enqueue(loginResponse(onboarded = false))
            sessionStore.failUpdate = true

            val result = repository.login(SocialProvider.KAKAO, providerToken = "t", socialName = "지현")

            assertEquals(LoginResult.Failure(LoginFailure.UNKNOWN), result)
            assertNull(tokenStore.tokens)
            assertNull(sessionStore.session.memberId)
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), authSession.state.value)
            assertNull(authSession.currentMemberId())
        }

    @Test
    fun completeOnboardingSendsProfileAndMarksSession() =
        runTest {
            sessionStore.session = MemberSession(onboarded = false, lastProvider = "kakao", socialName = "지현")
            server.enqueue(profileResponse(nickname = "꾸기 지현"))

            val result = repository.completeOnboarding(SAMPLE_PROFILE)

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/members/me/onboarding", request.path)
            assertEquals(
                """{"nickname":"지현","healthGoal":"LOSE","gender":"FEMALE","birthDate":"1998-03-14",""" +
                    """"heightCm":175.5,"weightKg":61.40,"activityLevel":"MODERATE"}""",
                request.body.readUtf8(),
            )
            assertEquals(OnboardingResult.Completed(nickname = "꾸기 지현"), result)
            assertEquals(MemberSession(onboarded = true, lastProvider = "kakao", socialName = null), sessionStore.session)
        }

    @Test
    fun alreadyOnboardedMarksSession() =
        runTest {
            server.enqueue(error(409, "MEMBER_ALREADY_ONBOARDED"))

            assertEquals(OnboardingResult.AlreadyOnboarded, repository.completeOnboarding(SAMPLE_PROFILE))
            assertEquals(true, sessionStore.session.onboarded)
        }

    @Test
    fun memberRuleErrorsBecomeRejected() =
        runTest {
            val cases =
                mapOf(
                    "MEMBER_NICKNAME_LENGTH" to OnboardingRejection.NICKNAME_LENGTH,
                    "MEMBER_NICKNAME_CHARACTER" to OnboardingRejection.NICKNAME_CHARACTER,
                    "MEMBER_HEIGHT_OUT_OF_RANGE" to OnboardingRejection.HEIGHT_OUT_OF_RANGE,
                    "MEMBER_WEIGHT_OUT_OF_RANGE" to OnboardingRejection.WEIGHT_OUT_OF_RANGE,
                    "MEMBER_BIRTH_DATE_IN_FUTURE" to OnboardingRejection.BIRTH_DATE_IN_FUTURE,
                    "MEMBER_UNDER_MIN_AGE" to OnboardingRejection.UNDER_MIN_AGE,
                )
            cases.forEach { (code, rejection) ->
                server.enqueue(error(400, code))

                assertEquals(OnboardingResult.Rejected(rejection), repository.completeOnboarding(SAMPLE_PROFILE))
            }
            assertEquals(MemberSession(), sessionStore.session)
        }

    @Test
    fun unauthorizedOrMissingMemberNeedsLogin() =
        runTest {
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(error(404, "NOT_FOUND"))

            assertEquals(OnboardingResult.LoginRequired, repository.completeOnboarding(SAMPLE_PROFILE))
            assertEquals(OnboardingResult.LoginRequired, repository.completeOnboarding(SAMPLE_PROFILE))
        }

    @Test
    fun networkAndServerErrorsFail() =
        runTest {
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            server.enqueue(error(500, "INTERNAL_ERROR"))
            server.enqueue(error(400, "INVALID_INPUT"))

            repeat(3) { assertEquals(OnboardingResult.Failure, repository.completeOnboarding(SAMPLE_PROFILE)) }
            assertEquals(MemberSession(), sessionStore.session)
        }

    @Test
    fun sessionSaveFailureStillCompletes() =
        runTest {
            sessionStore.failUpdate = true
            server.enqueue(profileResponse(nickname = "지현"))

            assertEquals(OnboardingResult.Completed(nickname = "지현"), repository.completeOnboarding(SAMPLE_PROFILE))
        }

    @Test
    fun logoutCallsServerThenClears() =
        runTest {
            tokenStore.tokens = AuthTokens("a1", "r1")
            sessionStore.session = MemberSession(onboarded = true, lastProvider = "google", socialName = null)
            server.enqueue(ok())

            authenticatedRepository().logout()

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/auth/logout", request.path)
            assertEquals("Bearer a1", request.getHeader("Authorization"))
            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(onboarded = false, lastProvider = "google", socialName = null), sessionStore.session)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
        }

    /**
     * 서버 로그아웃이 실패하거나 늦어도 이 폰에서는 로그아웃한다(4장 Q2-A). 응답이 오지 않으면 OkHttp 기본 읽기 제한(10초)이 아니라
     * 주입한 로그아웃 제한 시간 근처에서 끝나야 한다. 제한 시간이 빠지면 10초를 기다리므로 이 테스트가 실패한다
     */
    @Test
    fun logoutClearsLocallyWhenServerFails() =
        runTest {
            val repository = authenticatedRepository()
            val failures =
                listOf(
                    MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START),
                    error(500, "INTERNAL_ERROR"),
                    MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE),
                )
            failures.forEach { failure ->
                authSession.signIn(AuthTokens("a1", "r1"), MEMBER_ID)
                server.enqueue(failure)

                val started = System.nanoTime()
                repository.logout()
                val elapsed = (System.nanoTime() - started).nanoseconds

                assertTrue("로그아웃이 ${elapsed}만에 끝났다", elapsed < LOGOUT_TIMEOUT * 3)
                assertNull(tokenStore.tokens)
                assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
            }
        }

    /**
     * 로그아웃 요청에서 재발급까지 거절돼도 이유는 만료가 아니라 로그아웃이라 만료 안내가 나오지 않는다. 최종 상태뿐 아니라 도중에도
     * 상태가 한 번도 만료가 되지 않아야 한다. 가드가 그 사이 로그인 화면을 열어 만료 안내를 소비할 수 있기 때문이다
     */
    @Test
    fun logoutAfterRefreshFailureIsNotExpired() =
        runTest {
            tokenStore.tokens = AuthTokens("a1", "r1")
            sessionStore.session = MemberSession(memberId = MEMBER_ID)
            authSession.load()
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(error(401, "AUTH_REFRESH_INVALID"))
            // 인증기가 OkHttp 스레드에서 상태를 바꾸므로 그 스레드에서 바로 기록한다
            val history = Collections.synchronizedList(mutableListOf<AuthState>())
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { authSession.state.toList(history) }

            authenticatedRepository().logout()

            assertEquals(listOf("/api/v1/auth/logout", "/api/v1/auth/refresh"), takeAll().map { it.path })
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
            assertEquals(listOf(AuthState.SignedIn, AuthState.SignedOut(SignOutReason.LOGGED_OUT)), history.distinct())
            assertFalse(AuthState.SignedOut(SignOutReason.EXPIRED) in history)
            assertEquals(false, repository.takeExpiredNotice())
        }

    /** 액세스 토큰이 만료돼도 재발급해 로그인 화면 없이 홈으로 간다(REQ-MEMBER-04 첫 문장) */
    @Test
    fun startRefreshesExpiredAccessAndGoesHome() =
        runTest {
            tokenStore.tokens = AuthTokens("a1", "r1")
            sessionStore.session = MemberSession(memberId = MEMBER_ID)
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(renewed())
            server.enqueue(profileResponse())

            assertEquals(StartDestination.HOME, authenticatedRepository().startDestination())
            assertEquals(AuthTokens("a2", "r2"), tokenStore.tokens)
            assertEquals("Bearer a2", takeAll().last().getHeader("Authorization"))
        }

    @Test
    fun startGoesLoginWhenRefreshRejected() =
        runTest {
            tokenStore.tokens = AuthTokens("a1", "r1")
            sessionStore.session = MemberSession(onboarded = true, memberId = MEMBER_ID)
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(error(401, "AUTH_REFRESH_INVALID"))

            val repository = authenticatedRepository()

            assertEquals(StartDestination.LOGIN, repository.startDestination())
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), authSession.state.value)
            assertEquals(true, repository.takeExpiredNotice())
        }

    /** 재발급 서버에 닿지 않으면 로그아웃하지 않고 폰의 온보딩 여부로 고른다 */
    @Test
    fun startFallsBackWhenRefreshUnreachable() =
        runTest {
            tokenStore.tokens = AuthTokens("a1", "r1")
            sessionStore.session = MemberSession(onboarded = true, memberId = MEMBER_ID)
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

            assertEquals(StartDestination.HOME, authenticatedRepository().startDestination())
            assertEquals(AuthTokens("a1", "r1"), tokenStore.tokens)
        }

    /** 마지막 제공자가 카카오일 때만 카카오 SDK 로그아웃을 부른다(4장 Q4-B) */
    @Test
    fun logoutSignsOutOfKakaoOnlyForKakao() =
        runTest {
            val repository = authenticatedRepository()
            listOf("kakao" to 1, "google" to 0).forEach { (provider, expectedCalls) ->
                kakaoSignOut.calls = 0
                authSession.signIn(AuthTokens("a1", "r1"), MEMBER_ID)
                sessionStore.session = MemberSession(onboarded = true, lastProvider = provider)
                server.enqueue(ok())

                repository.logout()

                assertEquals(expectedCalls, kakaoSignOut.calls)
                assertNull(tokenStore.tokens)
                assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
            }
        }

    @Test
    fun kakaoSignOutFailureDoesNotBlockLogout() =
        runTest {
            val repository = authenticatedRepository()
            // SDK 오류, 그리고 결과를 알리지 않는 SDK(대역은 결과를 알리지 않고, Repository도 기다리지 않는다)
            listOf(IllegalStateException("KakaoSdk가 초기화되지 않음"), null).forEach { failure ->
                kakaoSignOut.failure = failure
                kakaoSignOut.calls = 0
                authSession.signIn(AuthTokens("a1", "r1"), MEMBER_ID)
                sessionStore.session = MemberSession(onboarded = true, lastProvider = "kakao")
                server.enqueue(ok())

                repository.logout()

                assertEquals(1, kakaoSignOut.calls)
                assertNull(tokenStore.tokens)
                assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
            }
            assertEquals(listOf("/api/v1/auth/logout", "/api/v1/auth/logout"), takeAll().map { it.path })
        }

    private suspend fun signedIn(lastProvider: String? = "google") {
        authSession.signIn(AuthTokens("a1", "r1"), MEMBER_ID)
        sessionStore.session = MemberSession(onboarded = true, lastProvider = lastProvider, memberId = MEMBER_ID)
    }

    /** 플랜 S15P31E101-286 T10. 서버가 받으면 토큰·세션·로컬 데이터를 지우고 탈퇴로 로그아웃한다(설계 결정 3·4) */
    @Test
    fun withdrawCallsDeleteThenClearsLocally() =
        runTest {
            val repository = authenticatedRepository()
            signedIn()
            server.enqueue(ok())

            val result = repository.withdraw()

            assertEquals(WithdrawalResult.Withdrawn, result)
            val request = takeAll().single()
            assertEquals("DELETE", request.method)
            assertEquals("/api/v1/members/me", request.path)
            assertEquals("Bearer a1", request.getHeader("Authorization"))
            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(), sessionStore.session)
            assertEquals(listOf(MEMBER_ID), cleaner.cleared)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), authSession.state.value)
            // 마지막 제공자가 카카오가 아니면 카카오 연결을 끊지 않는다
            assertEquals(0, kakaoSignOut.unlinkCalls)
        }

    /** 플랜 S15P31E101-312 T10. 심사용 계정으로 로그인한 폰에서 탈퇴해도 카카오 연결을 끊지 않는다 */
    @Test
    fun reviewAccountWithdrawalDoesNotUnlinkKakao() =
        runTest {
            val repository = authenticatedRepository()
            signedIn(lastProvider = "review")
            server.enqueue(ok())

            assertEquals(WithdrawalResult.Withdrawn, repository.withdraw())

            assertEquals(0, kakaoSignOut.unlinkCalls)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), authSession.state.value)
        }

    /** 플랜 T11. 서버에 닿지 못하면 아무것도 지우지 않는다 */
    @Test
    fun withdrawKeepsEverythingOnNetworkFailure() =
        runTest {
            val repository = authenticatedRepository()
            signedIn()
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

            assertEquals(WithdrawalResult.Failure, repository.withdraw())

            assertEquals(AuthTokens("a1", "r1"), tokenStore.tokens)
            assertEquals(MEMBER_ID, sessionStore.session.memberId)
            assertTrue(cleaner.cleared.isEmpty())
            assertEquals(AuthState.SignedIn, authSession.state.value)
        }

    /** 플랜 T12. 서버 오류면 아무것도 지우지 않는다 */
    @Test
    fun withdrawKeepsEverythingOnServerError() =
        runTest {
            val repository = authenticatedRepository()
            signedIn()
            server.enqueue(error(500, "INTERNAL_ERROR"))

            assertEquals(WithdrawalResult.Failure, repository.withdraw())

            assertEquals(AuthTokens("a1", "r1"), tokenStore.tokens)
            assertTrue(cleaner.cleared.isEmpty())
            assertEquals(AuthState.SignedIn, authSession.state.value)
        }

    /** 플랜 T13. 재발급까지 거절되면 만료로 로그아웃된 뒤라 로그인 필요다 */
    @Test
    fun withdrawReturnsLoginRequiredWhenRefreshRejected() =
        runTest {
            val repository = authenticatedRepository()
            signedIn()
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(error(401, "AUTH_REFRESH_INVALID"))

            assertEquals(WithdrawalResult.LoginRequired, repository.withdraw())

            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), authSession.state.value)
        }

    /** 리뷰 U1. 재발급 뒤 다시 보낸 요청도 401이면 인증기가 정리하지 않으므로, 만료로 로그아웃해 탈퇴 화면에 남지 않게 한다 */
    @Test
    fun withdrawSignsOutWhenRetriedRequestIsRejected() =
        runTest {
            val repository = authenticatedRepository()
            signedIn()
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(renewed())
            server.enqueue(error(401, "UNAUTHORIZED"))

            assertEquals(WithdrawalResult.LoginRequired, repository.withdraw())

            assertNull(tokenStore.tokens)
            assertTrue(cleaner.cleared.isEmpty())
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), authSession.state.value)
        }

    /** 리뷰 U3. 토큰의 회원이 없으면(404) 다시 눌러도 같으므로 로그인 필요로 보고 만료로 로그아웃한다 */
    @Test
    fun withdrawReturnsLoginRequiredWhenMemberNotFound() =
        runTest {
            val repository = authenticatedRepository()
            signedIn()
            server.enqueue(error(404, "NOT_FOUND"))

            assertEquals(WithdrawalResult.LoginRequired, repository.withdraw())

            assertNull(tokenStore.tokens)
            assertTrue(cleaner.cleared.isEmpty())
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), authSession.state.value)
        }

    /** 플랜 T14. 서버가 받은 뒤 호출이 취소돼도 로컬 정리는 끝까지 한다 */
    @Test
    fun withdrawFinishesCleanupWhenCancelledAfterSuccess() =
        runTest {
            val repository = authenticatedRepository()
            signedIn(lastProvider = SocialProvider.KAKAO.path)
            server.enqueue(ok())
            lateinit var call: Job
            // 서버 응답을 받은 뒤(연결 끊기 단계) 호출을 취소한다
            kakaoSignOut.onUnlink = { call.cancel() }

            call = async { repository.withdraw() }
            call.join()

            assertTrue(call.isCancelled)
            assertNull(tokenStore.tokens)
            assertEquals(listOf(MEMBER_ID), cleaner.cleared)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), authSession.state.value)
        }

    /** 플랜 T15. 다른 기기에서 탈퇴한 회원은 재발급 없이 로그인으로 간다(설계 결정 7) */
    @Test
    fun startDestinationGoesToLoginWhenMemberWithdrawn() =
        runTest {
            val repository = authenticatedRepository()
            tokenStore.tokens = AuthTokens("a1", "r1")
            sessionStore.session = MemberSession(onboarded = true, memberId = MEMBER_ID)
            authSession.load()
            server.enqueue(error(401, "MEMBER_WITHDRAWN"))

            assertEquals(StartDestination.LOGIN, repository.startDestination())

            val requests = takeAll()
            assertEquals(1, requests.size)
            assertTrue(requests.none { it.path == "/api/v1/auth/refresh" })
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), authSession.state.value)
        }

    /** 플랜 T32. 카카오로 로그인했으면 연결을 끊고, 끊기에 실패해도 탈퇴는 끝난다(7장 U4) */
    @Test
    fun withdrawUnlinksKakaoEvenIfUnlinkFails() =
        runTest {
            val repository = authenticatedRepository()
            signedIn(lastProvider = SocialProvider.KAKAO.path)
            kakaoSignOut.unlinkFailure = IllegalStateException("카카오 SDK 오류")
            server.enqueue(ok())

            assertEquals(WithdrawalResult.Withdrawn, repository.withdraw())

            assertEquals(1, kakaoSignOut.unlinkCalls)
            assertEquals(0, kakaoSignOut.calls)
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), authSession.state.value)
        }

    /** 플랜 S15P31E101-363 T14. 온보딩을 마친 회원이 로그인하면 알림 기기 등록을 요청하고, 온보딩 전 회원은 요청하지 않는다 */
    @Test
    fun onboardedLoginRequestsPushSync() =
        runTest {
            server.enqueue(loginResponse(onboarded = true))
            repository.login(SocialProvider.GOOGLE, providerToken = "t", socialName = null)
            assertEquals(listOf("sync"), pushDevices.events)

            pushDevices.events.clear()
            server.enqueue(loginResponse(onboarded = false))
            repository.login(SocialProvider.GOOGLE, providerToken = "t", socialName = null)
            assertTrue(pushDevices.events.isEmpty())
        }

    /** 플랜 S15P31E101-363 T15. 온보딩을 마치거나(200) 이미 마친 회원(409)이면 등록을 요청한다 */
    @Test
    fun completingOnboardingRequestsPushSync() =
        runTest {
            server.enqueue(profileResponse())
            repository.completeOnboarding(SAMPLE_PROFILE)
            server.enqueue(error(409, "MEMBER_ALREADY_ONBOARDED"))
            repository.completeOnboarding(SAMPLE_PROFILE)

            assertEquals(listOf("sync", "sync"), pushDevices.events)
        }

    /** 플랜 S15P31E101-363 T16. 앱을 다시 켤 때 서버가 온보딩 완료라고 답하면 등록을 요청한다 */
    @Test
    fun startCheckRequestsPushSyncWhenServerSaysOnboarded() =
        runTest {
            signedIn()
            server.enqueue(profileResponse())

            assertEquals(StartDestination.HOME, repository.startDestination())
            assertEquals(listOf("sync"), pushDevices.events)
        }

    /** 플랜 S15P31E101-363 T17. 등록 요청이 실패해도 로그인과 온보딩 결과는 그대로다 */
    @Test
    fun pushSyncFailureDoesNotFailLoginOrOnboarding() =
        runTest {
            pushDevices.syncFailure = IllegalStateException("등록 실패")
            server.enqueue(loginResponse(onboarded = true))

            assertEquals(
                LoginResult.Success(onboarded = true),
                repository.login(SocialProvider.KAKAO, providerToken = "t", socialName = null),
            )

            server.enqueue(profileResponse(nickname = "지현"))
            assertEquals(OnboardingResult.Completed(nickname = "지현"), repository.completeOnboarding(SAMPLE_PROFILE))
        }

    /**
     * 플랜 S15P31E101-363 T18. 로그아웃은 서버 로그아웃보다 먼저 이 폰을 알림 기기에서 뺀다. 해제가 실패하거나 해제 제한 시간보다 늦어도
     * 서버 로그아웃은 나가고(리뷰 W3) 로그아웃 상태가 된다
     */
    @Test
    fun logoutUnregistersPushDeviceBeforeServerLogout() =
        runTest {
            val repository = authenticatedRepository()
            var requestsAtUnregister = -1
            pushDevices.onUnregister = { requestsAtUnregister = server.requestCount }
            signedIn()
            server.enqueue(ok())

            repository.logout()

            assertEquals(0, requestsAtUnregister)
            assertEquals("/api/v1/auth/logout", server.takeRequest(1, TimeUnit.SECONDS)?.path)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)

            for (setUp in listOf<() -> Unit>(
                { pushDevices.unregisterFailure = IllegalStateException("해제 실패") },
                {
                    pushDevices.unregisterFailure = null
                    pushDevices.unregisterDelay = LOGOUT_TIMEOUT * 4
                },
            )) {
                setUp()
                signedIn()
                server.enqueue(ok())

                val started = System.nanoTime()
                repository.logout()
                val elapsed = (System.nanoTime() - started).nanoseconds

                assertTrue("로그아웃이 ${elapsed}만에 끝났다", elapsed < LOGOUT_TIMEOUT * 3)
                assertEquals("/api/v1/auth/logout", server.takeRequest(1, TimeUnit.SECONDS)?.path)
                assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
            }
        }

    /** 리뷰 W3. 온보딩 전 회원은 알림 기기가 없으므로 해제를 건너뛰고 서버 로그아웃만 한다 */
    @Test
    fun logoutSkipsUnregisterBeforeOnboarding() =
        runTest {
            val repository = authenticatedRepository()
            authSession.signIn(AuthTokens("a1", "r1"), MEMBER_ID)
            sessionStore.session = MemberSession(onboarded = false, lastProvider = "google", memberId = MEMBER_ID)
            server.enqueue(ok())

            repository.logout()

            assertTrue("unregister" !in pushDevices.events)
            assertEquals("/api/v1/auth/logout", server.takeRequest(1, TimeUnit.SECONDS)?.path)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), authSession.state.value)
        }

    /** 플랜 S15P31E101-363 T19. 탈퇴는 서버가 기기를 이미 지우므로 해제 API를 부르지 않는다 */
    @Test
    fun withdrawDoesNotUnregisterPushDevice() =
        runTest {
            val repository = authenticatedRepository()
            signedIn()
            server.enqueue(ok())

            assertEquals(WithdrawalResult.Withdrawn, repository.withdraw())
            assertTrue("unregister" !in pushDevices.events)
        }

    private companion object {
        const val MEMBER_ID = 5L
        val START_CHECK_TIMEOUT = 500.milliseconds
        val LOGOUT_TIMEOUT = 500.milliseconds
        val UNREGISTER_TIMEOUT = 200.milliseconds

        val SAMPLE_PROFILE =
            OnboardingProfile(
                nickname = "지현",
                healthGoal = HealthGoal.LOSE,
                gender = Gender.FEMALE,
                birthDate = LocalDate.of(1998, 3, 14),
                heightCm = BigDecimal("175.5"),
                weightKg = BigDecimal("61.40"),
                activityLevel = ActivityLevel.MODERATE,
            )
    }
}
