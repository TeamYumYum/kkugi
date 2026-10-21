package com.nyamnyam.core.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * 보호 API 요청에 `Authorization: Bearer <access token>`을 붙인다(인증 설계 3장, 5.2).
 * 우리 서버([apiHost]) 요청에만 붙이고, 토큰을 얻는 공개 경로(로그인, 재발급)에는 붙이지 않는다(인증 설계 4장).
 * 토큰이 없으면 헤더 없이 보낸다. 401 재발급은 [TokenAuthenticator]가 맡는다(S15P31E101-134).
 *
 * @param apiHost 서버 주소의 호스트. 같은 클라이언트로 다른 호스트를 부르더라도 토큰이 새지 않게 한다
 * @param accessToken 실을 액세스 토큰. OkHttp 스레드에서 불린다
 */
class BearerInterceptor(
    private val apiHost: String,
    private val accessToken: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host != apiHost || isPublicPath(request.url.encodedPath)) return chain.proceed(request)
        val token = accessToken() ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header(AUTHORIZATION, "Bearer $token").build())
    }

    companion object {
        const val AUTHORIZATION = "Authorization"
        private const val LOGIN_PATH = "/api/v1/auth/login/"
        private const val REFRESH_PATH = "/api/v1/auth/refresh"

        /** 토큰을 얻는 공개 경로(로그인, 재발급). 헤더를 싣지 않고, [TokenAuthenticator]도 재발급하지 않는다 */
        internal fun isPublicPath(path: String): Boolean = path.startsWith(LOGIN_PATH) || path == REFRESH_PATH
    }
}
