package com.nyamnyam.feature.growth.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseGrowthSummaryResponse
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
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
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * 성장 조회 API 응답을 성장 탭 모양으로 바꾸고, 실패를 [ApiException]으로 던지는지 본다.
 * 응답은 서버가 보내는 JSON 문자열을 [NetworkJson]으로 읽어 만든다. 생성 DTO와 서버 응답의 모양이 맞는지도 함께 확인한다.
 */
class DefaultGrowthRepositoryTest {
    /** 2026-10-21 수요일 한국 시간 09:00 */
    private val wednesdayMorning = Clock.fixed(Instant.parse("2026-10-21T00:00:00Z"), ZoneOffset.UTC)

    private val ongoingBody =
        """
        {"success":true,"data":{"started":true,"startedOn":"2026-09-28","today":"2026-10-21",
        "diet":{"currentDays":7,"longestDays":9,"lastJudgedOn":"2026-10-20",
        "thisWeek":[{"date":"2026-10-19","achieved":true},{"date":"2026-10-20","achieved":false}]},
        "workout":{"currentWeeks":2,"longestWeeks":3,"lastWeekStartDate":"2026-10-12"},
        "badges":[],"path":{"from":null,"to":null,"days":[],"weeklyGoals":[]}},"error":null}
        """.trimIndent()

    private val notStartedBody =
        """
        {"success":true,"data":{"started":false,"startedOn":null,"today":"2026-10-21",
        "diet":{"currentDays":0,"longestDays":0,"lastJudgedOn":null,"thisWeek":[]},
        "workout":{"currentWeeks":0,"longestWeeks":0,"lastWeekStartDate":null},
        "badges":[],"path":{"from":null,"to":null,"days":[],"weeklyGoals":[]}},"error":null}
        """.trimIndent()

    @Test
    fun mapsOngoingSummary() =
        runTest {
            val summary = repository(body = ongoingBody).loadSummary()

            assertEquals(
                GrowthSummary(
                    started = true,
                    startedOn = LocalDate.of(2026, 9, 28),
                    today = LocalDate.of(2026, 10, 21),
                    dietStreak =
                        DietStreak(
                            days = 7,
                            longestDays = 9,
                            thisWeek =
                                mapOf(
                                    LocalDate.of(2026, 10, 19) to DayResult.ACHIEVED,
                                    LocalDate.of(2026, 10, 20) to DayResult.MISSED,
                                ),
                        ),
                    workoutStreak = WorkoutStreak(weeks = 2, longestWeeks = 3, lastJudgedWeekStart = LocalDate.of(2026, 10, 12)),
                ),
                summary,
            )
        }

    @Test
    fun mapsNotStartedSummary() =
        runTest {
            val summary = repository(body = notStartedBody).loadSummary()

            assertEquals(false, summary.started)
            assertEquals(null, summary.startedOn)
            assertEquals(DietStreak(days = 0, longestDays = 0, thisWeek = emptyMap()), summary.dietStreak)
            assertEquals(WorkoutStreak(weeks = 0, longestWeeks = 0, lastJudgedWeekStart = null), summary.workoutStreak)
        }

    @Test
    fun todayIsKoreanDate() =
        runTest {
            // UTC로는 10/20 15:30이지만 한국 시간으로는 10/21 00:30이다. 기기 시간대를 UTC로 두어,
            // 기기 시간대로 날짜를 정하는 잘못된 구현이 한국 시간대 PC에서 우연히 통과하지 않게 한다(리뷰 F1)
            val justAfterKoreanMidnight = Clock.fixed(Instant.parse("2026-10-20T15:30:00Z"), ZoneOffset.UTC)
            val deviceZone = TimeZone.getDefault()
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            try {
                val summary = repository(body = ongoingBody, clock = justAfterKoreanMidnight).loadSummary()

                assertEquals(LocalDate.of(2026, 10, 21), summary.today)
            } finally {
                TimeZone.setDefault(deviceZone)
            }
        }

    @Test
    fun serverErrorBecomesApiException() =
        runTest {
            val body = """{"success":false,"data":null,"error":{"code":"MEMBER_NOT_ONBOARDED","message":"온보딩 전"}}"""
            val service =
                FakeGrowthService {
                    Response.error(403, body.toResponseBody("application/json".toMediaType()))
                }

            val error =
                expectApiException {
                    DefaultGrowthRepository(
                        service,
                        InMemoryGrowthEntranceStore(),
                        FakeCurrentMember(),
                        wednesdayMorning,
                    ).loadSummary()
                }

            assertEquals(403, error.status)
            assertEquals("MEMBER_NOT_ONBOARDED", error.code)
        }

    @Test
    fun networkFailureBecomesApiException() =
        runTest {
            val service = FakeGrowthService { throw IOException("연결 끊김") }

            val error =
                expectApiException {
                    DefaultGrowthRepository(
                        service,
                        InMemoryGrowthEntranceStore(),
                        FakeCurrentMember(),
                        wednesdayMorning,
                    ).loadSummary()
                }

            assertNull(error.status)
            assertEquals(ApiException.NETWORK, error.code)
        }

    @Test
    fun unreadableDateBecomesApiException() =
        runTest {
            val body = ongoingBody.replace("2026-10-19", "2026-13-40")

            val error = expectApiException { repository(body = body).loadSummary() }

            assertEquals(ApiException.UNKNOWN, error.code)
        }

    private fun repository(
        body: String,
        clock: Clock = wednesdayMorning,
    ): DefaultGrowthRepository {
        val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(body)
        return DefaultGrowthRepository(
            FakeGrowthService { Response.success(response) },
            InMemoryGrowthEntranceStore(),
            FakeCurrentMember(),
            clock,
        )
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
