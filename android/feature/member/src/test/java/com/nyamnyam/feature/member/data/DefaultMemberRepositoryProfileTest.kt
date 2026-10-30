package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.network.networkConverterFactory
import com.nyamnyam.core.network.service.AuthService
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.AvatarChangeResult
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.LatestWeightResult
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.data.model.ProfileUpdateResult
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
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.time.Duration.Companion.milliseconds

/** 프로필 조회와 수정(REQ-MEMBER-08·09). 서버는 MockWebServer, 저장소는 메모리 대역이다. */
class DefaultMemberRepositoryProfileTest {
    private val server = MockWebServer()
    private val tokenStore = FakeAuthTokenStore()
    private val sessionStore = FakeMemberSessionStore()
    private lateinit var repository: DefaultMemberRepository

    @Before
    fun setUp() {
        server.start()
        val retrofit =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(networkConverterFactory())
                .build()
        repository =
            DefaultMemberRepository(
                retrofit.create(AuthService::class.java),
                retrofit.create(MemberService::class.java),
                retrofit.create(CoachingService::class.java),
                tokenStore,
                sessionStore,
                startCheckTimeout = 500.milliseconds,
                authSession = AuthSession(tokenStore, sessionStore),
                kakaoSignOut = FakeKakaoSignOut(),
                logoutTimeout = 500.milliseconds,
                unregisterTimeout = 200.milliseconds,
                pushDevices = FakePushDeviceRegistrar(),
            )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun error(
        status: Int,
        code: String,
    ) = MockResponse().setResponseCode(status).setBody("""{"success":false,"data":null,"error":{"code":"$code","message":"x"}}""")

    private fun profileResponse(
        nickname: String = "지현",
        birthDate: String = "1998-03-14",
        avatar: String = "FRONT",
    ) = MockResponse().setBody(
        """{"success":true,"data":{"nickname":"$nickname","healthGoal":"LOSE","gender":"FEMALE","birthDate":"$birthDate",""" +
            """"heightCm":163.0,"startWeightKg":61.4,"activityLevel":"MODERATE","avatar":"$avatar","onboardedAt":"2026-10-20T10:00:00+09:00"},"error":null}""",
    )

    /** S15P31E101-337 플랜 T3. 서버가 준 그림을 그대로 읽는다 */
    @Test
    fun loadProfileReadsAvatar() =
        runTest {
            server.enqueue(profileResponse(avatar = "SMILE"))

            val profile = (repository.loadProfile() as ProfileLoadResult.Loaded).profile

            assertEquals(ProfileAvatar.SMILE, profile.avatar)
        }

    /** S15P31E101-337 플랜 T1. 고른 그림만 보내고, 응답의 프로필을 돌려준다 */
    @Test
    fun changeAvatarSendsChoice() =
        runTest {
            server.enqueue(profileResponse(avatar = "WINK"))

            val result = repository.changeAvatar(ProfileAvatar.WINK)

            val request = server.takeRequest()
            assertEquals("PUT", request.method)
            assertEquals("/api/v1/members/me/profile/avatar", request.path)
            assertEquals("""{"avatar":"WINK"}""", request.body.readUtf8())
            assertEquals(ProfileAvatar.WINK, (result as AvatarChangeResult.Changed).profile.avatar)
        }

    /** S15P31E101-337 리뷰 F2. 8종 모두 같은 이름으로 보내고 같은 그림으로 읽는다. 짝이 뒤바뀌면 실패한다 */
    @Test
    fun everyAvatarRoundTrips() =
        runTest {
            ProfileAvatar.entries.forEach { avatar ->
                server.enqueue(profileResponse(avatar = avatar.name))

                val result = repository.changeAvatar(avatar)

                assertEquals("{\"avatar\":\"${avatar.name}\"}", server.takeRequest().body.readUtf8())
                assertEquals(avatar, (result as AvatarChangeResult.Changed).profile.avatar)
            }
        }

    /** S15P31E101-337 플랜 T2. 실패는 프로필 수정과 같이 다시 로그인·온보딩·그 밖으로 가른다 */
    @Test
    fun changeAvatarMapsFailures() =
        runTest {
            sessionStore.session = MemberSession(onboarded = true)
            server.enqueue(error(401, "UNAUTHORIZED"))
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            server.enqueue(error(500, "INTERNAL_ERROR"))
            server.enqueue(error(403, "MEMBER_NOT_ONBOARDED"))

            assertEquals(AvatarChangeResult.LoginRequired, repository.changeAvatar(ProfileAvatar.CALM))
            assertEquals(AvatarChangeResult.Failure, repository.changeAvatar(ProfileAvatar.CALM))
            assertEquals(AvatarChangeResult.Failure, repository.changeAvatar(ProfileAvatar.CALM))
            assertEquals(true, sessionStore.session.onboarded)
            assertEquals(AvatarChangeResult.OnboardingRequired, repository.changeAvatar(ProfileAvatar.CALM))
            assertEquals(false, sessionStore.session.onboarded)
        }

    @Test
    fun loadProfileReadsServerProfile() =
        runTest {
            server.enqueue(profileResponse())

            val result = repository.loadProfile()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/members/me/profile", request.path)
            assertEquals(
                ProfileLoadResult.Loaded(
                    MemberProfile(
                        nickname = "지현",
                        healthGoal = HealthGoal.LOSE,
                        gender = Gender.FEMALE,
                        birthDate = LocalDate.of(1998, 3, 14),
                        heightCm = BigDecimal("163.0"),
                        startWeightKg = BigDecimal("61.4"),
                        activityLevel = ActivityLevel.MODERATE,
                    ),
                ),
                result,
            )
        }

    /** S15P31E101-237 플랜 T8. 수정 요청에 몸무게를 보내지 않는다. 시작 체중은 서버가 그대로 둔다 */
    @Test
    fun updateProfileSendsWholeProfile() =
        runTest {
            server.enqueue(profileResponse(nickname = "꾸기 왕"))

            val result = repository.updateProfile(SAMPLE_PROFILE)

            val request = server.takeRequest()
            assertEquals("PUT", request.method)
            assertEquals("/api/v1/members/me/profile", request.path)
            assertEquals(
                """{"nickname":"꾸기 왕","healthGoal":"GAIN","gender":"MALE","birthDate":"1990-01-02",""" +
                    """"heightCm":175.56,"activityLevel":"VERY_ACTIVE"}""",
                request.body.readUtf8(),
            )
            val updated = (result as ProfileUpdateResult.Updated).profile
            assertEquals("꾸기 왕", updated.nickname)
            assertEquals(LocalDate.of(1998, 3, 14), updated.birthDate)
        }

    /** S15P31E101-237 플랜 T9. 현재 몸무게는 Coaching 최신 체중 API에서 읽는다 */
    @Test
    fun loadLatestWeightReadsLatestRecord() =
        runTest {
            server.enqueue(
                MockResponse().setBody("""{"success":true,"data":{"weightKg":64.5,"recordedOn":"2026-10-22"},"error":null}"""),
            )

            val result = repository.loadLatestWeight()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/weight-records/latest", request.path)
            assertEquals(LatestWeightResult.Loaded(BigDecimal("64.5")), result)
        }

    /** S15P31E101-237 플랜 T9. 기록이 없어 날짜가 null이어도 시작 체중을 읽는다 */
    @Test
    fun loadLatestWeightReadsStartWeightWithoutDate() =
        runTest {
            server.enqueue(MockResponse().setBody("""{"success":true,"data":{"weightKg":70.0,"recordedOn":null},"error":null}"""))

            assertEquals(LatestWeightResult.Loaded(BigDecimal("70.0")), repository.loadLatestWeight())
        }

    /** S15P31E101-237 플랜 T9. 401은 다시 로그인, 그 밖의 실패는 실패다 */
    @Test
    fun loadLatestWeightMapsFailures() =
        runTest {
            server.enqueue(error(401, "UNAUTHORIZED"))
            assertEquals(LatestWeightResult.LoginRequired, repository.loadLatestWeight())

            server.enqueue(error(500, "INTERNAL_ERROR"))
            assertEquals(LatestWeightResult.Failure, repository.loadLatestWeight())
        }

    /** S15P31E101-333 플랜 T1. 하루 목표는 Coaching 계획에서 읽고 홈과 같이 정수로 반올림한다 */
    @Test
    fun loadDailyTargetKcalRounds() =
        runTest {
            server.enqueue(
                MockResponse().setBody(
                    """{"success":true,"data":{"targetKcal":1849.5,"carbRatio":40.0,"proteinRatio":35.0,"fatRatio":25.0,""" +
                        """"startedOn":"2026-10-28","recalcPending":false},"error":null}""",
                ),
            )

            val result = repository.loadDailyTargetKcal()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/coaching-plan/me", request.path)
            assertEquals(1850, result)
        }

    /** S15P31E101-333 플랜 T2. 읽지 못하면 null이고 화면은 빈 칸으로 둔다 */
    @Test
    fun loadDailyTargetKcalFailureIsNull() =
        runTest {
            server.enqueue(error(401, "UNAUTHORIZED"))
            assertNull(repository.loadDailyTargetKcal())

            server.enqueue(error(500, "INTERNAL_ERROR"))
            assertNull(repository.loadDailyTargetKcal())
        }

    /** 조회 응답의 생년월일을 읽지 못하면 보여 줄 프로필이 없으므로 실패다 */
    @Test
    fun loadProfileFailsWhenBirthDateUnreadable() =
        runTest {
            server.enqueue(profileResponse(birthDate = "1998/03/14"))

            assertEquals(ProfileLoadResult.Failure, repository.loadProfile())
        }

    /** 저장 응답의 생년월일을 읽지 못해도 저장은 끝났으므로 보낸 값으로 보여 준다 */
    @Test
    fun updateProfileKeepsSentProfileWhenBirthDateUnreadable() =
        runTest {
            server.enqueue(profileResponse(birthDate = "1998/03/14"))

            assertEquals(ProfileUpdateResult.Updated(SAMPLE_PROFILE), repository.updateProfile(SAMPLE_PROFILE))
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

                assertEquals(ProfileUpdateResult.Rejected(rejection), repository.updateProfile(SAMPLE_PROFILE))
            }
        }

