package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/** Coaching 서버 API(`contracts/openapi.json`의 Coaching 태그). 만들고 부르는 방법은 android/README.md "서버 호출"을 따른다. */
interface CoachingService {
    /**
     * 그날 목표·섭취·남은 칼로리. 목표가 아직 없으면 오류 대신 `goalReady=false`다.
     * 오류: INVALID_INPUT 400(오늘보다 뒤 날짜 등), UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     *
     * @param date 한국 시간 날짜(`yyyy-MM-dd`)
     */
    @GET("api/v1/daily-summaries/{date}")
    suspend fun dailySummary(
        @Path("date") date: String,
    ): Response<ApiResponseDailySummaryResponse>
}
