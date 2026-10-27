package com.nyamnyam.feature.member.ui.withdrawal

/**
 * [WithdrawalScreen]이 그리는 불변 상태(S15P31E101-286 설계 결정 1·3).
 *
 * @property confirming 확인 대화상자가 열려 있다. 대화상자에서 "탈퇴하기"를 눌러야만 서버를 부른다
 * @property isWithdrawing 서버에 탈퇴를 보내는 중. 그동안 다시 누를 수 없다
 * @property failed 서버에 닿지 못했거나 서버 오류다. 이 폰에서는 아무것도 지우지 않았으므로 다시 시도할 수 있다
 * @property finished 탈퇴했거나 이미 로그아웃됐다. 화면을 옮기지 않는다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다
 */
data class WithdrawalUiState(
    val confirming: Boolean = false,
    val isWithdrawing: Boolean = false,
    val failed: Boolean = false,
    val finished: Boolean = false,
)
