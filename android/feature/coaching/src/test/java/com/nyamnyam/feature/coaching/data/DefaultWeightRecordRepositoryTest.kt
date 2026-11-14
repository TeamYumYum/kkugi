package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseCoachingPlanResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLastMealRecommendationResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLatestWeightResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMemberProfileResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutGoalResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutHistoryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordResponse
import com.nyamnyam.core.network.generated.model.MemberDeviceRequest
import com.nyamnyam.core.network.generated.model.OnboardingRequest
import com.nyamnyam.core.network.generated.model.ProfileAvatarRequest
import com.nyamnyam.core.network.generated.model.ProfileUpdateRequest
import com.nyamnyam.core.network.generated.model.RecalcChoiceRequest
import com.nyamnyam.core.network.generated.model.TargetChangeRequest
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalPutRequest
import com.nyamnyam.core.network.generated.model.WeightRecordPutRequest
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.feature.coaching.data.model.WeightRecord
import com.nyamnyam.feature.coaching.data.model.WeightRecordsLoad
import com.nyamnyam.feature.coaching.data.model.WeightSaveResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * 플랜 T15~T16. 체중 기록 API 응답을 화면 모델로 바꾸고, 요청 경로·본문이 계약과 같은지, 실패를 결과 타입으로 바꾸는지 본다.
 * 응답은 서버가 보내는 JSON 문자열을 [NetworkJson]으로 읽어 만든다(Growth 선례). 서비스는 인터페이스를 직접 구현한 대역이다.
 */
class DefaultWeightRecordRepositoryTest {
    /** 2026-10-22 목요일 한국 시간 09:00 */
    private val thursdayMorning = Clock.fixed(Instant.parse("2026-10-22T00:00:00Z"), ZoneOffset.UTC)

    private val listBody =
        """
        {"success":true,"data":{"items":[{"recordedOn":"2026-10-20","weightKg":68.0},{"recordedOn":"2026-10-22","weightKg":67.6}]},"error":null}
        """.trimIndent()

    private val emptyListBody = """{"success":true,"data":{"items":[]},"error":null}"""

    private val profileBody =
        """
        {"success":true,"data":{"nickname":"지현","healthGoal":"LOSE","gender":"FEMALE","birthDate":"1998-03-14","heightCm":163.00,
        "startWeightKg":61.40,"activityLevel":"MODERATE","avatar":"FRONT","onboardedAt":"2026-10-20T10:00:00+09:00"},"error":null}
        """.trimIndent()

    private fun putBody(kg: String) = """{"success":true,"data":{"recordedOn":"2026-10-22","weightKg":$kg},"error":null}"""

    @Test
    fun mapsListSortedDescending() =
        runTest {
            val coaching = FakeCoachingService(list = { _, _ -> success(listBody) })
            val loaded = repository(coaching).load() as WeightRecordsLoad.Loaded

            assertEquals(LocalDate.of(2026, 10, 22), loaded.today)
            assertEquals(
                listOf(
                    WeightRecord(LocalDate.of(2026, 10, 22), BigDecimal("67.6")),
                    WeightRecord(LocalDate.of(2026, 10, 20), BigDecimal("68.0")),
                ),
                loaded.records,
            )
            // 기록이 있으면 프로필은 읽지 않는다
            assertEquals(null, loaded.fallbackWeightKg)
            assertEquals("2025-10-23" to "2026-10-22", coaching.lastRange)
        }

    @Test
    fun emptyListFallsBackToProfileWeight() =
        runTest {
            val coaching = FakeCoachingService(list = { _, _ -> success(emptyListBody) })
            val loaded = repository(coaching, profile = { success(profileBody) }).load() as WeightRecordsLoad.Loaded

            assertEquals(emptyList<WeightRecord>(), loaded.records)
            assertEquals(BigDecimal("61.40"), loaded.fallbackWeightKg)
        }

    @Test
    fun profileFailureStillLoads() =
        runTest {
            val coaching = FakeCoachingService(list = { _, _ -> success(emptyListBody) })
            val loaded = repository(coaching, profile = { error(500, "INTERNAL_ERROR") }).load() as WeightRecordsLoad.Loaded

            assertEquals(null, loaded.fallbackWeightKg)
        }

    @Test
    fun putSendsTodayAndDistinguishesCreated() =
        runTest {
            val coaching = FakeCoachingService(put = { _, _ -> success(putBody("67.6"), code = 201) })
            val created = repository(coaching).recordToday(BigDecimal("67.6"))
            assertEquals(WeightSaveResult.Saved(WeightRecord(LocalDate.of(2026, 10, 22), BigDecimal("67.6")), created = true), created)
            assertEquals("2026-10-22", coaching.lastPutDate)
            assertEquals(BigDecimal("67.6"), coaching.lastPutBody?.weightKg)

            val replacing = FakeCoachingService(put = { _, _ -> success(putBody("67.8"), code = 200) })
            val replaced = repository(replacing).recordToday(BigDecimal("67.8"))
            assertEquals(WeightSaveResult.Saved(WeightRecord(LocalDate.of(2026, 10, 22), BigDecimal("67.8")), created = false), replaced)
        }

    @Test
    fun todayIsKoreanDate() =
        runTest {
            // UTC로는 10/21 15:30이지만 한국 시간으로는 10/22 00:30이다. 기기 시간대를 UTC로 두어 기기 시간대로 정하는 구현이 우연히 통과하지 않게 한다
            val justAfterKoreanMidnight = Clock.fixed(Instant.parse("2026-10-21T15:30:00Z"), ZoneOffset.UTC)
            val deviceZone = TimeZone.getDefault()
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            try {
                val coaching = FakeCoachingService(put = { _, _ -> success(putBody("67.6"), code = 201) })
                repository(coaching, clock = justAfterKoreanMidnight).recordToday(BigDecimal("67.6"))
                assertEquals("2026-10-22", coaching.lastPutDate)
            } finally {
                TimeZone.setDefault(deviceZone)
            }
        }

