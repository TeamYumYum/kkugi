package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseCoachingPlanResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseGrowthSummaryResponse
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
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.GrowthService
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

/**
 * 주간 목표 API 대역(S15P31E101-358). 응답 함수가 `suspend`라 응답을 붙잡아 두고 요청 순서 역전·요청 중 회원 전환을 만들 수 있다.
 * 응답은 계약 JSON을 [NetworkJson]으로 읽어 만든다(계약에 없는 값은 읽을 때 실패한다).
 */
class FakeWeeklyCoachingService : CoachingService {
    var get: suspend () -> Response<ApiResponseWeeklyWorkoutGoalResponse> = { goalResponse(UNSET_GOAL_JSON) }
    var put: suspend () -> Response<ApiResponseWeeklyWorkoutGoalResponse> = { error("put 응답 미설정") }
    val putBodies = mutableListOf<WeeklyWorkoutGoalPutRequest>()
    var history: suspend () -> Response<ApiResponseWeeklyWorkoutHistoryResponse> = { error("history 응답 미설정") }

    override suspend fun getWeeklyWorkoutGoal(): Response<ApiResponseWeeklyWorkoutGoalResponse> = get()

    override suspend fun putWeeklyWorkoutGoal(body: WeeklyWorkoutGoalPutRequest): Response<ApiResponseWeeklyWorkoutGoalResponse> {
        putBodies += body
        return put()
    }

    override suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse> = history()

    override suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse> = error("운동은 부르지 않는다")

    override suspend fun changeCoachingPlanTarget(body: TargetChangeRequest): Response<ApiResponseCoachingPlanResponse> =
        error("운동은 부르지 않는다")

    override suspend fun chooseCoachingPlanRecalc(body: RecalcChoiceRequest): Response<ApiResponseVoid> = error("운동은 부르지 않는다")

    override suspend fun dailySummary(date: String): Response<ApiResponseDailySummaryResponse> = error("운동은 부르지 않는다")

    override suspend fun getLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> = error("운동은 부르지 않는다")

    override suspend fun refreshLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> =
        error("운동은 부르지 않는다")

    override suspend fun putWeightRecord(
        recordedOn: String,
        body: WeightRecordPutRequest,
    ): Response<ApiResponseWeightRecordResponse> = error("운동은 부르지 않는다")

    /** AI 추천이 최근 체중을 읽는다(S15P31E101-575). 기본은 부르면 실패한다 */
    var latestWeight: suspend () -> Response<ApiResponseLatestWeightResponse> = { error("최근 체중 응답 미설정") }

    override suspend fun getLatestWeightRecord(): Response<ApiResponseLatestWeightResponse> = latestWeight()

    override suspend fun listWeightRecords(
        from: String,
        to: String,
    ): Response<ApiResponseWeightRecordListResponse> = error("운동은 부르지 않는다")

    companion object {
        const val UNSET_GOAL_JSON = """{"configured":false,"thisWeek":null,"nextWeek":null,"progress":null}"""

        /** 이번 주(2026-10-26) [thisWeek]회, 다음 주 [nextWeek]회, 인정 [counted]회 */
        fun goalJson(
            thisWeek: Int,
            nextWeek: Int,
            counted: Int = 0,
            firstWeek: Boolean = false,
        ) = """{"configured":true,"thisWeek":{"weekStartDate":"2026-10-26","targetCount":$thisWeek,"firstWeek":$firstWeek},""" +
            """"nextWeek":{"weekStartDate":"2026-11-02","targetCount":$nextWeek,"firstWeek":false},""" +
            """"progress":{"countedCount":$counted,"achieved":${counted >= thisWeek}}}"""

        fun historyResponse(data: String): Response<ApiResponseWeeklyWorkoutHistoryResponse> =
            Response.success(
                NetworkJson.decodeFromString<ApiResponseWeeklyWorkoutHistoryResponse>("""{"success":true,"data":$data,"error":null}"""),
            )

        fun goalResponse(data: String): Response<ApiResponseWeeklyWorkoutGoalResponse> =
            Response.success(
                NetworkJson.decodeFromString<ApiResponseWeeklyWorkoutGoalResponse>("""{"success":true,"data":$data,"error":null}"""),
            )

        fun goalError(
            status: Int,
            code: String,
        ): Response<ApiResponseWeeklyWorkoutGoalResponse> =
            Response.error(
                status,
                """{"success":false,"data":null,"error":{"code":"$code","message":"m"}}""".toResponseBody("application/json".toMediaType()),
            )
    }
}

/** `growth/me` 대역. [weeks]주와 마지막 판정 주를 돌려준다 */
class FakeWeeklyGrowthService(
    var weeks: Int = 3,
    var lastWeekStartDate: String? = "2026-10-19",
) : GrowthService {
    var before: suspend () -> Unit = {}
    var calls = 0

    override suspend fun me(): Response<ApiResponseGrowthSummaryResponse> {
        calls++
        before()
        val last = lastWeekStartDate?.let { "\"$it\"" } ?: "null"
        return Response.success(
            NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(
                """{"success":true,"data":{"started":true,"startedOn":"2026-09-28","today":"2026-10-21",""" +
                    """"diet":{"currentDays":0,"longestDays":0,"lastJudgedOn":null,"thisWeek":[]},""" +
                    """"workout":{"currentWeeks":$weeks,"longestWeeks":$weeks,"lastWeekStartDate":$last},""" +
                    """"badges":[],"path":{"from":null,"to":null,"days":[],"weeklyGoals":[]}},"error":null}""",
            ),
        )
    }
}
