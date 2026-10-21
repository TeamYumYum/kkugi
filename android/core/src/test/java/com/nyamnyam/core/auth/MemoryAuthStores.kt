package com.nyamnyam.core.auth

/** 인증기·로그인 상태 테스트용 토큰 저장소. 메모리에만 두고, OkHttp 스레드에서도 불리므로 잠금으로 한 번에 하나씩 바꾼다 */
class MemoryAuthTokenStore(
    tokens: AuthTokens? = null,
) : AuthTokenStore {
    @Volatile
    var tokens: AuthTokens? = tokens
        private set

    override suspend fun read(): AuthTokens? = tokens

    override suspend fun save(tokens: AuthTokens) {
        synchronized(this) { this.tokens = tokens }
    }

    override suspend fun clear() {
        synchronized(this) { tokens = null }
    }

    override suspend fun replaceIfRefreshMatches(
        expectedRefreshToken: String,
        tokens: AuthTokens,
    ): Boolean =
        synchronized(this) {
            if (this.tokens?.refreshToken != expectedRefreshToken) return false
            this.tokens = tokens
            true
        }

    override fun accessTokenForRequest(): String? = tokens?.accessToken
}

/** 로그인 상태 테스트용 세션 저장소. 메모리에만 둔다 */
class MemoryMemberSessionStore(
    @Volatile var session: MemberSession = MemberSession(),
) : MemberSessionStore {
    override suspend fun read(): MemberSession = session

    override suspend fun update(transform: (MemberSession) -> MemberSession) {
        synchronized(this) { session = transform(session) }
    }
}
