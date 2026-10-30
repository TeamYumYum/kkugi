package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseMemberProfileResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.MemberDeviceRequest
import com.nyamnyam.core.network.generated.model.OnboardingRequest
import com.nyamnyam.core.network.generated.model.ProfileAvatarRequest
import com.nyamnyam.core.network.generated.model.ProfileUpdateRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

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
     * 몸무게는 받지 않는다. 시작 체중은 그대로이고 현재 몸무게는 체중 기록으로 바꾼다(S15P31E101-237)
     */
    @PUT("api/v1/members/me/profile")
    suspend fun updateProfile(
        @Body body: ProfileUpdateRequest,
    ): Response<ApiResponseMemberProfileResponse>

    /** 프로필 그림만 바꾸고 바뀐 프로필을 돌려준다(S15P31E101-336). 온보딩 전 회원이면 403 `MEMBER_NOT_ONBOARDED`다 */
    @PUT("api/v1/members/me/profile/avatar")
    suspend fun changeAvatar(
        @Body body: ProfileAvatarRequest,
    ): Response<ApiResponseMemberProfileResponse>

    /**
     * 탈퇴한다(REQ-MEMBER-10, 계약 operationId `withdraw`). 성공은 200 `data: null`이고, 이미 탈퇴했어도 200이다.
     * 온보딩 전 회원도 부를 수 있다. 토큰이 없거나 틀리면 401이다
     */
    @DELETE("api/v1/members/me")
    suspend fun withdraw(): Response<ApiResponseVoid>

    /**
     * 이 폰을 알림을 받을 기기로 등록한다(REQ-MEMBER-12, 계약 operationId `register`). 같은 요청을 다시 보내도 결과가 같다.
     * 온보딩 전 회원이면 403 `MEMBER_NOT_ONBOARDED`, 탈퇴 회원이면 401 `MEMBER_WITHDRAWN`이다
     */
    @PUT("api/v1/members/me/devices/{installId}")
    suspend fun registerDevice(
        @Path("installId") installId: String,
        @Body body: MemberDeviceRequest,
    ): Response<ApiResponseVoid>

    /** 이 폰을 알림 기기에서 뺀다(계약 operationId `unregister`). 없거나 다른 회원의 기기여도 200이다 */
    @DELETE("api/v1/members/me/devices/{installId}")
    suspend fun unregisterDevice(
        @Path("installId") installId: String,
    ): Response<ApiResponseVoid>
}
