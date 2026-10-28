package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseLoginResponse
import com.nyamnyam.core.network.generated.model.ApiResponseTokenResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.RefreshTokenRequest
import com.nyamnyam.core.network.generated.model.ReviewLoginRequest
import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * 인증 API(docs/design/auth.md 5장). 요청·응답 타입은 contracts/openapi.json에서 생성한 DTO다(ADR-09).
 * 재발급은 401 인증기([com.nyamnyam.core.network.TokenAuthenticator])만 부른다(S15P31E101-134).
 */
interface AuthService {
    /** 카카오는 SDK의 액세스 토큰, 구글은 ID 토큰을 보낸다. 응답에 토큰 한 쌍과 온보딩 여부가 온다 */
    @POST("api/v1/auth/login/{provider}")
    suspend fun login(
        @Path("provider") provider: String,
        @Body body: SocialLoginRequest,
    ): Response<ApiResponseLoginResponse>

    /**
     * Play 심사용 테스트 계정으로 로그인한다(인증 설계 5.7, S15P31E101-312). 응답은 소셜 로그인과 같다.
     * 오류: `AUTH_REVIEW_LOGIN_INVALID` 401(아이디나 비밀번호가 틀림), `NOT_FOUND` 404(서버에 심사용 로그인이 꺼짐), `INVALID_INPUT` 400
     */
    @POST("api/v1/auth/login/review")
    suspend fun loginWithReviewAccount(
        @Body body: ReviewLoginRequest,
    ): Response<ApiResponseLoginResponse>

    /**
     * 리프레시 토큰으로 새 토큰 한 쌍을 받는다. 이전 리프레시 토큰은 폐기된다(인증 설계 5.3).
     * 오류: `AUTH_REFRESH_INVALID` 401(만료·회전됨·로그아웃됨), `INVALID_INPUT` 400
     */
    @POST("api/v1/auth/refresh")
    suspend fun refresh(
        @Body body: RefreshTokenRequest,
    ): Response<ApiResponseTokenResponse>

    /** 회원의 리프레시 토큰을 모두 폐기한다. 액세스 토큰이 필요하며, 다시 불러도 200이다(인증 설계 5.4). 오류: `UNAUTHORIZED` 401 */
    @POST("api/v1/auth/logout")
    suspend fun logout(): Response<ApiResponseVoid>
}