    @Test
    fun rejectedTokenNeedsLogin() =
        runTest {
            listOf("UNAUTHORIZED", "AUTH_TOKEN_EXPIRED").forEach { code ->
                server.enqueue(error(401, code))
                assertEquals(ProfileLoadResult.LoginRequired, repository.loadProfile())

                server.enqueue(error(401, code))
                assertEquals(ProfileUpdateResult.LoginRequired, repository.updateProfile(SAMPLE_PROFILE))
            }
        }

    /** 서버가 온보딩 전으로 보면 온보딩으로 가고, 다음 시작 때 같은 판단이 나오도록 세션도 맞춘다 */
    @Test
    fun notOnboardedGoesToOnboarding() =
        runTest {
            sessionStore.session = MemberSession(onboarded = true, lastProvider = "kakao")
            server.enqueue(error(403, "MEMBER_NOT_ONBOARDED"))

            assertEquals(ProfileLoadResult.OnboardingRequired, repository.loadProfile())
            assertEquals(MemberSession(onboarded = false, lastProvider = "kakao"), sessionStore.session)

            sessionStore.session = MemberSession(onboarded = true)
            server.enqueue(error(403, "MEMBER_NOT_ONBOARDED"))

            assertEquals(ProfileUpdateResult.OnboardingRequired, repository.updateProfile(SAMPLE_PROFILE))
            assertEquals(false, sessionStore.session.onboarded)
        }

    @Test
    fun networkAndServerErrorsFail() =
        runTest {
            sessionStore.session = MemberSession(onboarded = true)
            repeat(2) {
                server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
                server.enqueue(error(500, "INTERNAL_ERROR"))
                server.enqueue(error(400, "INVALID_INPUT"))
            }

            repeat(3) { assertEquals(ProfileLoadResult.Failure, repository.loadProfile()) }
            repeat(3) { assertEquals(ProfileUpdateResult.Failure, repository.updateProfile(SAMPLE_PROFILE)) }
            assertEquals(MemberSession(onboarded = true), sessionStore.session)
        }

    private companion object {
        val SAMPLE_PROFILE =
            MemberProfile(
                nickname = "꾸기 왕",
                healthGoal = HealthGoal.GAIN,
                gender = Gender.MALE,
                birthDate = LocalDate.of(1990, 1, 2),
                heightCm = BigDecimal("175.56"),
                startWeightKg = BigDecimal("68.00"),
                activityLevel = ActivityLevel.VERY_ACTIVE,
            )
    }
}
