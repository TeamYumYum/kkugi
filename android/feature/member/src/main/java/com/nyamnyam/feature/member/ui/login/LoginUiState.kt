package com.nyamnyam.feature.member.ui.login

import com.nyamnyam.feature.member.data.model.SocialProvider

/**
 * [LoginScreen]이 그리는 상태.
 *
 * @property recentProvider 마지막으로 로그인한 제공자. 그 버튼에 "최근 로그인"을 붙인다
 * @property signingIn 로그인 중인 제공자. 그동안 두 버튼을 모두 막는다
 * @property reviewSigningIn 심사용 테스트 계정으로 로그인 중이다. 그동안 모든 로그인 버튼을 막는다(S15P31E101-312)
 */
data class LoginUiState(
    val recentProvider: SocialProvider? = null,
    val signingIn: SocialProvider? = null,
    val reviewSigningIn: Boolean = false,
) {
    val isBusy: Boolean get() = signingIn != null || reviewSigningIn
}

/** 화면이 한 번만 처리하는 일. */
sealed interface LoginEvent {
    /** 로그인했다. [onboarded]가 거짓이면 온보딩으로, 참이면 홈으로 간다(REQ-MEMBER-01·07) */
    data class LoggedIn(
        val onboarded: Boolean,
    ) : LoginEvent

    data class ShowMessage(
        val message: LoginMessage,
    ) : LoginEvent
}

/** 로그인하지 못했을 때 보여 줄 안내. */
enum class LoginMessage {
    /** 소셜 SDK나 서버가 로그인을 받아들이지 않았다 */
    RETRY,

    /** 서버에 닿지 못했다 */
    NETWORK,

    /** 이 빌드에 로그인 키가 없다. debug에서만 생긴다 */
    NOT_CONFIGURED,

    /** 재발급이 거절돼 로그아웃됐다. 로그인 화면에 들어올 때 한 번 보인다(Q-MEMBER-03, S15P31E101-134) */
    EXPIRED,

    /** 심사용 테스트 계정의 아이디나 비밀번호가 틀렸다(S15P31E101-312) */
    REVIEW_INVALID,

    /** 서버에 심사용 테스트 계정 로그인이 꺼져 있다 */
    REVIEW_UNAVAILABLE,

    /** 탈퇴로 로그아웃됐다. 이 폰에서 탈퇴했거나 다른 기기에서 탈퇴했다. 로그인 화면에 들어올 때 한 번 보인다(S15P31E101-286 설계 결정 8) */
    WITHDRAWN,
}
