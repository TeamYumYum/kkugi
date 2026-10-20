package com.nyamnyam.feature.member.ui.login

/** 소셜 SDK 로그인 결과. 서버 로그인 전 단계다. */
sealed interface SocialSignInResult {
    /**
     * @property providerToken 카카오는 액세스 토큰, 구글은 ID 토큰(docs/design/auth.md 5.1)
     * @property displayName 소셜 계정의 표시 이름. 동의하지 않았거나 없으면 null
     */
    data class Success(
        val providerToken: String,
        val displayName: String?,
    ) : SocialSignInResult

    /** 회원이 로그인 창을 닫았다. 안내 없이 머문다 */
    data object Cancelled : SocialSignInResult

    /** 이 빌드에 로그인 키가 없다(android/local.properties) */
    data object NotConfigured : SocialSignInResult

    data class Failed(
        val cause: Throwable?,
    ) : SocialSignInResult
}
