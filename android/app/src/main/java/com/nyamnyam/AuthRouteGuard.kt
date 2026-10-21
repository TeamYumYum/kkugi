package com.nyamnyam

import com.nyamnyam.core.auth.AuthState

/**
 * 로그인하지 않은 회원을 보호 화면에서 로그인으로 보내는 내비게이션 판단(REQ-NF-02, S15P31E101-134 설계 결정 7).
 * 로그아웃, 재발급 실패, 프로세스 재생성 뒤 토큰이 없는 경우가 모두 같은 판단을 거친다. [NyamNavHost]가 이 결과로 백스택을 지우고 로그인으로 간다.
 */
internal object AuthRouteGuard {
    /** 로그인하지 않아도 머무는 경로. 시작은 스스로 로그인 화면을 고르고, 로그인은 목적지다 */
    private val OPEN_ROUTES = setOf("start", "login")

    /** 로그아웃 상태이고 [route]가 보호 화면이면 참이다. 아직 토큰을 읽지 않았거나(확인 전) 경로가 정해지지 않았으면 옮기지 않는다 */
    fun redirectsToLogin(
        state: AuthState,
        route: String?,
    ): Boolean = state is AuthState.SignedOut && route != null && route !in OPEN_ROUTES
}
