package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseCoachingPlanResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLatestWeightResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordResponse
import com.nyamnyam.core.network.generated.model.WeightRecordPutRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Coaching 서버 API(`contracts/openapi.json`의 Coaching 태그). 만들고 부르는 방법은 android/README.md "서버 호출"을 따른다. */
interface CoachingService {
    /**
     * 지금 코칭 계획(목표 칼로리·탄단지 비율·시작일·재계산 대기). 계획이 아직 없으면 서버가 지금 프로필로 만들어 돌려준다.
     * 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/coaching-plan/me")
    suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse>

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

    /**
     * 그날 체중을 기록한다. 없으면 만들고(201) 있으면 바꾼다(200). 날짜는 한국 시간 `yyyy-MM-dd`다.
     * 오류: WEIGHT_OUT_OF_RANGE 400(20~300kg 밖), WEIGHT_DATE_IN_FUTURE 400, INVALID_INPUT 400, UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @PUT("api/v1/weight-records/{recordedOn}")
    suspend fun putWeightRecord(
        @Path("recordedOn") recordedOn: String,
        @Body body: WeightRecordPutRequest,
    ): Response<ApiResponseWeightRecordResponse>

    /**
     * 현재 몸무게. 가장 최근 날짜의 체중 기록이고, 기록이 없으면 온보딩 시작 체중과 `recordedOn=null`이다(S15P31E101-230).
     * 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/weight-records/latest")
    suspend fun getLatestWeightRecord(): Response<ApiResponseLatestWeightResponse>

    /** 기간 안의 내 체중 기록을 날짜 오름차순으로. `from`·`to` 모두 `yyyy-MM-dd`이고 기간은 366일까지다. 오류: INVALID_INPUT 400, 401, 403 */
    @GET("api/v1/weight-records")
    suspend fun listWeightRecords(
        @Query("from") from: String,
        @Query("to") to: String,
    ): Response<ApiResponseWeightRecordListResponse>
}
