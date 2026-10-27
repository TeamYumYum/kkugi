package com.nyamnyam.core.auth

/**
 * 이 폰에 로그인한 회원의 ID를 읽는다(Q-WORKOUT-27, S15P31E101-250). Workout이 로컬 운동 기록의 주인을 가를 때 쓴다.
 * 구현은 [AuthSession]이고 Hilt로 이 타입을 받는다. 테스트는 가짜 구현을 넣는다.
 */
interface CurrentMemberProvider {
    /** 로그인한 회원의 ID. 로그아웃·만료 상태이거나 로그인 상태를 정하지 못했으면 null이다. 저장소를 읽지 못하면 예외를 그대로 던진다 */
    suspend fun currentMemberId(): Long?
}
