package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseMemberNotificationPageResponse
import com.nyamnyam.core.network.generated.model.ApiResponseUnreadNotificationCountResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 알림함 서버 API(`contracts/openapi.json`의 Member 태그, S15P31E101-603). 서버가 보낸 알림을 남겨 두고 폰은 읽고 읽음으로만 한다.
 * [MemberService]와 나눈 것은 그 인터페이스를 흉내 내는 다른 기능의 테스트 구현을 건드리지 않기 위해서다.
 * 공통 오류: MEMBER_NOT_ONBOARDED 403, UNAUTHORIZED 401, MEMBER_WITHDRAWN 401
 */
interface MemberNotificationService {
    /** 보낸 시각 최신순 목록. 오류: INVALID_INPUT 400(page 0-10000 밖, size 1-100 밖) */
    @GET("api/v1/members/me/notifications")
    suspend fun getNotifications(
        @Query("page") page: Int,
        @Query("size") size: Int,
    ): Response<ApiResponseMemberNotificationPageResponse>

    /** 안 읽은 알림 수. 홈 종 아이콘의 점에 쓴다 */
    @GET("api/v1/members/me/notifications/unread-count")
    suspend fun getUnreadCount(): Response<ApiResponseUnreadNotificationCountResponse>

    /** 그 알림을 읽음으로 한다. 이미 읽었으면 그대로 성공한다. 오류: NOT_FOUND 404(없거나 다른 회원의 알림) */
    @POST("api/v1/members/me/notifications/{notificationId}/read")
    suspend fun markRead(
        @Path("notificationId") notificationId: Long,
    ): Response<ApiResponseVoid>
}