    @Test
    fun errorCodesBecomeResults() =
        runTest {
            suspend fun save(
                code: Int,
                body: String,
            ) = repository(FakeCoachingService(put = { _, _ -> error(code, body) })).recordToday(BigDecimal("67.6"))
            assertEquals(WeightSaveResult.OutOfRange, save(400, "WEIGHT_OUT_OF_RANGE"))
            assertEquals(WeightSaveResult.Invalid, save(400, "INVALID_INPUT"))
            assertEquals(WeightSaveResult.DateInFuture, save(400, "WEIGHT_DATE_IN_FUTURE"))
            assertEquals(WeightSaveResult.LoginRequired, save(401, "UNAUTHORIZED"))
            assertEquals(WeightSaveResult.OnboardingRequired, save(403, "MEMBER_NOT_ONBOARDED"))
            assertEquals(WeightSaveResult.Failure, save(500, "INTERNAL_ERROR"))
            assertEquals(
                WeightSaveResult.Network,
                repository(
                    FakeCoachingService(put = {
                        _,
                        _,
                        ->
                        throw java.io.IOException("down")
                    }),
                ).recordToday(BigDecimal("67.6")),
            )

            assertEquals(
                WeightRecordsLoad.LoginRequired,
                repository(FakeCoachingService(list = { _, _ -> error(401, "UNAUTHORIZED") })).load(),
            )
            assertEquals(
                WeightRecordsLoad.Network,
                repository(
                    FakeCoachingService(list = {
                        _,
                        _,
                        ->
                        throw java.io.IOException("down")
                    }),
                ).load(),
            )
        }

    private fun repository(
        coaching: FakeCoachingService,
        profile: suspend () -> Response<ApiResponseMemberProfileResponse> = { error(500, "INTERNAL_ERROR") },
        clock: Clock = thursdayMorning,
    ): DefaultWeightRecordRepository = DefaultWeightRecordRepository(coaching, FakeMemberService(profile), clock)

    private inline fun <reified T> success(
        body: String,
        code: Int = 200,
        from: String = "",
        to: String = "",
    ): Response<T> {
        @Suppress("UNUSED_VARIABLE")
        val range = from to to
        return Response.success(code, NetworkJson.decodeFromString<T>(body))
    }

    private fun <T> error(
        status: Int,
        code: String,
    ): Response<T> =
        Response.error(
            status,
            """{"success":false,"data":null,"error":{"code":"$code","message":"m"}}""".toResponseBody("application/json".toMediaType()),
        )

    private class FakeCoachingService(
        private val list: suspend (String, String) -> Response<ApiResponseWeightRecordListResponse> = { _, _ -> error("not used") },
        private val put: suspend (
            String,
            WeightRecordPutRequest,
        ) -> Response<ApiResponseWeightRecordResponse> = { _, _ -> error("not used") },
    ) : CoachingService {
        var lastRange: Pair<String, String>? = null
        var lastPutDate: String? = null
        var lastPutBody: WeightRecordPutRequest? = null

        override suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse> = error("not used")

        override suspend fun changeCoachingPlanTarget(body: TargetChangeRequest): Response<ApiResponseCoachingPlanResponse> =
            error("not used")

        override suspend fun chooseCoachingPlanRecalc(body: RecalcChoiceRequest): Response<ApiResponseVoid> = error("not used")

        override suspend fun dailySummary(date: String): Response<ApiResponseDailySummaryResponse> = error("not used")

        override suspend fun getLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> =
            error("not used")

        override suspend fun refreshLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> =
            error("not used")

        override suspend fun getLatestWeightRecord(): Response<ApiResponseLatestWeightResponse> = error("not used")

        override suspend fun getWeeklyWorkoutGoal(): Response<ApiResponseWeeklyWorkoutGoalResponse> = error("not used")

        override suspend fun putWeeklyWorkoutGoal(body: WeeklyWorkoutGoalPutRequest): Response<ApiResponseWeeklyWorkoutGoalResponse> =
            error("not used")

        override suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse> = error("not used")

        override suspend fun putWeightRecord(
            recordedOn: String,
            body: WeightRecordPutRequest,
        ): Response<ApiResponseWeightRecordResponse> {
            lastPutDate = recordedOn
            lastPutBody = body
            return put(recordedOn, body)
        }

        override suspend fun listWeightRecords(
            from: String,
            to: String,
        ): Response<ApiResponseWeightRecordListResponse> {
            lastRange = from to to
            return list(from, to)
        }
    }

    private class FakeMemberService(
        private val profile: suspend () -> Response<ApiResponseMemberProfileResponse>,
    ) : MemberService {
        override suspend fun completeOnboarding(body: OnboardingRequest): Response<ApiResponseMemberProfileResponse> = error("not used")

        override suspend fun getProfile(): Response<ApiResponseMemberProfileResponse> = profile()

        override suspend fun updateProfile(body: ProfileUpdateRequest): Response<ApiResponseMemberProfileResponse> = error("not used")

        override suspend fun changeAvatar(body: ProfileAvatarRequest): Response<ApiResponseMemberProfileResponse> = error("not used")

        override suspend fun withdraw(): Response<ApiResponseVoid> = error("not used")

        override suspend fun registerDevice(
            installId: String,
            body: MemberDeviceRequest,
        ): Response<ApiResponseVoid> = error("not used")

        override suspend fun unregisterDevice(installId: String): Response<ApiResponseVoid> = error("not used")
    }
}
