package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.NetworkJson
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
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.feature.coaching.data.model.HoldReason
import com.nyamnyam.feature.coaching.data.model.RecalcResult
import com.nyamnyam.feature.coaching.data.model.TargetBasis
import com.nyamnyam.feature.coaching.data.model.TargetCalorie
import com.nyamnyam.feature.coaching.data.model.TargetCalorieLoad
import com.nyamnyam.feature.coaching.data.model.TargetChangeResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

/** 플랜 S15P31E101-500 T7·T8. 계약 JSON을 화면 모델로 바꾸고, 서버 오류 코드를 결과 타입으로 바꾼다. */
class DefaultTargetCalorieRepositoryTest {
    @Test
    fun mapsPlanBasis() =
        runTest {
            val repository = DefaultTargetCalorieRepository(FakeService(plan = { ok(PLAN_JSON) }))

            val loaded = repository.load()

            assertEquals(
                TargetCalorieLoad.Loaded(
                    TargetCalorie(
                        targetKcal = 1700,
                        recommendedKcal = 1600,
                        manualTarget = true,
                        range = 1280..1920,
                        basis =
                            TargetBasis(
                                avgIntakeKcal = 1950,
                                loggedDays = 12,
                                weighIns = 7,
                                weightKgPerWeek = -0.14,
                                estimatedTdeeKcal = 2081,
                                holdReason = HoldReason.NOT_ENOUGH_RECORDS,
                                goalCheckNeeded = false,
                            ),
                    ),
                ),
                loaded,
            )
        }

    @Test
    fun oldServerPlanMapsTargetOnly() =
        runTest {
            val repository = DefaultTargetCalorieRepository(FakeService(plan = { ok(OLD_PLAN_JSON) }))

            assertEquals(
                TargetCalorieLoad.Loaded(TargetCalorie(1498, null, false, null, null)),
                repository.load(),
            )
        }

    @Test
    fun mapsErrorCodes() =
        runTest {
            val service =
                FakeService(
                    target = { error(400, "COACHING_TARGET_OUT_OF_RANGE") },
                    recalc = { error(503, "COACHING_RECALC_UNAVAILABLE") },
                )
            val repository = DefaultTargetCalorieRepository(service)

            assertEquals(TargetChangeResult.OutOfRange, repository.changeTarget(900))
            assertEquals(900, service.lastTarget?.targetKcal)
            assertEquals(RecalcResult.Unavailable, repository.recalculate())
            assertEquals(true, service.lastRecalc?.recalculate)

            val conflict = DefaultTargetCalorieRepository(FakeService(recalc = { error(409, "CONFLICT") }))
            assertEquals(RecalcResult.Conflict, conflict.recalculate())

            val unauthorized = DefaultTargetCalorieRepository(FakeService(plan = { error(401, "UNAUTHORIZED") }))
            assertEquals(TargetCalorieLoad.LoginRequired, unauthorized.load())
        }

    @Test
    fun savedTargetIsMapped() =
        runTest {
            val repository = DefaultTargetCalorieRepository(FakeService(target = { ok(PLAN_JSON) }))

            val saved = repository.changeTarget(1700) as TargetChangeResult.Saved

            assertEquals(1700, saved.target.targetKcal)
        }

    // S15P31E101-577 T6. 재계산 대기를 읽고, 그대로 두기는 recalculate=false를 보낸다
    @Test
    fun recalcPendingAndDismiss() =
        runTest {
            val pendingJson = PLAN_JSON.replace("\"recalcPending\":false", "\"recalcPending\":true")
            val service = FakeService(plan = { ok(pendingJson) }, recalc = { ok("""{"success":true,"data":null}""") })
            val repository = DefaultTargetCalorieRepository(service)

            assertEquals(true, (repository.load() as TargetCalorieLoad.Loaded).target.recalcPending)
            assertEquals(RecalcResult.Done, repository.dismissRecalc())
            assertEquals(false, service.lastRecalc?.recalculate)
        }

    @Test
    fun recalcSucceeds() =
        runTest {
            val repository = DefaultTargetCalorieRepository(FakeService(recalc = { ok("""{"success":true,"data":null}""") }))

            assertEquals(RecalcResult.Done, repository.recalculate())
        }

