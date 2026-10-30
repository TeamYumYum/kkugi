package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.auth.SignOutReason
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.generated.model.LoginResponse
import com.nyamnyam.core.network.generated.model.MemberProfileResponse
import com.nyamnyam.core.network.generated.model.OnboardingRequest
import com.nyamnyam.core.network.generated.model.ProfileAvatarRequest
import com.nyamnyam.core.network.generated.model.ProfileUpdateRequest
import com.nyamnyam.core.network.generated.model.ReviewLoginRequest
import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import com.nyamnyam.core.network.service.AuthService
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.core.push.PushDeviceRegistrar
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.AvatarChangeResult
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.LatestWeightResult
import com.nyamnyam.feature.member.data.model.LoginFailure
import com.nyamnyam.feature.member.data.model.LoginResult
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingRejection
import com.nyamnyam.feature.member.data.model.OnboardingResult
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.data.model.ProfileUpdateResult
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.data.model.StartDestination
import com.nyamnyam.feature.member.data.model.WithdrawalResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [MemberRepository] 구현. 데이터 소스는 생성자로 받는다(Hilt). feature 모듈은 Room을 쓰지 않는다
 * (규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * 로그인은 서버를 부르고 토큰과 회원 ID를 [authSession]으로, 온보딩 여부·제공자·표시 이름을 [sessionStore]에 둔다(S15P31E101-133·250).
 * 세션의 온보딩 여부는 서버 상태의 사본이다. 온보딩 응답과 앱 시작 때의 프로필 조회로 서버에 맞춘다(모델 문서 4장).
 * 프로필 화면의 조회·저장이 서버에서 온보딩 전 회원(403)으로 판정되어도 세션을 같은 기준으로 맞춘다(S15P31E101-136).
 *
 * 토큰 저장과 로컬 로그아웃은 [authSession]을 거쳐 로그인 상태가 함께 바뀌게 한다(S15P31E101-134). 보호 API의 401은 :core의 인증기가
 * 먼저 재발급하므로, 여기까지 오는 401은 재발급도 실패해 토큰이 정리된 뒤다.
 *
 * @param startCheckTimeout 앱 시작 때 서버에 온보딩 여부를 묻고 기다리는 최대 시간. 넘으면 세션 값으로 고른다
 * @param logoutTimeout 로그아웃 때 서버 응답을 기다리는 최대 시간. 넘으면 기다리지 않고 로컬에서 로그아웃한다(4장 Q2)
 * @param unregisterTimeout 로그아웃 때 알림 기기 해제를 기다리는 최대 시간. 서버 로그아웃과 따로 재서, 해제가 늦어도 서버 로그아웃은 나간다(리뷰 W3)
 * @param pushDevices 알림 기기 등록·해제(REQ-MEMBER-12, S15P31E101-363 D5·D6). 온보딩을 마친 회원의 로그인 직후, 온보딩 완료 직후, 시작 분기에서
 * 서버가 온보딩 완료라고 답한 직후 등록을 요청하고 기다리지 않는다. 실패해도 로그인·온보딩·홈 진입을 막지 않는다
 */
class DefaultMemberRepository
    internal constructor(
        private val authService: AuthService,
        private val memberService: MemberService,
        private val coachingService: CoachingService,
        private val tokenStore: AuthTokenStore,
        private val sessionStore: MemberSessionStore,
        private val startCheckTimeout: Duration,
        private val authSession: AuthSession,
        private val kakaoSignOut: KakaoSignOut,
        private val logoutTimeout: Duration,
        private val unregisterTimeout: Duration,
        private val pushDevices: PushDeviceRegistrar,
    ) : MemberRepository {
        @Inject
        constructor(
            authService: AuthService,
            memberService: MemberService,
            coachingService: CoachingService,
            tokenStore: AuthTokenStore,
            sessionStore: MemberSessionStore,
            authSession: AuthSession,
            kakaoSignOut: KakaoSignOut,
            pushDevices: PushDeviceRegistrar,
        ) : this(
            authService,
            memberService,
            coachingService,
            tokenStore,
            sessionStore,
            START_CHECK_TIMEOUT,
            authSession,
            kakaoSignOut,
            LOGOUT_TIMEOUT,
            UNREGISTER_TIMEOUT,
            pushDevices,
        )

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
                    if (result == OnboardingResult.AlreadyOnboarded) {
                        markOnboarded()
                        requestPushSync()
                    }
                    return result
                }
            markOnboarded()
            requestPushSync()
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
            return saveLogin(response, lastProvider = provider.path, socialName = socialName)
        }

        override suspend fun loginWithReviewAccount(
            loginId: String,
            password: String,
        ): LoginResult {
            val response =
                try {
                    apiCall({ authService.loginWithReviewAccount(ReviewLoginRequest(loginId = loginId, password = password)) }) { it.data }
                } catch (e: ApiException) {
                    return LoginResult.Failure(e.toReviewLoginFailure())
                }
            return saveLogin(response, lastProvider = REVIEW_PROVIDER_PATH, socialName = null)
        }

        private suspend fun saveLogin(
            response: LoginResponse,
            lastProvider: String,
            socialName: String?,
        ): LoginResult {
            try {
                authSession.signIn(
                    AuthTokens(accessToken = response.accessToken, refreshToken = response.refreshToken),
                    memberId = response.memberId,
                )
                sessionStore.update {
                    it.copy(
                        onboarded = response.onboarded,
                        lastProvider = lastProvider,
                        // 표시 이름은 온보딩 닉네임 기본값으로만 쓴다. 온보딩을 마친 회원에게는 남기지 않는다
                        socialName = if (response.onboarded) null else socialName?.takeIf { name -> name.isNotBlank() },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 토큰이나 세션을 저장하지 못하면(Keystore·파일 오류) 새 토큰과 이전 세션이 섞이지 않게 로컬에서 로그아웃하고 실패로 알린다.
                // 저장된 회원 ID도 함께 지워 로그인 상태가 아닌데 회원 ID가 남지 않게 한다(S15P31E101-250)
                authSession.signOut(SignOutReason.NONE)
                return LoginResult.Failure(LoginFailure.UNKNOWN)
            }
            if (response.onboarded) requestPushSync()
            return LoginResult.Success(onboarded = response.onboarded)
        }

        override suspend fun lastLoginProvider(): SocialProvider? = SocialProvider.fromPath(sessionStore.read().lastProvider)

        /**
         * 토큰이 있으면 서버에 프로필을 물어 온보딩 여부를 맞춘다. 200이면 홈, 403 `MEMBER_NOT_ONBOARDED`면 온보딩, 토큰이 통하지 않으면 로그인이다.
         * 토큰의 회원이 없을 때도 서버는 403을 주므로 온보딩으로 가고, 제출할 때 404를 받아 로그인으로 간다(계약 `getProfile`).
         * 연결이 안 되거나 [startCheckTimeout] 안에 답이 없으면 세션의 온보딩 여부로 고른다.
         * 토큰은 있는데 회원 ID가 없으면(회원 ID를 받기 전의 로그인) 서버에 묻지 않고 로컬에서 로그아웃해 다시 로그인하게 한다(S15P31E101-250).
         */
        override suspend fun startDestination(): StartDestination {
            if (tokenStore.read() == null) return StartDestination.LOGIN
            if (sessionStore.read().memberId == null) {
                authSession.signOut(SignOutReason.NONE)
                return StartDestination.LOGIN
            }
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
            if (serverOnboarded == true) requestPushSync()
            val onboarded = serverOnboarded ?: sessionStore.read().onboarded
            return if (onboarded) StartDestination.HOME else StartDestination.ONBOARDING
        }

        override suspend fun loadProfile(): ProfileLoadResult {
            val response =
                try {
                    apiCall({ memberService.getProfile() }) { it.data }
                } catch (e: ApiException) {
                    return when (profileFailureOf(e)) {
                        ProfileFailure.LOGIN -> ProfileLoadResult.LoginRequired
                        ProfileFailure.ONBOARDING -> ProfileLoadResult.OnboardingRequired
                        else -> ProfileLoadResult.Failure
                    }
                }
            val profile = response.toProfile() ?: return ProfileLoadResult.Failure
            return ProfileLoadResult.Loaded(profile)
        }

        /** 현재 몸무게는 Coaching 체중 기록에서 읽는다(S15P31E101-230). 마이 화면만 쓰므로 온보딩 전 판정은 프로필 조회에 맡긴다 */
        override suspend fun loadLatestWeight(): LatestWeightResult {
            val response =
                try {
                    apiCall({ coachingService.getLatestWeightRecord() }) { it.data }
                } catch (e: ApiException) {
                    return if (e.code in TOKEN_REJECTED) LatestWeightResult.LoginRequired else LatestWeightResult.Failure
                }
            return LatestWeightResult.Loaded(response.weightKg)
        }

        override suspend fun loadDailyTargetKcal(): Int? =
            try {
                apiCall({ coachingService.getCoachingPlan() }) { it.data }
                    .targetKcal
                    .setScale(0, RoundingMode.HALF_UP)
                    .intValueExact()
            } catch (e: ApiException) {
                null
            }

        override suspend fun updateProfile(profile: MemberProfile): ProfileUpdateResult {
            val response =
                try {
                    apiCall({ memberService.updateProfile(profile.toRequest()) }) { it.data }
                } catch (e: ApiException) {
                    REJECTIONS[e.code]?.let { return ProfileUpdateResult.Rejected(it) }
                    return when (profileFailureOf(e)) {
                        ProfileFailure.LOGIN -> ProfileUpdateResult.LoginRequired
                        ProfileFailure.ONBOARDING -> ProfileUpdateResult.OnboardingRequired
                        else -> ProfileUpdateResult.Failure
                    }
                }
            // 저장은 끝났으므로 응답을 읽지 못해도 보낸 값으로 보여 준다. 다시 열면 서버 값을 읽는다
            return ProfileUpdateResult.Updated(response.toProfile() ?: profile)
        }

        override suspend fun changeAvatar(avatar: ProfileAvatar): AvatarChangeResult {
            val response =
                try {
                    apiCall({ memberService.changeAvatar(ProfileAvatarRequest(avatar.toRequest())) }) { it.data }
                } catch (e: ApiException) {
                    return when (profileFailureOf(e)) {
                        ProfileFailure.LOGIN -> AvatarChangeResult.LoginRequired
                        ProfileFailure.ONBOARDING -> AvatarChangeResult.OnboardingRequired
                        else -> AvatarChangeResult.Failure
                    }
                }
            // 생년월일을 읽지 못해도 바뀐 것은 맞다. 그래도 보여 줄 프로필이 없으므로 실패로 보고, 다시 열면 서버 값을 읽는다
            val profile = response.toProfile() ?: return AvatarChangeResult.Failure
            return AvatarChangeResult.Changed(profile)
        }

        /** 프로필 API 실패를 다시 로그인·온보딩·그 밖으로 가른다. 온보딩 전이면 시작 화면 판단과 같게 세션도 맞춘다 */
        private suspend fun profileFailureOf(e: ApiException): ProfileFailure? =
            when (e.code) {
                in TOKEN_REJECTED -> ProfileFailure.LOGIN
                MEMBER_NOT_ONBOARDED -> {
                    saveSession { it.copy(onboarded = false) }
                    ProfileFailure.ONBOARDING
                }
                else -> null
            }

        private enum class ProfileFailure { LOGIN, ONBOARDING }

        /**
         * 서버 로그아웃은 [logoutTimeout]까지만 기다리고 실패해도 넘어간다(4장 Q2). 액세스 토큰이 만료됐으면 인증기가 먼저 재발급한다.
         * 로컬 로그아웃은 화면을 떠나 호출이 취소돼도 끝까지 한다. 전체를 [AuthSession.loggingOut] 안에서 해, 그 사이 재발급이 거절돼도
         * 상태가 만료가 되지 않고 이유는 "로그아웃"으로 남아 안내가 나오지 않는다.
         * 마지막 제공자가 카카오이면 카카오 SDK 로그아웃도 부른다(4장 Q4-B). 결과를 기다리지 않고 실패는 무시한다. 구글은 부르지 않는다.
         */
        override suspend fun logout() {
            val session = ignoringFailure { sessionStore.read() }
            val lastProvider = session?.lastProvider
            authSession.loggingOut {
                try {
                    withContext(Dispatchers.IO) {
                        // 서버 로그아웃 전에 이 폰을 알림 기기에서 뺀다. 실패하거나 늦어도 로그아웃은 계속한다(docs/design/auth.md 5.4).
                        // 해제는 따로 짧게 기다려 서버 로그아웃(리프레시 토큰 폐기)이 늘 나가게 한다. 온보딩 전 회원은 기기가 없으므로 건너뛴다(리뷰 W3)
                        if (session?.onboarded == true) {
                            withTimeoutOrNull(unregisterTimeout) { ignoringFailure { pushDevices.unregister() } }
                        }
                        withTimeoutOrNull(logoutTimeout) { ignoringFailure { apiCallUnit { authService.logout() } } }
                    }
                } finally {
                    withContext(NonCancellable) {
                        if (lastProvider == SocialProvider.KAKAO.path) ignoringFailure { kakaoSignOut.signOut() }
                        authSession.signOut(SignOutReason.LOGGED_OUT)
                    }
                }
            }
        }

        override suspend fun takeExpiredNotice(): Boolean = authSession.consumeExpiredNotice()

        /**
         * 서버 탈퇴가 성공한 뒤의 정리는 화면을 떠나 호출이 취소돼도 끝까지 한다. 서버는 이미 탈퇴를 확정했기 때문이다.
         * 응답을 받지 못해 실패로 끝나도 다시 누르면 서버가 같은 결과(200)를 준다(S15P31E101-282 설계 결정 4)
         */
        override suspend fun withdraw(): WithdrawalResult {
            val lastProvider = ignoringFailure { sessionStore.read().lastProvider }
            try {
                apiCallUnit { memberService.withdraw() }
            } catch (e: ApiException) {
                if (e.code !in TOKEN_REJECTED && e.code != NOT_FOUND) return WithdrawalResult.Failure
                // 재발급 뒤 다시 보낸 요청도 401이거나 토큰의 회원이 없으면(404) 인증기가 세션을 정리하지 않는다. 로그인 상태로 남으면
                // 탈퇴 화면에서 나갈 수 없으므로 만료로 로그아웃해 :app이 로그인 화면으로 보내게 한다(리뷰 U1·U3)
                if (authSession.state.value == AuthState.SignedIn) authSession.signOut(SignOutReason.EXPIRED)
                return WithdrawalResult.LoginRequired
            }
            withContext(NonCancellable) {
                // 카카오가 서비스 탈퇴 때 권장하는 연결 끊기다. 실패해도 탈퇴는 진행한다(플랜 7장 U4)
                if (lastProvider == SocialProvider.KAKAO.path) ignoringFailure { kakaoSignOut.unlink() }
                authSession.withdrawLocally()
            }
            return WithdrawalResult.Withdrawn
        }

        override suspend fun takeWithdrawnNotice(): Boolean = authSession.consumeWithdrawnNotice()

        /** 알림 기기 등록을 요청한다. 실패해도 로그인·온보딩·시작 분기의 결과를 바꾸지 않는다(S15P31E101-363 D3) */
        private fun requestPushSync() {
            try {
                pushDevices.requestSync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return
            }
        }

        /** 실패해도 로그아웃을 막지 않는 작업. 취소는 그대로 전한다 */
        private inline fun <T> ignoringFailure(block: () -> T): T? =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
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

        private fun ApiException.toReviewLoginFailure(): LoginFailure =
            when (code) {
                AUTH_REVIEW_LOGIN_INVALID -> LoginFailure.INVALID_REVIEW_CREDENTIALS
                NOT_FOUND -> LoginFailure.REVIEW_LOGIN_UNAVAILABLE
                ApiException.NETWORK -> LoginFailure.NETWORK
                else -> LoginFailure.UNKNOWN
            }

        private companion object {
            val START_CHECK_TIMEOUT = 3.seconds
            val LOGOUT_TIMEOUT = 3.seconds
            val UNREGISTER_TIMEOUT = 1.seconds

            /** docs/design/auth.md 6장 */
            const val AUTH_SOCIAL_TOKEN_INVALID = "AUTH_SOCIAL_TOKEN_INVALID"
            const val AUTH_REVIEW_LOGIN_INVALID = "AUTH_REVIEW_LOGIN_INVALID"

            /** 심사용 테스트 계정으로 로그인했을 때 남기는 제공자 값. [SocialProvider]에 없어 "최근 로그인"과 카카오 정리에 걸리지 않는다 */
            const val REVIEW_PROVIDER_PATH = "review"

            /**
             * 토큰이 통하지 않는 401(auth.md 6장). 인증기의 재발급도 실패한 뒤라 토큰이 정리됐으므로 다시 로그인한다.
             * `MEMBER_WITHDRAWN`은 다른 기기에서 탈퇴한 회원이다. 인증기가 이미 탈퇴로 정리했다(S15P31E101-286 설계 결정 7)
             */
            val TOKEN_REJECTED = setOf("UNAUTHORIZED", "AUTH_TOKEN_EXPIRED", "MEMBER_WITHDRAWN")

            /** 토큰의 회원이 없다. 온보딩 API와 탈퇴 API의 404다 */
            const val NOT_FOUND = "NOT_FOUND"

            /** 서버 ErrorCode. 온보딩 API와 프로필 조회·수정의 오류다 */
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

            /** 생년월일을 읽지 못하면 null이다. 계약의 `date` 형식(`1998-03-14`)이 아니면 생긴다 */
            fun MemberProfileResponse.toProfile(): MemberProfile? {
                val birthDate =
                    try {
                        LocalDate.parse(birthDate)
                    } catch (e: DateTimeParseException) {
                        return null
                    }
                return MemberProfile(
                    nickname = nickname,
                    healthGoal =
                        when (healthGoal) {
                            MemberProfileResponse.HealthGoal.LOSE -> HealthGoal.LOSE
                            MemberProfileResponse.HealthGoal.MAINTAIN -> HealthGoal.MAINTAIN
                            MemberProfileResponse.HealthGoal.GAIN -> HealthGoal.GAIN
                        },
                    gender =
                        when (gender) {
                            MemberProfileResponse.Gender.MALE -> Gender.MALE
                            MemberProfileResponse.Gender.FEMALE -> Gender.FEMALE
                        },
                    birthDate = birthDate,
                    heightCm = heightCm,
                    startWeightKg = startWeightKg,
                    activityLevel =
                        when (activityLevel) {
                            MemberProfileResponse.ActivityLevel.SEDENTARY -> ActivityLevel.SEDENTARY
                            MemberProfileResponse.ActivityLevel.LIGHT -> ActivityLevel.LIGHT
                            MemberProfileResponse.ActivityLevel.MODERATE -> ActivityLevel.MODERATE
                            MemberProfileResponse.ActivityLevel.ACTIVE -> ActivityLevel.ACTIVE
                            MemberProfileResponse.ActivityLevel.VERY_ACTIVE -> ActivityLevel.VERY_ACTIVE
                        },
                    avatar =
                        when (avatar) {
                            MemberProfileResponse.Avatar.FRONT -> ProfileAvatar.FRONT
                            MemberProfileResponse.Avatar.IDLE -> ProfileAvatar.IDLE
                            MemberProfileResponse.Avatar.SMILE -> ProfileAvatar.SMILE
                            MemberProfileResponse.Avatar.SPARK -> ProfileAvatar.SPARK
                            MemberProfileResponse.Avatar.WINK -> ProfileAvatar.WINK
                            MemberProfileResponse.Avatar.WOW -> ProfileAvatar.WOW
                            MemberProfileResponse.Avatar.CALM -> ProfileAvatar.CALM
                            MemberProfileResponse.Avatar.CURIOUS -> ProfileAvatar.CURIOUS
                        },
                )
            }

            fun ProfileAvatar.toRequest(): ProfileAvatarRequest.Avatar =
                when (this) {
                    ProfileAvatar.FRONT -> ProfileAvatarRequest.Avatar.FRONT
                    ProfileAvatar.IDLE -> ProfileAvatarRequest.Avatar.IDLE
                    ProfileAvatar.SMILE -> ProfileAvatarRequest.Avatar.SMILE
                    ProfileAvatar.SPARK -> ProfileAvatarRequest.Avatar.SPARK
                    ProfileAvatar.WINK -> ProfileAvatarRequest.Avatar.WINK
                    ProfileAvatar.WOW -> ProfileAvatarRequest.Avatar.WOW
                    ProfileAvatar.CALM -> ProfileAvatarRequest.Avatar.CALM
                    ProfileAvatar.CURIOUS -> ProfileAvatarRequest.Avatar.CURIOUS
                }

            fun MemberProfile.toRequest(): ProfileUpdateRequest =
                ProfileUpdateRequest(
                    nickname = nickname,
                    healthGoal =
                        when (healthGoal) {
                            HealthGoal.LOSE -> ProfileUpdateRequest.HealthGoal.LOSE
                            HealthGoal.MAINTAIN -> ProfileUpdateRequest.HealthGoal.MAINTAIN
                            HealthGoal.GAIN -> ProfileUpdateRequest.HealthGoal.GAIN
                        },
                    gender =
                        when (gender) {
                            Gender.MALE -> ProfileUpdateRequest.Gender.MALE
                            Gender.FEMALE -> ProfileUpdateRequest.Gender.FEMALE
                        },
                    birthDate = birthDate.toString(),
                    heightCm = heightCm,
                    activityLevel =
                        when (activityLevel) {
                            ActivityLevel.SEDENTARY -> ProfileUpdateRequest.ActivityLevel.SEDENTARY
                            ActivityLevel.LIGHT -> ProfileUpdateRequest.ActivityLevel.LIGHT
                            ActivityLevel.MODERATE -> ProfileUpdateRequest.ActivityLevel.MODERATE
                            ActivityLevel.ACTIVE -> ProfileUpdateRequest.ActivityLevel.ACTIVE
                            ActivityLevel.VERY_ACTIVE -> ProfileUpdateRequest.ActivityLevel.VERY_ACTIVE
                        },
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
