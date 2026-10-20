package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import com.nyamnyam.core.network.service.AuthService
import com.nyamnyam.feature.member.data.model.LoginFailure
import com.nyamnyam.feature.member.data.model.LoginResult
import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingResult
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.data.model.StartDestination
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * [MemberRepository] 구현. 데이터 소스는 생성자로 받는다(Hilt). feature 모듈은 Room을 쓰지 않는다
 * (규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * 로그인은 서버를 부르고 토큰을 [tokenStore]에, 온보딩 여부·제공자·표시 이름을 [sessionStore]에 둔다(S15P31E101-133).
 * 온보딩은 아직 서버 없이 완료를 돌려주고 폰의 온보딩 여부만 갱신한다. S15P31E101-149가 [completeOnboarding]을 온보딩 API 호출로 바꾼다.
 */
class DefaultMemberRepository
    @Inject
    constructor(
        private val authService: AuthService,
        private val tokenStore: AuthTokenStore,
        private val sessionStore: MemberSessionStore,
    ) : MemberRepository {
        override suspend fun load(): List<String> = emptyList()

        override suspend fun suggestedNickname(): String? = sessionStore.read().socialName

        /**
         * 온보딩을 마치면 폰의 온보딩 여부를 참으로 바꾸고 표시 이름을 지운다. 그래야 앱을 다시 켜도 온보딩으로 돌아가지 않는다(REQ-MEMBER-06).
         * 서버 호출은 아직 없고 S15P31E101-149가 온보딩 API로 바꾼다.
         */
        override suspend fun completeOnboarding(profile: OnboardingProfile): OnboardingResult {
            sessionStore.update { it.copy(onboarded = true, socialName = null) }
            return OnboardingResult.Completed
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

        override suspend fun startDestination(): StartDestination {
            if (tokenStore.read() == null) return StartDestination.LOGIN
            return if (sessionStore.read().onboarded) StartDestination.HOME else StartDestination.ONBOARDING
        }

        private fun ApiException.toLoginFailure(): LoginFailure =
            when (code) {
                AUTH_SOCIAL_TOKEN_INVALID -> LoginFailure.INVALID_SOCIAL_TOKEN
                ApiException.NETWORK -> LoginFailure.NETWORK
                else -> LoginFailure.UNKNOWN
            }

        private companion object {
            /** docs/design/auth.md 6장 */
            const val AUTH_SOCIAL_TOKEN_INVALID = "AUTH_SOCIAL_TOKEN_INVALID"
        }
    }
