package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseLoginResponse
import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * 인증 API(docs/design/auth.md 5장). 요청·응답 타입은 contracts/openapi.json에서 생성한 DTO다(ADR-09).
 * 재발급과 로그아웃은 S15P31E101-134가 이 인터페이스에 더한다.
 */
interface AuthService {
    /** 카카오는 SDK의 액세스 토큰, 구글은 ID 토큰을 보낸다. 응답에 토큰 한 쌍과 온보딩 여부가 온다 */
    @POST("api/v1/auth/login/{provider}")
    suspend fun login(
        @Path("provider") provider: String,
        @Body body: SocialLoginRequest,
    ): Response<ApiResponseLoginResponse>
}
