package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.AiRoutineRecommendationRequest
import com.nyamnyam.core.network.generated.model.ApiResponseAiRoutineRecommendationResponse
import com.nyamnyam.core.network.generated.model.ApiResponseAiRoutineRecommendationUsageResponse
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineListResponse
import com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest
import com.nyamnyam.core.network.service.AiRoutineRecommendationService
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

/**
 * AI 추천 API 대역(S15P31E101-575). 응답은 계약 JSON을 [NetworkJson]으로 읽어 만든다(계약에 없는 값은 읽을 때 실패한다).
 * 보낸 요청 본문을 기록한다.
 */
class FakeAiRoutineRecommendationService : AiRoutineRecommendationService {
    var usage: suspend () -> Response<ApiResponseAiRoutineRecommendationUsageResponse> = { usageResponse(4) }
    var recommend: suspend () -> Response<ApiResponseAiRoutineRecommendationResponse> = { error("recommend 응답 미설정") }
    var get: suspend (Long) -> Response<ApiResponseAiRoutineRecommendationResponse> = { error("get 응답 미설정") }
    var save: suspend () -> Response<ApiResponseRoutineListResponse> = { FakeRoutineWorkoutService.routineList(emptyList()) }

    val recommendBodies = mutableListOf<AiRoutineRecommendationRequest>()
    val getIds = mutableListOf<Long>()
    var usageCalls = 0

    override suspend fun getUsage(): Response<ApiResponseAiRoutineRecommendationUsageResponse> {
        usageCalls++
        return usage()
    }

    override suspend fun recommend(body: AiRoutineRecommendationRequest): Response<ApiResponseAiRoutineRecommendationResponse> {
        recommendBodies += body
        return recommend()
    }

    override suspend fun getRecommendation(recommendationId: Long): Response<ApiResponseAiRoutineRecommendationResponse> {
        getIds += recommendationId
        return get(recommendationId)
    }

    override suspend fun saveRoutines(
        recommendationId: Long,
        body: RoutineRecommendationSaveRequest,
    ): Response<ApiResponseRoutineListResponse> = save()

    companion object {
        fun recommendationResponse(
            id: Long,
            comment: String? = "무릎 부담을 줄였어요.",
            medical: Boolean = false,
        ): Response<ApiResponseAiRoutineRecommendationResponse> {
            val commentJson = comment?.let { "\"$it\"" } ?: "null"
            val data =
                """{"recommendationId":$id,"needsMedicalNotice":$medical,"comment":$commentJson,"remainingCount":3,""" +
                    """"routines":[{"key":"AI_1","name":"가벼운 상체","timesPerWeek":2,"exercises":[""" +
                    """{"slot":1,"exerciseId":42,"nameKo":"바벨 벤치프레스","bodyPart":"CHEST","recordType":"WEIGHT_REPS"}]}]}"""
            return Response.success(
                NetworkJson.decodeFromString<ApiResponseAiRoutineRecommendationResponse>("""{"success":true,"data":$data,"error":null}"""),
            )
        }

        /** [createdAt]은 이번 주에 받은 추천의 받은 시각(+09:00) */
        fun usageResponse(
            remaining: Int,
            vararg createdAt: Pair<Long, String>,
        ): Response<ApiResponseAiRoutineRecommendationUsageResponse> {
            val items = createdAt.joinToString(",") { (id, at) -> """{"recommendationId":$id,"createdAt":"$at"}""" }
            val data =
                """{"usedCount":${5 - remaining},"remainingCount":$remaining,""" +
                    """"resetsAt":"2026-11-16T00:00:00+09:00","recommendations":[$items]}"""
            return Response.success(
                NetworkJson.decodeFromString<ApiResponseAiRoutineRecommendationUsageResponse>(
                    """{"success":true,"data":$data,"error":null}""",
                ),
            )
        }

        fun <T> errorResponse(
            status: Int,
            code: String,
        ): Response<T> =
            Response.error(
                status,
                """{"success":false,"data":null,"error":{"code":"$code","message":"m"}}""".toResponseBody("application/json".toMediaType()),
            )

        /** nginx가 돌려주는 HTML 504처럼 오류 본문을 읽을 수 없는 응답 */
        fun <T> htmlResponse(status: Int): Response<T> =
            Response.error(status, "<html><body>504 Gateway Time-out</body></html>".toResponseBody("text/html".toMediaType()))
    }
}
