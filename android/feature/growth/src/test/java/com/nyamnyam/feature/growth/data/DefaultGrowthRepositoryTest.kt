package com.nyamnyam.feature.growth.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseGrowthSummaryResponse
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthPath
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.data.model.WeeklyGoal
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
        "badges":[
        {"code":"DIET_STREAK_3_DAYS","name":"식단 3일","description":"식단 목표를 3일 연속 달성했어요",
        "category":"DIET","conditionKind":"STREAK_DAYS","threshold":3,"earnedAt":"2026-10-17T00:05:00+09:00"},
        {"code":"DIET_STREAK_7_DAYS","name":"식단 7일","description":"식단 목표를 7일 연속 달성했어요",
        "category":"DIET","conditionKind":"STREAK_DAYS","threshold":7,"earnedAt":null}],
        "path":{"from":"2026-10-19","to":"2026-10-21","days":[
        {"date":"2026-10-19","dietAchieved":true},{"date":"2026-10-20","dietAchieved":false},
        {"date":"2026-10-21","dietAchieved":null}],
        "weeklyGoals":[{"weekStartDate":"2026-10-19","achieved":true,"recovered":false}]}},"error":null}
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
                    badges =
                        listOf(
                            GrowthBadge(
                                code = "DIET_STREAK_3_DAYS",
                                name = "식단 3일",
                                description = "식단 목표를 3일 연속 달성했어요",
                                category = "DIET",
                                conditionKind = "STREAK_DAYS",
                                threshold = 3,
                                earnedOn = LocalDate.of(2026, 10, 17),
                            ),
                            GrowthBadge(
                                code = "DIET_STREAK_7_DAYS",
                                name = "식단 7일",
                                description = "식단 목표를 7일 연속 달성했어요",
                                category = "DIET",
                                conditionKind = "STREAK_DAYS",
                                threshold = 7,
                                earnedOn = null,
                            ),
                        ),
                    path =
                        GrowthPath(
                            from = LocalDate.of(2026, 10, 19),
                            to = LocalDate.of(2026, 10, 21),
                            days =
                                mapOf(
                                    LocalDate.of(2026, 10, 19) to DayResult.ACHIEVED,
                                    LocalDate.of(2026, 10, 20) to DayResult.MISSED,
                                ),
                            weeklyGoals =
                                mapOf(
                                    LocalDate.of(2026, 10, 19) to WeeklyGoal(achieved = true, recovered = false),
                                ),
                        ),
                ),
                summary,
            )
        }

    /** 판정이 아직 없는 날(`dietAchieved: null`)은 길에 넣지 않는다. 화면이 달성으로도 미달성으로도 단정하지 않게 한다 */
    @Test
    fun unjudgedDayIsNotInPath() =
        runTest {
            val summary = repository(body = ongoingBody).loadSummary()

            assertNull(summary.path.days[LocalDate.of(2026, 10, 21)])
            assertEquals(2, summary.path.days.size)
        }

    /** 받은 시각은 한국 날짜로 바꾼다. 보정이 UTC로 와도 같은 순간의 한국 날짜여야 한다(REQ-NF-06) */
    @Test
    fun badgeEarnedAtBecomesKoreaDate() =
        runTest {
            val utcMidnightBody = ongoingBody.replace(""""2026-10-17T00:05:00+09:00"""", """"2026-10-16T15:05:00Z"""")

            val summary = repository(body = utcMidnightBody).loadSummary()

            assertEquals(LocalDate.of(2026, 10, 17), summary.badges.first().earnedOn)
        }

    @Test
    fun mapsNotStartedSummary() =
        runTest {
            val summary = repository(body = notStartedBody).loadSummary()

            assertEquals(false, summary.started)
            assertEquals(null, summary.startedOn)
            assertEquals(DietStreak(days = 0, longestDays = 0, thisWeek = emptyMap()), summary.dietStreak)
            assertEquals(WorkoutStreak(weeks = 0, longestWeeks = 0, lastJudgedWeekStart = null), summary.workoutStreak)
            assertEquals(emptyList<GrowthBadge>(), summary.badges)
            assertEquals(GrowthPath.EMPTY, summary.path)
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
                        FakeWorkoutHistoryCoachingService { success(NO_WEEKS) },
                        FakeSessionWorkoutService { success(NO_SESSIONS) },
                        InMemoryGrowthEntranceStore(),
                        FakeShownBadgeStore(),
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
                        FakeWorkoutHistoryCoachingService { success(NO_WEEKS) },
                        FakeSessionWorkoutService { success(NO_SESSIONS) },
                        InMemoryGrowthEntranceStore(),
                        FakeShownBadgeStore(),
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

    // T1. 운동 날짜는 종료 시각의 한국 날짜로 정한다(주간 판정 기준 5항). 기기 시간대와 무관하다
    @Test
    fun workoutDatesComeFromSessionEndTime() =
        runTest {
            // UTC 10/19 15:30은 한국 시간 10/20 00:30이다
            val workout = FakeSessionWorkoutService { success(sessions("2026-10-19T15:30:00Z")) }

            val summary = repository(body = ongoingBody, workout = workout).loadSummary()

            assertEquals(setOf(LocalDate.of(2026, 10, 20)), summary.workoutDates)
        }

    // T2. 하루에 기록이 여럿이면 블럭 하나가 되도록 날짜를 모은다
    @Test
    fun sameDaySessionsBecomeOneDate() =
        runTest {
            val workout =
                FakeSessionWorkoutService {
                    success(sessions("2026-10-20T01:00:00+09:00", "2026-10-20T21:00:00+09:00"))
                }

            val summary = repository(body = ongoingBody, workout = workout).loadSummary()

            assertEquals(setOf(LocalDate.of(2026, 10, 20)), summary.workoutDates)
        }

    // T3. 황금 블럭 날짜는 서버가 준 도달일을 그대로 쓴다
    @Test
    fun weeklyGoalDateComesFromAchievedOn() =
        runTest {
            val coaching =
                FakeWorkoutHistoryCoachingService {
                    success(weeks(weekStartDate = "2026-10-19", achieved = true, achievedOn = "2026-10-21"))
                }

            val summary = repository(body = ongoingBody, coaching = coaching).loadSummary()

            assertEquals(setOf(LocalDate.of(2026, 10, 21)), summary.weeklyGoalDates)
        }

    // T4. 달성한 주인데 도달일이 없으면 주의 다른 날을 고르지 않는다
    @Test
    fun achievedWeekWithoutDateHasNoGoldDate() =
        runTest {
            val coaching =
                FakeWorkoutHistoryCoachingService {
                    success(weeks(weekStartDate = "2026-10-19", achieved = true, achievedOn = null))
                }

            val summary = repository(body = ongoingBody, coaching = coaching).loadSummary()

            assertEquals(emptySet<LocalDate>(), summary.weeklyGoalDates)
        }

    // T14. Growth가 아직 그 주를 반영하지 않았으면 Coaching 이력만으로 황금을 칠하지 않는다(설계 모델 6.1 조건 1, 리뷰 F2)
    @Test
    fun unjudgedGrowthWeekHasNoGoldDate() =
        runTest {
            val body = ongoingBody.replace(""""achieved":true,"recovered":false""", """"achieved":null,"recovered":false""")
            val coaching =
                FakeWorkoutHistoryCoachingService {
                    success(weeks(weekStartDate = "2026-10-19", achieved = true, achievedOn = "2026-10-21"))
                }

            val summary = repository(body = body, coaching = coaching).loadSummary()

            assertEquals(emptySet<LocalDate>(), summary.weeklyGoalDates)
        }

    // T15. 문의 복구로 달성 처리된 주에는 황금을 칠하지 않는다. 복구일은 목표 도달일이 아니다(설계 모델 6.1, 리뷰 F2)
    @Test
    fun recoveredGrowthWeekHasNoGoldDate() =
        runTest {
            val body = ongoingBody.replace(""""achieved":true,"recovered":false""", """"achieved":true,"recovered":true""")
            val coaching =
                FakeWorkoutHistoryCoachingService {
                    success(weeks(weekStartDate = "2026-10-19", achieved = true, achievedOn = "2026-10-21"))
                }

            val summary = repository(body = body, coaching = coaching).loadSummary()

            assertEquals(emptySet<LocalDate>(), summary.weeklyGoalDates)
        }

    // 길 기간 밖의 도달일은 버린다. 길에 없는 날짜를 화면이 들고 있지 않게 한다
    @Test
    fun goalDateOutsidePathRangeIsDropped() =
        runTest {
            val coaching =
                FakeWorkoutHistoryCoachingService {
                    success(weeks(weekStartDate = "2026-10-12", achieved = true, achievedOn = "2026-10-14"))
                }

            val summary = repository(body = ongoingBody, coaching = coaching).loadSummary()

            assertEquals(emptySet<LocalDate>(), summary.weeklyGoalDates)
        }

    // T5. 운동 기록 조회가 실패해도 성장 값은 그대로 오고 운동 날짜만 빈다
    @Test
    fun workoutQueryFailureKeepsGrowth() =
        runTest {
            val workout = FakeSessionWorkoutService { failure(500, "INTERNAL_ERROR") }

            val summary = repository(body = ongoingBody, workout = workout).loadSummary()

            assertEquals(7, summary.dietStreak.days)
            assertEquals(2, summary.path.days.size)
            assertEquals(emptySet<LocalDate>(), summary.workoutDates)
        }

    // T6. 주간 이력 조회가 실패해도 성장 값은 그대로 오고 도달일만 빈다
    @Test
    fun historyFailureKeepsGrowth() =
        runTest {
            val coaching = FakeWorkoutHistoryCoachingService { failure(500, "INTERNAL_ERROR") }
            val workout = FakeSessionWorkoutService { success(sessions("2026-10-20T10:00:00+09:00")) }

            val summary = repository(body = ongoingBody, coaching = coaching, workout = workout).loadSummary()

            assertEquals(7, summary.dietStreak.days)
            assertEquals(setOf(LocalDate.of(2026, 10, 20)), summary.workoutDates)
            assertEquals(emptySet<LocalDate>(), summary.weeklyGoalDates)
        }

    // T8. 성장 기록이 없어 길이 비면 곁가지 조회를 부르지 않는다
    @Test
    fun emptyPathSkipsWorkoutQueries() =
        runTest {
            val coaching = FakeWorkoutHistoryCoachingService { success(NO_WEEKS) }
            val workout = FakeSessionWorkoutService { success(NO_SESSIONS) }

            repository(body = notStartedBody, coaching = coaching, workout = workout).loadSummary()

            assertEquals(0, coaching.calls)
            assertEquals(0, workout.calls)
        }

    // 기간은 서버가 준 길의 처음과 끝을 그대로 쓴다(설계 결정 3)
    @Test
    fun workoutQueryUsesServerPathRange() =
        runTest {
            val workout = FakeSessionWorkoutService { success(NO_SESSIONS) }

            repository(body = ongoingBody, workout = workout).loadSummary()

            assertEquals("2026-10-19" to "2026-10-21", workout.lastRange)
        }

    private fun repository(
        body: String,
        clock: Clock = wednesdayMorning,
        coaching: CoachingService = FakeWorkoutHistoryCoachingService { success(NO_WEEKS) },
        workout: WorkoutService = FakeSessionWorkoutService { success(NO_SESSIONS) },
    ): DefaultGrowthRepository {
        val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(body)
        return DefaultGrowthRepository(
            FakeGrowthService { Response.success(response) },
            coaching,
            workout,
            InMemoryGrowthEntranceStore(),
            FakeShownBadgeStore(),
            FakeCurrentMember(),
            clock,
        )
    }

    private companion object {
        const val NO_WEEKS = """{"success":true,"data":{"from":"2026-10-19","to":"2026-10-21","weeks":[]},"error":null}"""
        const val NO_SESSIONS = """{"success":true,"data":{"items":[]},"error":null}"""

        /** 종료 시각이 [endedAt]인 완료 기록들로 응답을 만든다 */
        fun sessions(vararg endedAt: String): String {
            val items =
                endedAt.mapIndexed { index, at ->
                    """{"id":${index + 1},"clientUuid":"00000000-0000-0000-0000-00000000000${index + 1}",""" +
                        """"routineId":null,"routineName":null,"scheduledDate":null,""" +
                        """"startedAt":"$at","endedAt":"$at","exerciseCount":1,"newRecordExercises":[]}"""
                }
            return """{"success":true,"data":{"items":[${items.joinToString(",")}]},"error":null}"""
        }

        /** 주 시작 [weekStartDate]의 판정이 [achieved]이고 도달일이 [achievedOn]인 이력 */
        fun weeks(
            weekStartDate: String,
            achieved: Boolean?,
            achievedOn: String?,
        ): String {
            val judged = achieved?.toString() ?: "null"
            val on = achievedOn?.let { """"$it"""" } ?: "null"
            return """{"success":true,"data":{"from":"2026-10-19","to":"2026-10-21","weeks":[""" +
                """{"weekStartDate":"$weekStartDate","achieved":$judged,"achievedOn":$on}]},"error":null}"""
        }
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
