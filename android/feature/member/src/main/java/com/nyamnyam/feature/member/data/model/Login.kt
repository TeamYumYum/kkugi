package com.nyamnyam.feature.member.data.model

/**
 * 소셜 로그인 제공자(REQ-MEMBER-01·02).
 *
 * @property path 로그인 경로 `/api/v1/auth/login/{provider}`의 값(docs/design/auth.md 4장)
 */
enum class SocialProvider(
    val path: String,
) {
    KAKAO("kakao"),
    GOOGLE("google"),
    ;

    companion object {
        fun fromPath(path: String?): SocialProvider? = entries.firstOrNull { it.path == path }
    }
}

/** 서버 로그인 결과. */
sealed interface LoginResult {
    /** 로그인했다. [onboarded]가 거짓이면 처음 가입했거나 온보딩을 마치지 않은 회원이다(REQ-MEMBER-01·07) */
    data class Success(
        val onboarded: Boolean,
    ) : LoginResult

    data class Failure(
        val reason: LoginFailure,
    ) : LoginResult
}

/** 로그인하지 못한 이유. 화면은 이 값으로 안내를 고른다. */
enum class LoginFailure {
    /** 서버가 소셜 토큰을 받아들이지 않았다(`AUTH_SOCIAL_TOKEN_INVALID`) */
    INVALID_SOCIAL_TOKEN,

    /** 서버에 닿지 못했다 */
    NETWORK,

    /** 심사용 테스트 계정의 아이디나 비밀번호가 틀렸다(`AUTH_REVIEW_LOGIN_INVALID`, S15P31E101-312) */
    INVALID_REVIEW_CREDENTIALS,

    /** 이 서버에는 심사용 테스트 계정 로그인이 꺼져 있다(`NOT_FOUND`) */
    REVIEW_LOGIN_UNAVAILABLE,

    UNKNOWN,
}

/** 앱을 켰을 때 처음 보여 줄 화면. */
enum class StartDestination {
    LOGIN,

    /** 로그인했지만 온보딩을 마치지 않았다. 홈 대신 온보딩을 보여 준다(REQ-MEMBER-07) */
    ONBOARDING,
    HOME,
}
