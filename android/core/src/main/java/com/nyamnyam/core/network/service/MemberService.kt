package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseMemberProfileResponse
import com.nyamnyam.core.network.generated.model.OnboardingRequest
import com.nyamnyam.core.network.generated.model.ProfileUpdateRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

/**
 * 회원 API(contracts/openapi.json의 Member 태그). 요청·응답 타입은 생성 DTO다(ADR-09).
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

    /**
     * 프로필을 통째로 바꾸고 바뀐 프로필을 돌려준다. 입력 규칙 위반은 400 `MEMBER_*`, 온보딩 전 회원이면 403 `MEMBER_NOT_ONBOARDED`다.
     * 몸무게를 바꿔도 체중 기록은 생기지 않는다(REQ-MEMBER-08)
     */
    @PUT("api/v1/members/me/profile")
    suspend fun updateProfile(
        @Body body: ProfileUpdateRequest,
    ): Response<ApiResponseMemberProfileResponse>
}
