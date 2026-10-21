package com.nyamnyam.feature.member.ui.memberhome

/**
 * [MemberHomeScreen]이 그리는 불변 상태.
 *
 * @property isLoggingOut 로그아웃 중. 그동안 로그아웃 버튼을 다시 누를 수 없다
 * @property loggedOut 로그아웃을 마쳤다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다
 */
data class MemberHomeUiState(
    val isLoading: Boolean = false,
    val isLoggingOut: Boolean = false,
    val loggedOut: Boolean = false,
)
