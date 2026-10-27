package com.nyamnyam.core.auth

/**
 * 회원이 탈퇴할 때 이 폰에 남은 그 회원의 로컬 데이터를 지운다(REQ-MEMBER-10, S15P31E101-286 설계 결정 5).
 * 각 feature가 자기 데이터의 정리기를 `di/`에서 Hilt 다중 바인딩(`@IntoSet`)으로 등록하고, [AuthSession]이 탈퇴 정리 때 모두 부른다.
 * feature 사이에 의존을 만들지 않고 각자 자기 데이터만 지우기 위해서다.
 */
interface MemberLocalDataCleaner {
    /**
     * [memberId] 회원의 로컬 데이터를 지운다. 다른 회원의 데이터는 건드리지 않는다. 실패하면 예외를 던져도 된다.
     * 다른 정리기와 로그아웃은 그래도 계속된다
     */
    suspend fun clear(memberId: Long)
}
