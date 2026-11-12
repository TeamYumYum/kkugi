package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.AiRoutineRecommendationRequest
import com.nyamnyam.core.network.generated.model.ApiResponseAiRoutineRecommendationResponse
import com.nyamnyam.core.network.generated.model.ApiResponseAiRoutineRecommendationUsageResponse
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineListResponse
import com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * AI 루틴 추천 API(`contracts/openapi.json`의 `routine-recommendations/ai`, REQ-WORKOUT-01·D54, S15P31E101-573).
 * [recommend]만 읽기 대기를 70초로 늘린다(서버 AI 대기 55초 < nginx 60초 < 앱 70초). 만드는 쪽이 클라이언트를 맞춘다.
 */
interface AiRoutineRecommendationService {
    /** 이번 주 사용 현황과 이번 주에 받은 추천 목록. 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403 */
    @GET("api/v1/routine-recommendations/ai")
    suspend fun getUsage(): Response<ApiResponseAiRoutineRecommendationUsageResponse>

    /**
     * 설문으로 추천을 받는다. 멱등이 아니라 자동 재시도하지 않는다(API 규약 7장).
     * 오류: INVALID_INPUT 400, MEMBER_NOT_ONBOARDED 403, WORKOUT_AI_RECOMMENDATION_IN_PROGRESS 409,
     * WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED 429, WORKOUT_AI_RECOMMENDATION_UNAVAILABLE 503(횟수를 세지 않는다)
     */
    @POST("api/v1/routine-recommendations/ai")
    suspend fun recommend(
        @Body body: AiRoutineRecommendationRequest,
    ): Response<ApiResponseAiRoutineRecommendationResponse>

    /** 받은 추천을 다시 본다. comment는 null이다. 오류: WORKOUT_AI_RECOMMENDATION_NOT_FOUND 404 */
    @GET("api/v1/routine-recommendations/ai/{recommendationId}")
    suspend fun getRecommendation(
        @Path("recommendationId") recommendationId: Long,
    ): Response<ApiResponseAiRoutineRecommendationResponse>

    /**
     * 고른 루틴을 새 루틴으로 저장한다. 자동 재시도하지 않는다.
     * 오류: WORKOUT_ROUTINE_INVALID·WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE 400, WORKOUT_AI_RECOMMENDATION_NOT_FOUND 404
     */
    @POST("api/v1/routine-recommendations/ai/{recommendationId}/routines")
    suspend fun saveRoutines(
        @Path("recommendationId") recommendationId: Long,
        @Body body: RoutineRecommendationSaveRequest,
    ): Response<ApiResponseRoutineListResponse>
}
