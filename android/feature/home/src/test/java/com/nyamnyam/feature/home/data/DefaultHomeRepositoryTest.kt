package com.nyamnyam.feature.home.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseGrowthSummaryResponse
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.feature.home.data.model.HomeStreaks
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * 플랜 S15P31E101-194 T1·T2. 성장 조회 API 응답에서 홈이 쓰는 스트릭 값만 옮기고, 받은 시각을 주입한 시계로 채우는지,
 * 실패를 [ApiException]으로 그대로 던지는지 본다. 응답은 서버가 보내는 JSON 문자열을 [NetworkJson]으로 읽어 만든다.
 */
class DefaultHomeRepositoryTest {
    /** 2026-10-21 한국 시간 12:05 */
    private val lunchTime = Clock.fixed(Instant.parse("2026-10-21T03:05:00Z"), ZoneOffset.UTC)

    private val ongoingBody =
        """
        {"success":true,"data":{"started":true,"startedOn":"2026-09-28",
        "diet":{"currentDays":7,"longestDays":9,"lastJudgedOn":"2026-10-20",
        "thisWeek":[{"date":"2026-10-19","achieved":true},{"date":"2026-10-20","achieved":false}]},
        "workout":{"currentWeeks":2,"longestWeeks":3,"lastWeekStartDate":"2026-10-12"}},"error":null}
        """.trimIndent()

    @Test
    fun mapsStreaksAndLoadedAt() =
        runTest {
            val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(ongoingBody)
            val repository = DefaultHomeRepository(FakeGrowthService { Response.success(response) }, lunchTime)

            val streaks = repository.loadStreaks()

            assertEquals(
                HomeStreaks(started = true, dietDays = 7, workoutWeeks = 2, loadedAt = Instant.parse("2026-10-21T03:05:00Z")),
                streaks,
            )
        }

    @Test
    fun propagatesApiExceptionCode() =
        runTest {
            val offline = DefaultHomeRepository(FakeGrowthService { throw IOException("연결 끊김") }, lunchTime)
            val networkError = expectApiException { offline.loadStreaks() }
            assertNull(networkError.status)
            assertEquals(ApiException.NETWORK, networkError.code)

            val body = """{"success":false,"data":null,"error":{"code":"INTERNAL_ERROR","message":"서버 오류"}}"""
            val serverDown =
                DefaultHomeRepository(
                    FakeGrowthService { Response.error(500, body.toResponseBody("application/json".toMediaType())) },
                    lunchTime,
                )
            val serverError = expectApiException { serverDown.loadStreaks() }
            assertEquals(500, serverError.status)
            assertEquals("INTERNAL_ERROR", serverError.code)
        }

    private suspend fun expectApiException(block: suspend () -> Unit): ApiException {
        try {
            block()
        } catch (e: ApiException) {
            return e
        }
        fail("ApiException이 나야 한다")
        error("unreachable")
    }

    private class FakeGrowthService(
        private val respond: suspend () -> Response<ApiResponseGrowthSummaryResponse>,
    ) : GrowthService {
        override suspend fun me(): Response<ApiResponseGrowthSummaryResponse> = respond()
    }
}
