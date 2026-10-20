package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemberSessionStore

/** Repository 테스트용 토큰 저장소 대역. 메모리에만 둔다. [unreadable]이면 복호화에 실패한 것처럼 null을 돌려준다 */
class FakeAuthTokenStore(
    var tokens: AuthTokens? = null,
    var unreadable: Boolean = false,
    var failSave: Boolean = false,
) : AuthTokenStore {
    override suspend fun read(): AuthTokens? = if (unreadable) null else tokens

    override suspend fun save(tokens: AuthTokens) {
        check(!failSave) { "Keystore 오류" }
        this.tokens = tokens
    }

    override suspend fun clear() {
        tokens = null
    }

    override fun accessTokenForRequest(): String? = tokens?.accessToken
}

/** Repository 테스트용 세션 저장소 대역. [failUpdate]면 파일 오류처럼 저장에 실패한다 */
class FakeMemberSessionStore(
    var session: MemberSession = MemberSession(),
    var failUpdate: Boolean = false,
) : MemberSessionStore {
    override suspend fun read(): MemberSession = session

    override suspend fun update(transform: (MemberSession) -> MemberSession) {
        check(!failUpdate) { "파일 오류" }
        session = transform(session)
    }
}
