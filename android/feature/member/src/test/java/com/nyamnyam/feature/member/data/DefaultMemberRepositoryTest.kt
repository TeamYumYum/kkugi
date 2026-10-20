package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.network.networkConverterFactory
import com.nyamnyam.core.network.service.AuthService
import com.nyamnyam.feature.member.data.model.LoginFailure
import com.nyamnyam.feature.member.data.model.LoginResult
import com.nyamnyam.feature.member.data.model.OnboardingResult
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.data.model.StartDestination
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/** 로그인과 시작 화면 결정(REQ-MEMBER-01·02·07). 서버는 MockWebServer, 저장소는 메모리 대역이다. */
class DefaultMemberRepositoryTest {
    private val server = MockWebServer()
    private val tokenStore = FakeAuthTokenStore()
    private val sessionStore = FakeMemberSessionStore()
    private lateinit var repository: DefaultMemberRepository

    @Before
    fun setUp() {
        server.start()
        val authService =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(networkConverterFactory())
                .build()
                .create(AuthService::class.java)
        repository = DefaultMemberRepository(authService, tokenStore, sessionStore)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun loginResponse(onboarded: Boolean) =
        MockResponse().setBody("""{"success":true,"data":{"accessToken":"a","refreshToken":"r","onboarded":$onboarded},"error":null}""")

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
            assertEquals(MemberSession(onboarded = false, lastProvider = "kakao", socialName = "지현"), sessionStore.session)
        }

    @Test
    fun onboardedLoginDropsSocialName() =
        runTest {
            server.enqueue(loginResponse(onboarded = true))

            repository.login(SocialProvider.GOOGLE, providerToken = "id-token", socialName = "지현")

            assertEquals(MemberSession(onboarded = true, lastProvider = "google", socialName = null), sessionStore.session)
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
    fun notOnboardedGoesToOnboarding() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")

            assertEquals(StartDestination.ONBOARDING, repository.startDestination())
        }

    @Test
    fun onboardedGoesHome() =
        runTest {
            tokenStore.tokens = AuthTokens("a", "r")
            sessionStore.session = MemberSession(onboarded = true)

            assertEquals(StartDestination.HOME, repository.startDestination())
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

    @Test
    fun completingOnboardingMarksSessionOnboarded() =
        runTest {
            sessionStore.session = MemberSession(onboarded = false, lastProvider = "kakao", socialName = "지현")

            val result = repository.completeOnboarding(SAMPLE_PROFILE)

            assertEquals(OnboardingResult.Completed, result)
            assertEquals(MemberSession(onboarded = true, lastProvider = "kakao", socialName = null), sessionStore.session)
        }

    private companion object {
        val SAMPLE_PROFILE =
            com.nyamnyam.feature.member.data.model.OnboardingProfile(
                nickname = "지현",
                healthGoal = com.nyamnyam.feature.member.data.model.HealthGoal.LOSE,
                gender = com.nyamnyam.feature.member.data.model.Gender.FEMALE,
                birthDate = java.time.LocalDate.of(1998, 3, 14),
                heightCm = java.math.BigDecimal("163.00"),
                weightKg = java.math.BigDecimal("61.40"),
                activityLevel = com.nyamnyam.feature.member.data.model.ActivityLevel.MODERATE,
            )
    }
}
