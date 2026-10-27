package com.nyamnyam.feature.growth.data

import com.nyamnyam.core.auth.CurrentMemberProvider

/** 로그인한 회원을 고정해 주는 대역. 기본값은 회원 1번이고, 로그아웃 상태를 보려면 null을 넣는다. */
class FakeCurrentMember(
    private val memberId: Long? = 1L,
) : CurrentMemberProvider {
    override suspend fun currentMemberId(): Long? = memberId
}
