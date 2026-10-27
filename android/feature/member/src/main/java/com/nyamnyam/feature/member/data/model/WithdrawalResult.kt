package com.nyamnyam.feature.member.data.model

/** 탈퇴 결과(REQ-MEMBER-10, S15P31E101-286 설계 결정 3). */
sealed interface WithdrawalResult {
    /** 서버가 탈퇴를 받았고 이 폰의 토큰과 로컬 데이터를 지웠다. 로그인 상태가 탈퇴로 바뀌어 :app이 로그인 화면으로 보낸다 */
    data object Withdrawn : WithdrawalResult

    /** 토큰이 통하지 않아 이미 로그아웃됐다. :app이 로그인 화면으로 보낸다 */
    data object LoginRequired : WithdrawalResult

    /** 서버에 닿지 못했거나 서버 오류다. 이 폰에서는 아무것도 지우지 않았으므로 다시 시도할 수 있다 */
    data object Failure : WithdrawalResult
}
