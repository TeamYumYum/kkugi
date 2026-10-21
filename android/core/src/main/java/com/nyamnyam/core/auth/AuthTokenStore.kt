package com.nyamnyam.core.auth

/** 로그인으로 받은 토큰 한 쌍. 수명은 액세스 30분, 리프레시 14일이다(인증 설계 2장). */
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
)

/**
 * 로그인한 회원의 토큰 저장소. 기기에는 암호문으로만 남긴다(S15P31E101-150 설계 결정 4).
 * 읽기·저장·지우기는 한 번에 하나씩 하고, 암호화와 디스크 작업은 IO 스레드에서 한다.
 */
interface AuthTokenStore {
    /** 저장된 토큰을 읽어 메모리에 올린다. 없거나 복호화하지 못하면 지우고 null을 돌려준다(그때는 다시 로그인한다) */
    suspend fun read(): AuthTokens?

    suspend fun save(tokens: AuthTokens)

    suspend fun clear()

    /**
     * 저장된 리프레시 토큰이 [expectedRefreshToken]과 같을 때만 [tokens]로 바꾸고 참을 돌려준다. 비교와 저장은 한 번에 한다.
     * 재발급 결과를 저장할 때 쓴다(S15P31E101-134). 그 사이 로그아웃으로 지워졌거나 다른 토큰으로 바뀌었으면 저장하지 않고 거짓이다
     */
    suspend fun replaceIfRefreshMatches(
        expectedRefreshToken: String,
        tokens: AuthTokens,
    ): Boolean

    /**
     * 보호 API 요청에 실을 액세스 토큰. 메모리에 아직 없으면 한 번 디스크에서 읽는다. 앱이 시작 화면 없이 복원되어도(프로세스 재생성)
     * 첫 요청에 토큰이 실린다. 디스크를 읽을 수 있으므로 OkHttp 스레드에서만 부르고 메인 스레드에서 부르지 않는다
     */
    fun accessTokenForRequest(): String?
}
