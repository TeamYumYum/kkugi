package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyReportResponse
import com.nyamnyam.core.network.service.WeeklyReportService
import com.nyamnyam.feature.coaching.data.model.CommentSource
import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.Nutrient
import com.nyamnyam.feature.coaching.data.model.WeeklyReport
import com.nyamnyam.feature.coaching.data.model.WeeklyReportComment
import com.nyamnyam.feature.coaching.data.model.WeeklyReportDiet
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import com.nyamnyam.feature.coaching.data.model.WeeklyReportNutrients
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWorkout
import com.nyamnyam.feature.coaching.data.model.WeightTrend
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate

/** 서버 리포트 조회를 화면 모델과 결과로 바꾸는지 확인한다(플랜 S15P31E101-461 D5) */
class RemoteWeeklyReportSourceTest {
    @Test
    fun mapsFullReport() =
        runTest {
            val service = FakeWeeklyReportService(latest = { success(FULL) })

            val load = RemoteWeeklyReportSource(service).latest()

            assertEquals(
                WeeklyReportLoad.Loaded(
                    WeeklyReport(
                        weekStartDate = LocalDate.of(2026, 10, 26),
                        periodStartDate = LocalDate.of(2026, 10, 26),
                        periodEndDate = LocalDate.of(2026, 11, 1),
                        diet = WeeklyReportDiet(7, 6, 5, 1840, 1900, DietLevel.GOOD),
                        nutrients = WeeklyReportNutrients(BigDecimal("96.2"), BigDecimal("78.4"), BigDecimal("104.1"), Nutrient.PROTEIN),
                        workout = WeeklyReportWorkout(3, 3, WorkoutLevel.ACHIEVED),
                        weight = WeeklyReportWeight(BigDecimal("68.4"), BigDecimal("67.9"), BigDecimal("-0.5"), WeightTrend.DOWN),
                        comment = WeeklyReportComment("식단 목표를 꾸준히 지킨 한 주였어요.", CommentSource.AI),
                    ),
                ),
                load,
            )
        }

    @Test
    fun mapsEmptySections() =
        runTest {
            val service = FakeWeeklyReportService(byWeek = { success(EMPTY) })

            val load = RemoteWeeklyReportSource(service).ofWeek(LocalDate.of(2026, 10, 26)) as WeeklyReportLoad.Loaded

            val report = load.report
            assertEquals(WeeklyReportDiet(4, 0, 0, null, null, DietLevel.NO_RECORD), report.diet)
            assertEquals(WeeklyReportNutrients(null, null, null, null), report.nutrients)
            assertEquals(WeeklyReportWorkout(null, null, WorkoutLevel.NO_GOAL), report.workout)
            assertEquals(WeeklyReportWeight(null, null, null, WeightTrend.NO_RECORD), report.weight)
            assertEquals(CommentSource.FIXED, report.comment.source)
            assertEquals(LocalDate.of(2026, 10, 29), report.periodStartDate)
        }

    @Test
    fun ofWeek_sendsIsoDate() =
        runTest {
            var asked: String? = null
            val service =
                FakeWeeklyReportService(byWeek = { week ->
                    asked = week
                    success(FULL)
                })

            RemoteWeeklyReportSource(service).ofWeek(LocalDate.of(2026, 10, 26))

            assertEquals("2026-10-26", asked)
        }

    @Test
    fun notFoundAndInvalidWeek_areNotFound() =
        runTest {
            val notFound = FakeWeeklyReportService(latest = { error(404, "NOT_FOUND") })
            val invalid = FakeWeeklyReportService(byWeek = { error(400, "INVALID_INPUT") })

            assertEquals(WeeklyReportLoad.NotFound, RemoteWeeklyReportSource(notFound).latest())
            assertEquals(WeeklyReportLoad.NotFound, RemoteWeeklyReportSource(invalid).ofWeek(LocalDate.of(2026, 10, 27)))
        }

    @Test
    fun otherFailures_areFailed() =
        runTest {
            val cases =
                listOf<suspend () -> Response<ApiResponseWeeklyReportResponse>>(
                    { error(500, "INTERNAL_ERROR") },
                    { error(401, "UNAUTHORIZED") },
                    { error(403, "MEMBER_NOT_ONBOARDED") },
                    { throw IOException("연결 끊김") },
                    { success(FULL.replace("\"2026-10-26\"", "\"10/26\"")) },
                )

            cases.forEach { response ->
                assertEquals(WeeklyReportLoad.Failed, RemoteWeeklyReportSource(FakeWeeklyReportService(latest = response)).latest())
            }
        }

    private fun success(body: String): Response<ApiResponseWeeklyReportResponse> =
        Response.success(NetworkJson.decodeFromString<ApiResponseWeeklyReportResponse>(body))

    private fun error(
        status: Int,
        code: String,
    ): Response<ApiResponseWeeklyReportResponse> =
        Response.error(
            status,
            """{"success":false,"data":null,"error":{"code":"$code","message":"m"}}""".toResponseBody("application/json".toMediaType()),
        )

    private class FakeWeeklyReportService(
        private val latest: suspend () -> Response<ApiResponseWeeklyReportResponse> = { error("not used") },
        private val byWeek: suspend (String) -> Response<ApiResponseWeeklyReportResponse> = { error("not used") },
    ) : WeeklyReportService {
        override suspend fun getLatestWeeklyReport(): Response<ApiResponseWeeklyReportResponse> = latest()

        override suspend fun getWeeklyReport(weekStartDate: String): Response<ApiResponseWeeklyReportResponse> = byWeek(weekStartDate)
    }

    private companion object {
        val FULL =
            """
            {"success":true,"error":null,"data":{
              "weekStartDate":"2026-10-26","periodStartDate":"2026-10-26","periodEndDate":"2026-11-01",
              "diet":{"periodDays":7,"loggedDays":6,"achievedDays":5,"avgIntakeKcal":1840,"avgTargetKcal":1900,"level":"GOOD"},
              "nutrients":{"carbRate":96.2,"proteinRate":78.4,"fatRate":104.1,"weakest":"PROTEIN"},
              "workout":{"countedCount":3,"targetCount":3,"level":"ACHIEVED"},
              "weight":{"firstKg":68.4,"lastKg":67.9,"changeKg":-0.5,"trend":"DOWN"},
              "comment":{"text":"식단 목표를 꾸준히 지킨 한 주였어요.","source":"AI"}}}
            """.trimIndent()

        val EMPTY =
            """
            {"success":true,"error":null,"data":{
              "weekStartDate":"2026-10-26","periodStartDate":"2026-10-29","periodEndDate":"2026-11-01",
              "diet":{"periodDays":4,"loggedDays":0,"achievedDays":0,"avgIntakeKcal":null,"avgTargetKcal":null,"level":"NO_RECORD"},
              "nutrients":{"carbRate":null,"proteinRate":null,"fatRate":null,"weakest":null},
              "workout":{"countedCount":null,"targetCount":null,"level":"NO_GOAL"},
              "weight":{"firstKg":null,"lastKg":null,"changeKg":null,"trend":"NO_RECORD"},
              "comment":{"text":"지난주에는 남긴 기록이 없었어요.","source":"FIXED"}}}
            """.trimIndent()
    }
}
