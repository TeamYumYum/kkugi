package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseCoachingPlanResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLastMealRecommendationResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLatestWeightResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutGoalResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutHistoryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordResponse
import com.nyamnyam.core.network.generated.model.RecalcChoiceRequest
import com.nyamnyam.core.network.generated.model.TargetChangeRequest
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalPutRequest
import com.nyamnyam.core.network.generated.model.WeightRecordPutRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Coaching 서버 API(`contracts/openapi.json`의 Coaching 태그). 만들고 부르는 방법은 android/README.md "서버 호출"을 따른다. */
interface CoachingService {
    @GET("api/v1/last-meal-recommendations/{date}")
    suspend fun getLastMealRecommendation(
        @Path("date") date: String,
    ): Response<ApiResponseLastMealRecommendationResponse>

    /**
     * 마지막 끼니 다시 추천을 요청한다. 서버는 `202 Accepted`로 받고 본문은 조회와 같은 모양의 접수 직후 상태다.
     * 정상 접수는 `refreshing=true`이고, 실행기가 거절하면 `refreshing=false`, `lastRefreshResult=AI_FAILED`다.
     * 결과는 조회([getLastMealRecommendation])로 확인한다(docs/design/last-meal-recommendation.md 2.1).
     * 오류: INVALID_INPUT 400(미래 날짜), UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403,
     * LAST_MEAL_REFRESH_IN_PROGRESS 409(진행 중), LAST_MEAL_REFRESH_UNAVAILABLE 409(지난 날짜·추천 없음·숨김·횟수 소진·목표 채움·상한 초과)
     *
     * @param date 한국 시간 날짜(`yyyy-MM-dd`)
     */
    @POST("api/v1/last-meal-recommendations/{date}/refresh")
    suspend fun refreshLastMealRecommendation(
        @Path("date") date: String,
    ): Response<ApiResponseLastMealRecommendationResponse>

    /**
     * 지금 코칭 계획(목표 칼로리·탄단지 비율·시작일·재계산 대기). 계획이 아직 없으면 서버가 지금 프로필로 만들어 돌려준다.
     * 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/coaching-plan/me")
    suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse>

    /**
     * 목표 칼로리를 직접 고친다. 값은 계획 조회의 `manualRange` 안이어야 하고, 새 값은 내일 하루 목표부터 적용된다(S15P31E101-499).
     * 오류: COACHING_TARGET_OUT_OF_RANGE 400, INVALID_INPUT 400, UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @PUT("api/v1/coaching-plan/me/target")
    suspend fun changeCoachingPlanTarget(
        @Body body: TargetChangeRequest,
    ): Response<ApiResponseCoachingPlanResponse>

    /**
     * 재계산 안내에서 고른 결과. `recalculate=true`면 주간 재조정과 같은 방법으로 다시 계산해 오늘부터 적용한다(S15P31E101-499).
     * 오류: COACHING_RECALC_UNAVAILABLE 503(목표 그대로, 다시 보내면 된다), CONFLICT 409(계산 중 계획이 바뀜), INVALID_INPUT 400, 401, 403
     */
    @POST("api/v1/coaching-plan/me/recalc-choice")
    suspend fun chooseCoachingPlanRecalc(
        @Body body: RecalcChoiceRequest,
    ): Response<ApiResponseVoid>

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

    /** 이번 주와 다음 주의 주간 운동 목표와 이번 주 진행. 정한 적이 없으면 `configured=false`다. 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403 */
    @GET("api/v1/weekly-workout-goal/me")
    suspend fun getWeeklyWorkoutGoal(): Response<ApiResponseWeeklyWorkoutGoalResponse>

    /**
     * 주간 운동 목표를 정하거나 바꾼다. 처음이면 이번 주는 1회(첫 주), 그 뒤 변경은 다음 주부터 적용된다(REQ-COACH-16).
     * 오류: WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE 400, INVALID_INPUT 400, UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @PUT("api/v1/weekly-workout-goal/me")
    suspend fun putWeeklyWorkoutGoal(
        @Body body: WeeklyWorkoutGoalPutRequest,
    ): Response<ApiResponseWeeklyWorkoutGoalResponse>

    /**
     * 확정된 주간 운동 목표 판정의 이력과 목표를 채운 날짜. 최근 6주까지다. 아직 판정하지 않은 주의 `achieved`는 null이다.
     * 목표 조회와 따로 두어 이력 원천이 실패해도 목표 조회가 함께 실패하지 않는다(S15P31E101-299 리뷰 H1).
     * 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/weekly-workout-goal/me/history")
    suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse>
}
