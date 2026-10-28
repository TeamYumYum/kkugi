package com.nyamnyam.feature.member.data.model

/**
 * 프로필 그림(Q-MEMBER-14, 2026-10-28 다시 정함). 회원은 정해진 꾸기 그림 묶음에서만 고른다. 서버 계약의 `avatar` 값과 같다.
 * 서버가 이 목록에 없는 값을 보내면 응답을 읽지 못하므로, 그림을 늘릴 때는 앱이 먼저 새 값을 알아야 한다(S15P31E101-337 플랜 D8).
 */
enum class ProfileAvatar {
    /** 정면 그림. 고르지 않은 회원의 기본값이다 */
    FRONT,
    IDLE,
    SMILE,
    SPARK,
    WINK,
    WOW,
    CALM,
    CURIOUS,
}

/** 프로필 그림 변경 결과. 목록에서만 고르므로 입력 거절은 없다. */
sealed interface AvatarChangeResult {
    /**
     * 바꿨다
     *
     * @property profile 서버가 돌려준 프로필. 바뀐 그림이 들어 있다
     */
    data class Changed(
        val profile: MemberProfile,
    ) : AvatarChangeResult

    /** 토큰이 통하지 않는다. 다시 로그인한다 */
    data object LoginRequired : AvatarChangeResult

    /** 서버가 온보딩 전 회원으로 본다. 온보딩으로 간다 */
    data object OnboardingRequired : AvatarChangeResult

    /** 네트워크나 서버 문제로 바꾸지 못했다. 이전 그림을 그대로 둔다 */
    data object Failure : AvatarChangeResult
}
