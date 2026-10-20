package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.OnboardingRequest
import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import com.nyamnyam.core.network.service.AuthService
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [MemberRepository] 구현. 데이터 소스는 생성자로 받는다(Hilt). feature 모듈은 Room을 쓰지 않는다
 * (규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * 로그인은 서버를 부르고 토큰을 [tokenStore]에, 온보딩 여부·제공자·표시 이름을 [sessionStore]에 둔다(S15P31E101-133).
 * 세션의 온보딩 여부는 서버 상태의 사본이다. 온보딩 응답과 앱 시작 때의 프로필 조회로 서버에 맞춘다(모델 문서 4장).
 *
 * @param startCheckTimeout 앱 시작 때 서버에 온보딩 여부를 묻고 기다리는 최대 시간. 넘으면 세션 값으로 고른다
 */
class DefaultMemberRepository
    internal constructor(
        private val authService: AuthService,
        private val memberService: MemberService,
        private val tokenStore: AuthTokenStore,
        private val sessionStore: MemberSessionStore,
        private val startCheckTimeout: Duration,
    ) : MemberRepository {
        @Inject
        constructor(
            authService: AuthService,
            memberService: MemberService,
            tokenStore: AuthTokenStore,
            sessionStore: MemberSessionStore,
        ) : this(authService, memberService, tokenStore, sessionStore, START_CHECK_TIMEOUT)

        override suspend fun load(): List<String> = emptyList()

        override suspend fun suggestedNickname(): String? = sessionStore.read().socialName

        /**
         * 서버에 온보딩을 낸다. 마쳤거나(200) 이미 마친 회원(409)이면 폰의 온보딩 여부를 참으로 바꾸고 표시 이름을 지운다.
         * 그래야 앱을 다시 켜도 온보딩으로 돌아가지 않는다(REQ-MEMBER-06).
         */
        override suspend fun completeOnboarding(profile: OnboardingProfile): OnboardingResult {
            val response =
                try {
                    apiCall({ memberService.completeOnboarding(profile.toRequest()) }) { it.data }
                } catch (e: ApiException) {
                    val result = e.toOnboardingResult()
                    if (result == OnboardingResult.AlreadyOnboarded) markOnboarded()
                    return result
                }
            markOnboarded()
            return OnboardingResult.Completed(nickname = response.nickname)
        }

        override suspend fun login(
            provider: SocialProvider,
            providerToken: String,
            socialName: String?,
        ): LoginResult {
            val response =
                try {
                    apiCall({ authService.login(provider.path, SocialLoginRequest(providerToken = providerToken)) }) { it.data }
                } catch (e: ApiException) {
                    return LoginResult.Failure(e.toLoginFailure())
                }
            try {
                tokenStore.save(AuthTokens(accessToken = response.accessToken, refreshToken = response.refreshToken))
                sessionStore.update {
                    it.copy(
                        onboarded = response.onboarded,
                        lastProvider = provider.path,
                        // 표시 이름은 온보딩 닉네임 기본값으로만 쓴다. 온보딩을 마친 회원에게는 남기지 않는다
                        socialName = if (response.onboarded) null else socialName?.takeIf { name -> name.isNotBlank() },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 토큰이나 세션을 저장하지 못하면(Keystore·파일 오류) 새 토큰과 이전 세션이 섞이지 않게 토큰을 지우고 실패로 알린다
                runCatching { tokenStore.clear() }
                return LoginResult.Failure(LoginFailure.UNKNOWN)
            }
            return LoginResult.Success(onboarded = response.onboarded)
        }

        override suspend fun lastLoginProvider(): SocialProvider? = SocialProvider.fromPath(sessionStore.read().lastProvider)

        /**
         * 토큰이 있으면 서버에 프로필을 물어 온보딩 여부를 맞춘다. 200이면 홈, 403 `MEMBER_NOT_ONBOARDED`면 온보딩, 토큰이 통하지 않으면 로그인이다.
         * 토큰의 회원이 없을 때도 서버는 403을 주므로 온보딩으로 가고, 제출할 때 404를 받아 로그인으로 간다(계약 `getProfile`).
         * 연결이 안 되거나 [startCheckTimeout] 안에 답이 없으면 세션의 온보딩 여부로 고른다.
         */
        override suspend fun startDestination(): StartDestination {
            if (tokenStore.read() == null) return StartDestination.LOGIN
            val serverOnboarded =
                try {
                    // IO 디스패처에서 기다려 테스트의 가상 시간이 아니라 실제 시간으로 잰다
                    withContext(Dispatchers.IO) {
                        withTimeoutOrNull(startCheckTimeout) { apiCall({ memberService.getProfile() }) { it.data } }
                    }?.let { true }
                } catch (e: ApiException) {
                    when (e.code) {
                        in TOKEN_REJECTED -> return StartDestination.LOGIN
                        MEMBER_NOT_ONBOARDED -> false
                        else -> null
                    }
                }
            if (serverOnboarded != null) saveSession { it.copy(onboarded = serverOnboarded) }
            val onboarded = serverOnboarded ?: sessionStore.read().onboarded
            return if (onboarded) StartDestination.HOME else StartDestination.ONBOARDING
        }

        private suspend fun markOnboarded() {
            saveSession { it.copy(onboarded = true, socialName = null) }
        }

        /** 세션 저장 실패는 결과를 바꾸지 않는다. 서버가 기준이므로 다음 시작 때의 프로필 조회나 다음 제출(409)에서 다시 맞춰진다 */
        private suspend fun saveSession(transform: (MemberSession) -> MemberSession) {
            try {
                sessionStore.update(transform)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return
            }
        }

        private fun ApiException.toOnboardingResult(): OnboardingResult {
            if (code == MEMBER_ALREADY_ONBOARDED) return OnboardingResult.AlreadyOnboarded
            if (code in TOKEN_REJECTED || code == NOT_FOUND) return OnboardingResult.LoginRequired
            val rejection = REJECTIONS[code] ?: return OnboardingResult.Failure
            return OnboardingResult.Rejected(rejection)
        }

        private fun ApiException.toLoginFailure(): LoginFailure =
            when (code) {
                AUTH_SOCIAL_TOKEN_INVALID -> LoginFailure.INVALID_SOCIAL_TOKEN
                ApiException.NETWORK -> LoginFailure.NETWORK
                else -> LoginFailure.UNKNOWN
            }

        private companion object {
            val START_CHECK_TIMEOUT = 3.seconds

            /** docs/design/auth.md 6장 */
            const val AUTH_SOCIAL_TOKEN_INVALID = "AUTH_SOCIAL_TOKEN_INVALID"

            /** 토큰이 통하지 않는 401(auth.md 6장). 재발급은 S15P31E101-134가 붙이고, 그 전까지는 다시 로그인한다 */
            val TOKEN_REJECTED = setOf("UNAUTHORIZED", "AUTH_TOKEN_EXPIRED")

            /** 토큰의 회원이 없다. 온보딩 API의 404다 */
            const val NOT_FOUND = "NOT_FOUND"

            /** 서버 ErrorCode. 온보딩 API와 프로필 조회의 오류다 */
            const val MEMBER_ALREADY_ONBOARDED = "MEMBER_ALREADY_ONBOARDED"
            const val MEMBER_NOT_ONBOARDED = "MEMBER_NOT_ONBOARDED"
            val REJECTIONS =
                mapOf(
                    "MEMBER_NICKNAME_LENGTH" to OnboardingRejection.NICKNAME_LENGTH,
                    "MEMBER_NICKNAME_CHARACTER" to OnboardingRejection.NICKNAME_CHARACTER,
                    "MEMBER_HEIGHT_OUT_OF_RANGE" to OnboardingRejection.HEIGHT_OUT_OF_RANGE,
                    "MEMBER_WEIGHT_OUT_OF_RANGE" to OnboardingRejection.WEIGHT_OUT_OF_RANGE,
                    "MEMBER_BIRTH_DATE_IN_FUTURE" to OnboardingRejection.BIRTH_DATE_IN_FUTURE,
                    "MEMBER_UNDER_MIN_AGE" to OnboardingRejection.UNDER_MIN_AGE,
                )

            fun OnboardingProfile.toRequest(): OnboardingRequest =
                OnboardingRequest(
                    nickname = nickname,
                    healthGoal =
                        when (healthGoal) {
                            HealthGoal.LOSE -> OnboardingRequest.HealthGoal.LOSE
                            HealthGoal.MAINTAIN -> OnboardingRequest.HealthGoal.MAINTAIN
                            HealthGoal.GAIN -> OnboardingRequest.HealthGoal.GAIN
                        },
                    gender =
                        when (gender) {
                            Gender.MALE -> OnboardingRequest.Gender.MALE
                            Gender.FEMALE -> OnboardingRequest.Gender.FEMALE
                        },
                    birthDate = birthDate.toString(),
                    heightCm = heightCm,
                    weightKg = weightKg,
                    activityLevel =
                        when (activityLevel) {
                            ActivityLevel.SEDENTARY -> OnboardingRequest.ActivityLevel.SEDENTARY
                            ActivityLevel.LIGHT -> OnboardingRequest.ActivityLevel.LIGHT
                            ActivityLevel.MODERATE -> OnboardingRequest.ActivityLevel.MODERATE
                            ActivityLevel.ACTIVE -> OnboardingRequest.ActivityLevel.ACTIVE
                            ActivityLevel.VERY_ACTIVE -> OnboardingRequest.ActivityLevel.VERY_ACTIVE
                        },
                )
        }
    }
