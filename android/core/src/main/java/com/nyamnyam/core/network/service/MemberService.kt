package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseMemberProfileResponse
import com.nyamnyam.core.network.generated.model.OnboardingRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/**
 * 회원 API(contracts/openapi.json의 Member 태그). 요청·응답 타입은 생성 DTO다(ADR-09).
 * 프로필 수정은 S15P31E101-136이 이 인터페이스에 더한다.
 */
interface MemberService {
    /** 온보딩을 마친다. 이미 마친 회원이면 409 `MEMBER_ALREADY_ONBOARDED`다 */
    @POST("api/v1/members/me/onboarding")
    suspend fun completeOnboarding(
        @Body body: OnboardingRequest,
    ): Response<ApiResponseMemberProfileResponse>

    /** 내 프로필. 온보딩 전 회원이면 403 `MEMBER_NOT_ONBOARDED`다 */
    @GET("api/v1/members/me/profile")
    suspend fun getProfile(): Response<ApiResponseMemberProfileResponse>
}