    @Test
    fun mapsAccountErrorsAndOddRanges() =
        runTest {
            assertEquals(
                TargetCalorieLoad.OnboardingRequired,
                DefaultTargetCalorieRepository(FakeService(plan = { error(403, "MEMBER_NOT_ONBOARDED") })).load(),
            )
            assertEquals(
                TargetChangeResult.LoginRequired,
                DefaultTargetCalorieRepository(FakeService(target = { error(401, "AUTH_TOKEN_EXPIRED") })).changeTarget(1700),
            )
            // 최솟값이 최댓값보다 크면 범위가 없는 것으로 본다. 추천값 1,599.5는 1,600으로 반올림한다
            val odd =
                PLAN_JSON
                    .replace("\"minKcal\":1280,\"maxKcal\":1920", "\"minKcal\":1500,\"maxKcal\":1400")
                    .replace("\"recommendedKcal\":1600.0", "\"recommendedKcal\":1599.5")
            val loaded = DefaultTargetCalorieRepository(FakeService(plan = { ok(odd) })).load() as TargetCalorieLoad.Loaded
            assertEquals(null, loaded.target.range)
            assertEquals(1600, loaded.target.recommendedKcal)
        }

    private inline fun <reified T> ok(body: String): Response<T> = Response.success(NetworkJson.decodeFromString<T>(body))

    private fun <T> error(
        status: Int,
        code: String,
    ): Response<T> =
        Response.error(
            status,
            """{"success":false,"data":null,"error":{"code":"$code","message":"m"}}""".toResponseBody("application/json".toMediaType()),
        )

    private inner class FakeService(
        private val plan: suspend () -> Response<ApiResponseCoachingPlanResponse> = { error(500, "not used") },
        private val target: suspend () -> Response<ApiResponseCoachingPlanResponse> = { error(500, "not used") },
        private val recalc: suspend () -> Response<ApiResponseVoid> = { error(500, "not used") },
    ) : CoachingService {
        var lastTarget: TargetChangeRequest? = null
        var lastRecalc: RecalcChoiceRequest? = null

        override suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse> = plan()

        override suspend fun changeCoachingPlanTarget(body: TargetChangeRequest): Response<ApiResponseCoachingPlanResponse> {
            lastTarget = body
            return target()
        }

        override suspend fun chooseCoachingPlanRecalc(body: RecalcChoiceRequest): Response<ApiResponseVoid> {
            lastRecalc = body
            return recalc()
        }

        override suspend fun getLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> =
            error(500, "not used")

        override suspend fun refreshLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> =
            error(500, "not used")

        override suspend fun dailySummary(date: String): Response<ApiResponseDailySummaryResponse> = error(500, "not used")

        override suspend fun putWeightRecord(
            recordedOn: String,
            body: WeightRecordPutRequest,
        ): Response<ApiResponseWeightRecordResponse> = error(500, "not used")

        override suspend fun getLatestWeightRecord(): Response<ApiResponseLatestWeightResponse> = error(500, "not used")

        override suspend fun listWeightRecords(
            from: String,
            to: String,
        ): Response<ApiResponseWeightRecordListResponse> = error(500, "not used")

        override suspend fun getWeeklyWorkoutGoal(): Response<ApiResponseWeeklyWorkoutGoalResponse> = error(500, "not used")

        override suspend fun putWeeklyWorkoutGoal(body: WeeklyWorkoutGoalPutRequest): Response<ApiResponseWeeklyWorkoutGoalResponse> =
            error(500, "not used")

        override suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse> = error(500, "not used")
    }

    private companion object {
        const val PLAN_JSON =
            """{"success":true,"data":{"targetKcal":1700.0,"carbRatio":40.0,"proteinRatio":35.0,"fatRatio":25.0,
            "startedOn":"2026-11-09","recalcPending":false,"recommendedKcal":1600.0,"manualTarget":true,
            "manualRange":{"minKcal":1280,"maxKcal":1920},
            "basis":{"avgIntakeKcal":1950,"loggedDays":12,"weighIns":7,"weightKgPerWeek":-0.14,"estimatedTdeeKcal":2081.3,
            "holdReason":"NOT_ENOUGH_RECORDS","goalCheckNeeded":false}}}"""
        const val OLD_PLAN_JSON =
            """{"success":true,"data":{"targetKcal":1498.0,"carbRatio":40.0,"proteinRatio":35.0,"fatRatio":25.0,
            "startedOn":"2026-10-28","recalcPending":false}}"""
    }
}
