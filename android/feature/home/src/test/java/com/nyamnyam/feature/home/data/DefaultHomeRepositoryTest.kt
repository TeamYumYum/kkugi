package com.nyamnyam.feature.home.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseCoachingPlanResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseGrowthSummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLastMealRecommendationResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLatestWeightResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyReportResponse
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
import com.nyamnyam.core.network.service.WeeklyReportService
import com.nyamnyam.feature.home.data.model.HomeBadge
import com.nyamnyam.feature.home.data.model.HomeNextBadge
import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.LastMealNutrient
import com.nyamnyam.feature.home.data.model.LastMealRefreshBlockedReason
import com.nyamnyam.feature.home.data.model.LastMealRefreshResult
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.data.model.TodayCalorie
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 플랜 S15P31E101-194 T1·T2, 플랜 S15P31E101-208 T1~T3. 성장 조회 API 응답에서 홈이 쓰는 스트릭 값만 옮기고, 받은 시각을 주입한 시계로 채우는지,
 * 실패를 [ApiException]으로 그대로 던지는지 본다. 응답은 서버가 보내는 JSON 문자열을 [NetworkJson]으로 읽어 만든다.
 */
class DefaultHomeRepositoryTest {
    /** 2026-10-21 한국 시간 12:05 */
    private val lunchTime = Clock.fixed(Instant.parse("2026-10-21T03:05:00Z"), ZoneOffset.UTC)

    private val ongoingBody =
        """
        {"success":true,"data":{"started":true,"startedOn":"2026-09-28","today":"2026-10-21",
        "diet":{"currentDays":7,"longestDays":9,"lastJudgedOn":"2026-10-20",
        "thisWeek":[{"date":"2026-10-19","achieved":true},{"date":"2026-10-20","achieved":false}]},
        "workout":{"currentWeeks":2,"longestWeeks":3,"lastWeekStartDate":"2026-10-12"},
        "badges":[],"path":{"from":null,"to":null,"days":[],"weeklyGoals":[]}},"error":null}
        """.trimIndent()

    @Test
    fun mapsDietWeekWithoutInventingMissingDays() =
        runTest {
            val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(ongoingBody)
            val repository = DefaultHomeRepository(FakeGrowthService { Response.success(response) }, unusedCoaching, lunchTime)
            val week = repository.loadDietWeek()
            assertEquals(LocalDate.parse("2026-10-21"), week.today)
            assertEquals(mapOf(LocalDate.parse("2026-10-19") to true, LocalDate.parse("2026-10-20") to false), week.judgments)
            assertNull(week.judgments[week.today])
        }

    @Test
    fun mapsServerCountedWorkoutWeek() =
        runTest {
            val coaching = FakeCoachingService { error("daily summary is not called") }
            coaching.weeklyBody =
                """{"success":true,"data":{"configured":true,"thisWeek":{"weekStartDate":"2026-10-19","targetCount":3,"firstWeek":false},"nextWeek":null,"progress":{"countedCount":4,"achieved":true}},"error":null}"""
            val repository = DefaultHomeRepository(FakeGrowthService { error("growth is not called") }, coaching, lunchTime)
            val week = requireNotNull(repository.loadWorkoutWeek())
            assertEquals(4, week.countedCount)
            assertEquals(3, week.targetCount)
            assertEquals(LocalDate.parse("2026-10-19"), week.weekStart)
            assertEquals(lunchTime.instant(), week.loadedAt)
        }

    @Test
    fun hidesUnconfiguredWorkoutGoal() =
        runTest {
            val coaching = FakeCoachingService { error("daily summary is not called") }
            coaching.weeklyBody =
                """{"success":true,"data":{"configured":false,"thisWeek":null,"nextWeek":null,"progress":null},"error":null}"""
            val repository = DefaultHomeRepository(FakeGrowthService { error("growth is not called") }, coaching, lunchTime)
            assertNull(repository.loadWorkoutWeek())
        }

    @Test
    fun mapsStreaksAndLoadedAt() =
        runTest {
            val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(ongoingBody)
            val repository = DefaultHomeRepository(FakeGrowthService { Response.success(response) }, unusedCoaching, lunchTime)

            val streaks = repository.loadStreaks()

            assertEquals(
                HomeStreaks(started = true, dietDays = 7, workoutWeeks = 2, loadedAt = Instant.parse("2026-10-21T03:05:00Z")),
                streaks,
            )
        }

    @Test
    fun streaksCarryEarnedBadgeCount() =
        runTest {
            val badges =
                (1..10).joinToString(",") { index ->
                    val earnedAt = if (index % 2 == 0) "\"2026-10-21T12:05:00+09:00\"" else "null"
                    """{"code":"DIET_$index","name":"식단 $index","description":"식단 기록",
                    "category":"DIET","conditionKind":"STREAK_DAYS","threshold":$index,"earnedAt":$earnedAt}"""
                }
            val body = ongoingBody.replace("\"badges\":[]", "\"badges\":[$badges]")
            val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(body)
            assertEquals(10, requireNotNull(response.data).badges.size)
            val repository = DefaultHomeRepository(FakeGrowthService { Response.success(response) }, unusedCoaching, lunchTime)

            val streaks = repository.loadStreaks()

            assertEquals(5, streaks.earnedBadgeCount)
            assertEquals(
                HomeStreaks(started = true, dietDays = 7, workoutWeeks = 2, loadedAt = lunchTime.instant(), earnedBadgeCount = 5),
                // 최근 뱃지는 streaksCarryRecentBadge가, 다음 뱃지는 nextDietBadge*가 본다(S15P31E101-601 T19, 602 T1~T5)
                streaks.copy(recentBadge = null, nextDietBadge = null),
            )
        }

    @Test
    fun propagatesApiExceptionCode() =
        runTest {
            val offline = DefaultHomeRepository(FakeGrowthService { throw IOException("연결 끊김") }, unusedCoaching, lunchTime)
            val networkError = expectApiException { offline.loadStreaks() }
            assertNull(networkError.status)
            assertEquals(ApiException.NETWORK, networkError.code)

            val body = """{"success":false,"data":null,"error":{"code":"INTERNAL_ERROR","message":"서버 오류"}}"""
            val serverDown =
                DefaultHomeRepository(
                    FakeGrowthService { Response.error(500, body.toResponseBody("application/json".toMediaType())) },
                    unusedCoaching,
                    lunchTime,
                )
            val serverError = expectApiException { serverDown.loadStreaks() }
            assertEquals(500, serverError.status)
            assertEquals("INTERNAL_ERROR", serverError.code)
        }

    @Test
    fun mapsTodayCalorieForKoreanToday() =
        runTest {
            // 2026-10-21T15:30Z는 한국 시간 2026-10-22 00:30이다. 기기 시간대가 아니라 한국 시간으로 날짜를 정해야 한다
            val afterMidnight = Clock.fixed(Instant.parse("2026-10-21T15:30:00Z"), ZoneOffset.UTC)
            val body =
                """
                {"success":true,"data":{"date":"2026-10-22","goalReady":true,"targetKcal":2100.4,"intakeKcal":1280,
                "remainingKcal":820.4,"asOf":"2026-10-22T00:30:00+09:00"},"error":null}
                """.trimIndent()
            val coaching = FakeCoachingService { Response.success(NetworkJson.decodeFromString<ApiResponseDailySummaryResponse>(body)) }
            val repository = DefaultHomeRepository(FakeGrowthService { error("부르지 않는다") }, coaching, afterMidnight)

            val calorie = repository.loadTodayCalorie()

            assertEquals(listOf("2026-10-22"), coaching.dates)
            assertEquals(
                TodayCalorie(
                    date = LocalDate.parse("2026-10-22"),
                    goalReady = true,
                    targetKcal = 2100,
                    intakeKcal = 1280,
                    remainingKcal = 820,
                    loadedAt = Instant.parse("2026-10-21T15:30:00Z"),
                ),
                calorie,
            )
        }

    @Test
    fun remainingFollowsRoundedTarget() =
        runTest {
            // 목표와 남은 칼로리를 따로 반올림하면 "목표 2,100kcal인데 201kcal 더 먹었어요"처럼 어긋난다(리뷰 F2)
            val over =
                """
                {"success":true,"data":{"date":"2026-10-21","goalReady":true,"targetKcal":2099.5,"intakeKcal":2300,
                "remainingKcal":-200.5,"asOf":"2026-10-21T12:05:00+09:00"},"error":null}
                """.trimIndent()
            val exact =
                """
                {"success":true,"data":{"date":"2026-10-21","goalReady":true,"targetKcal":2100.5,"intakeKcal":2101,
                "remainingKcal":-0.5,"asOf":"2026-10-21T12:05:00+09:00"},"error":null}
                """.trimIndent()
            val bodies = ArrayDeque(listOf(over, exact))
            val coaching =
                FakeCoachingService {
                    Response.success(
                        NetworkJson.decodeFromString<ApiResponseDailySummaryResponse>(bodies.removeFirst()),
                    )
                }
            val repository = DefaultHomeRepository(FakeGrowthService { error("부르지 않는다") }, coaching, lunchTime)

            val first = repository.loadTodayCalorie()
            assertEquals(2100, first.targetKcal)
            assertEquals(-200, first.remainingKcal)

            val second = repository.loadTodayCalorie()
            assertEquals(2101, second.targetKcal)
            assertEquals(0, second.remainingKcal)
        }

    @Test
    fun goalNotReadyKeepsIntake() =
        runTest {
            val body =
                """
                {"success":true,"data":{"date":"2026-10-21","goalReady":false,"targetKcal":null,"intakeKcal":300,
                "remainingKcal":null,"asOf":"2026-10-21T12:05:00+09:00"},"error":null}
                """.trimIndent()
            val coaching = FakeCoachingService { Response.success(NetworkJson.decodeFromString<ApiResponseDailySummaryResponse>(body)) }
            val repository = DefaultHomeRepository(FakeGrowthService { error("부르지 않는다") }, coaching, lunchTime)

            val calorie = repository.loadTodayCalorie()

            assertEquals(false, calorie.goalReady)
            assertNull(calorie.targetKcal)
            assertNull(calorie.remainingKcal)
            assertEquals(300, calorie.intakeKcal)
        }

    @Test
    fun calorieErrorsPropagate() =
        runTest {
            val offline =
                DefaultHomeRepository(FakeGrowthService { error("부르지 않는다") }, FakeCoachingService { throw IOException("연결 끊김") }, lunchTime)
            assertEquals(ApiException.NETWORK, expectApiException { offline.loadTodayCalorie() }.code)

            val body = """{"success":false,"data":null,"error":{"code":"INTERNAL_ERROR","message":"서버 오류"}}"""
            val serverDown =
                DefaultHomeRepository(
                    FakeGrowthService { error("부르지 않는다") },
                    FakeCoachingService { Response.error(500, body.toResponseBody("application/json".toMediaType())) },
                    lunchTime,
                )
            val serverError = expectApiException { serverDown.loadTodayCalorie() }
            assertEquals(500, serverError.status)
            assertEquals("INTERNAL_ERROR", serverError.code)
        }

    @Test
    fun mapsLastMealStatesAndNutritionForKoreanToday() =
        runTest {
            val clock = Clock.fixed(Instant.parse("2026-11-03T15:30:00Z"), ZoneOffset.UTC)
            val coaching = FakeCoachingService { error("daily summary is not called") }
            val repository = DefaultHomeRepository(FakeGrowthService { error("growth is not called") }, coaching, clock)
            val food = """{"foodId":42,"foodName":"김밥","grams":250,"count":null,
            "nutrition":{"kcal":350,"carbohydrateG":50.0,"proteinG":12.5,"fatG":10.0},
            "nutritionPer100g":{"kcal":140.0,"carbohydrateG":20.0,"proteinG":5.0,"fatG":4.0}}"""
            for (status in LastMealStatus.entries) {
                for (hidden in listOf(false, true)) {
                    val hasFood = status == LastMealStatus.RECOMMENDED
                    coaching.lastMealBody = """{"success":true,"data":{"status":"$status","hidden":$hidden,
                    "food":${if (hasFood) food else "null"},"reason":${if (hasFood) "\"부족한 영양 보충\"" else "null"},
                    "basis":null,"asOf":"2026-11-04T00:30:00+09:00",
                    "foods":${if (hasFood) "[$food]" else "[]"},"lightDinner":false,"shortfalls":[],"insufficient":false,
                    "pages":[],"refreshRemaining":2,"refreshing":false},"error":null}"""
                    val result = repository.loadLastMeal()
                    assertEquals(status, result.status)
                    assertEquals(hidden, result.hidden)
                    if (hasFood) {
                        val mapped = requireNotNull(result.food)
                        assertEquals(42L, mapped.id)
                        assertEquals("김밥", mapped.name)
                        assertEquals(250, mapped.grams)
                        assertEquals("부족한 영양 보충", result.reason)
                        assertEquals(
                            listOf("350", "50.0", "12.5", "10.0"),
                            listOf(
                                mapped.nutrition.kcal,
                                mapped.nutrition.carbohydrateG,
                                mapped.nutrition.proteinG,
                                mapped.nutrition.fatG,
                            ).map { it.toPlainString() },
                        )
                        assertEquals(
                            listOf("140.0", "20.0", "5.0", "4.0"),
                            listOf(
                                mapped.nutritionPer100g.kcal,
                                mapped.nutritionPer100g.carbohydrateG,
                                mapped.nutritionPer100g.proteinG,
                                mapped.nutritionPer100g.fatG,
                            ).map {
                                it.toPlainString()
                            },
                        )
                    } else {
                        assertNull(result.food)
                        assertNull(result.reason)
                    }
                }
            }
            assertEquals(List(8) { "2026-11-04" }, coaching.lastMealDates)
        }

    /** 조합 두 음식(개수 있음·없음)의 배치 장과 다시 추천 장 하나, 다시 추천 상태 필드 */
    private val pagedLastMealBody =
        """
        {"success":true,"data":{"status":"RECOMMENDED","hidden":false,
        "food":{"foodId":42,"foodName":"김밥","grams":250,"count":null,
        "nutrition":{"kcal":350,"carbohydrateG":50.0,"proteinG":12.5,"fatG":10.0},
        "nutritionPer100g":{"kcal":140.0,"carbohydrateG":20.0,"proteinG":5.0,"fatG":4.0}},
        "reason":"부족한 영양 보충","basis":null,"asOf":"2026-11-14T18:30:00+09:00",
        "foods":[],"lightDinner":false,"shortfalls":[],"insufficient":false,
        "pages":[
          {"createdAt":"2026-11-14T17:00:00+09:00","reason":"부족한 영양 보충",
           "basis":{"targetKcal":1850,"intakeKcal":1240,"deficientNutrients":["PROTEIN"]},
           "food":{"foodId":42,"foodName":"김밥","grams":250,"count":null,
             "nutrition":{"kcal":350,"carbohydrateG":50.0,"proteinG":12.5,"fatG":10.0},
             "nutritionPer100g":{"kcal":140.0,"carbohydrateG":20.0,"proteinG":5.0,"fatG":4.0}},
           "foods":[
             {"foodId":42,"foodName":"김밥","grams":250,"count":null,
              "nutrition":{"kcal":350,"carbohydrateG":50.0,"proteinG":12.5,"fatG":10.0},
              "nutritionPer100g":{"kcal":140.0,"carbohydrateG":20.0,"proteinG":5.0,"fatG":4.0}},
             {"foodId":7,"foodName":"삶은 달걀","grams":100,"count":2,
              "nutrition":{"kcal":150,"carbohydrateG":1.0,"proteinG":12.0,"fatG":10.0},
              "nutritionPer100g":{"kcal":150.0,"carbohydrateG":1.0,"proteinG":12.0,"fatG":10.0}}],
           "lightDinner":false,"shortfalls":[],"insufficient":false},
          {"createdAt":"2026-11-14T18:10:00+09:00","reason":"가벼운 저녁",
           "basis":{"targetKcal":1850,"intakeKcal":1600,"deficientNutrients":[]},
           "food":{"foodId":9,"foodName":"두부","grams":150,"count":null,
             "nutrition":{"kcal":120,"carbohydrateG":3.0,"proteinG":12.0,"fatG":7.0},
             "nutritionPer100g":{"kcal":80.0,"carbohydrateG":2.0,"proteinG":8.0,"fatG":4.7}},
           "foods":[
             {"foodId":9,"foodName":"두부","grams":150,"count":null,
              "nutrition":{"kcal":120,"carbohydrateG":3.0,"proteinG":12.0,"fatG":7.0},
              "nutritionPer100g":{"kcal":80.0,"carbohydrateG":2.0,"proteinG":8.0,"fatG":4.7}}],
           "lightDinner":true,"shortfalls":[{"nutrient":"PROTEIN","grams":8.5}],"insufficient":true}],
        "refreshRemaining":1,"refreshing":false,"lastRefreshResult":"SUGGESTED","refreshBlockedReason":null},"error":null}
        """.trimIndent()

    // 조합(여러 음식)과 다시 추천 장, 다시 추천 상태를 옮긴다. 카드를 거두는 시각은 첫 장 + 5시간이다
    @Test
    fun mapsLastMealPagesFoodsAndRefreshState() =
        runTest {
            val coaching = FakeCoachingService { error("daily summary is not called") }
            coaching.lastMealBody = pagedLastMealBody
            val clock = Clock.fixed(Instant.parse("2026-11-14T09:30:00Z"), ZoneOffset.UTC)
            val repository = DefaultHomeRepository(FakeGrowthService { error("growth is not called") }, coaching, clock)

            val result = repository.loadLastMeal()

            assertEquals(LocalDate.parse("2026-11-14"), result.date)
            assertEquals(listOf("2026-11-14"), coaching.lastMealDates)
            assertEquals("김밥", result.food?.name)
            assertEquals(1, result.refreshRemaining)
            assertEquals(false, result.refreshing)
            assertEquals(LastMealRefreshResult.SUGGESTED, result.lastRefreshResult)
            assertNull(result.refreshBlockedReason)
            assertEquals(2, result.pages.size)

            val batch = result.pages[0]
            assertEquals(Instant.parse("2026-11-14T08:00:00Z"), batch.createdAt)
            assertEquals(listOf("김밥", "삶은 달걀"), batch.foods.map { it.name })
            assertEquals(listOf(null, 2), batch.foods.map { it.count })
            assertEquals(listOf(42L, 7L), batch.foods.map { it.id })
            assertEquals(listOf(250, 100), batch.foods.map { it.grams })
            assertEquals(
                "12.0",
                batch.foods[1]
                    .nutrition.proteinG
                    .toPlainString(),
            )
            assertEquals(
                "150.0",
                batch.foods[1]
                    .nutritionPer100g.kcal
                    .toPlainString(),
            )
            assertEquals(0, BigDecimal("500").compareTo(batch.totalKcal))
            assertEquals("부족한 영양 보충", batch.reason)
            assertEquals(false, batch.lightDinner)
            assertEquals(false, batch.insufficient)

            val refreshed = result.pages[1]
            assertEquals(Instant.parse("2026-11-14T09:10:00Z"), refreshed.createdAt)
            assertEquals(listOf("두부"), refreshed.foods.map { it.name })
            assertEquals(true, refreshed.lightDinner)
            assertEquals(true, refreshed.insufficient)
            assertEquals(LastMealNutrient.PROTEIN, refreshed.shortfalls.single().nutrient)
            assertEquals(
                "8.5",
                refreshed.shortfalls
                    .single()
                    .grams
                    .toPlainString(),
            )

            assertEquals(Instant.parse("2026-11-14T13:00:00Z"), result.expiresAt)
            assertEquals(true, result.isVisibleAt(clock.instant()))
        }

    // 다시 추천은 받은 날짜로 POST를 보내고, 202 본문(접수 직후 상태)을 같은 모양으로 옮긴다. 거절은 코드로 던진다
    @Test
    fun refreshLastMealPostsDateAndMapsAcceptedOrRejected() =
        runTest {
            val coaching = FakeCoachingService { error("daily summary is not called") }
            val repository = DefaultHomeRepository(FakeGrowthService { error("growth is not called") }, coaching, lunchTime)
            coaching.refreshBody =
                pagedLastMealBody
                    .replace(""""refreshing":false""", """"refreshing":true""")
                    .replace(""""refreshBlockedReason":null""", """"refreshBlockedReason":"NO_REMAINING"""")
                    .replace(""""lastRefreshResult":"SUGGESTED"""", """"lastRefreshResult":"AI_FAILED"""")

            val accepted = repository.refreshLastMeal(LocalDate.parse("2026-11-14"))

            assertEquals(listOf("2026-11-14"), coaching.refreshDates)
            assertEquals(true, accepted.refreshing)
            assertEquals(LastMealRefreshResult.AI_FAILED, accepted.lastRefreshResult)
            assertEquals(LastMealRefreshBlockedReason.NO_REMAINING, accepted.refreshBlockedReason)
            assertEquals(2, accepted.pages.size)
            assertEquals(LocalDate.parse("2026-11-14"), accepted.date)

            for (code in listOf("LAST_MEAL_REFRESH_IN_PROGRESS", "LAST_MEAL_REFRESH_UNAVAILABLE")) {
                coaching.refreshErrorBody = """{"success":false,"data":null,"error":{"code":"$code","message":"거절"}}"""
                val error = expectApiException { repository.refreshLastMeal(LocalDate.parse("2026-11-14")) }
                assertEquals(409, error.status)
                assertEquals(code, error.code)
            }

            // 진행 확인은 오늘이 아니라 받은 날짜를 읽는다
            coaching.lastMealBody = pagedLastMealBody
            repository.loadLastMeal(LocalDate.parse("2026-11-14"))
            assertEquals(listOf("2026-11-14"), coaching.lastMealDates)
        }

    // S15P31E101-577 T3. 계획 조회에서 재계산 대기만 읽는다
    @Test
    fun loadsRecalcPending() =
        runTest {
            val coaching = FakeCoachingService { error("부르지 않는다") }
            coaching.planBody =
                """{"success":true,"data":{"targetKcal":1600.0,"carbRatio":40.0,"proteinRatio":35.0,"fatRatio":25.0,
                "startedOn":"2026-11-09","recalcPending":true}}"""
            val repository = DefaultHomeRepository(FakeGrowthService { error("부르지 않는다") }, coaching, lunchTime)

            assertEquals(true, repository.loadRecalcPending())
        }

    // S15P31E101-601 T19. 받은 시각이 가장 늦은 뱃지를 요약 시트의 새 뱃지로 쓴다
    @Test
    fun streaksCarryRecentBadge() =
        runTest {
            val badges =
                listOf(
                    "DIET_3" to "\"2026-10-15T09:00:00+09:00\"",
                    "DIET_7" to "\"2026-10-20T21:30:00+09:00\"",
                    "WORKOUT_1" to "null",
                ).joinToString(",") { (code, earnedAt) ->
                    """{"code":"$code","name":"이름 $code","description":"설명","category":"DIET",
                    "conditionKind":"STREAK_DAYS","threshold":3,"earnedAt":$earnedAt}"""
                }
            val body = ongoingBody.replace("\"badges\":[]", "\"badges\":[$badges]")
            val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(body)
            val repository = DefaultHomeRepository(FakeGrowthService { Response.success(response) }, unusedCoaching, lunchTime)

            val streaks = repository.loadStreaks()

            assertEquals(HomeBadge("이름 DIET_7", Instant.parse("2026-10-20T12:30:00Z")), streaks.recentBadge)
            assertEquals(2, streaks.earnedBadgeCount)
        }

    /** 서버 뱃지 한 개의 JSON. [earned]이면 받은 시각을 넣는다 */
    private fun badgeJson(
        code: String,
        category: String,
        conditionKind: String,
        threshold: Int,
        earned: Boolean,
    ): String {
        val earnedAt = if (earned) "\"2026-10-15T09:00:00+09:00\"" else "null"
        return """{"code":"$code","name":"이름 $code","description":"설명","category":"$category",
            "conditionKind":"$conditionKind","threshold":$threshold,"earnedAt":$earnedAt}"""
    }

    private fun dietStreak(
        threshold: Int,
        earned: Boolean,
    ) = badgeJson("DIET_STREAK_$threshold", "DIET", "STREAK_DAYS", threshold, earned)

    private suspend fun streaksWith(
        dietDays: Int,
        badges: List<String>,
    ): HomeStreaks {
        val body =
            ongoingBody
                .replace("\"currentDays\":7", "\"currentDays\":$dietDays")
                .replace("\"badges\":[]", "\"badges\":[${badges.joinToString(",")}]")
        val response = NetworkJson.decodeFromString<ApiResponseGrowthSummaryResponse>(body)
        return DefaultHomeRepository(FakeGrowthService { Response.success(response) }, unusedCoaching, lunchTime).loadStreaks()
    }

    // S15P31E101-602 T1. 받지 않은 식단 스트릭 뱃지 가운데 문턱이 가장 낮은 것과 남은 날. 첫 식사 뱃지는 고르지 않는다
    @Test
    fun nextDietBadgeIsLowestUnearnedStreak() =
        runTest {
            val streaks =
                streaksWith(
                    12,
                    listOf(
                        badgeJson("DIET_FIRST_RECORD", "DIET", "FIRST_RECORD", 1, earned = false),
                        dietStreak(3, earned = true),
                        dietStreak(7, earned = true),
                        dietStreak(30, earned = false),
                        dietStreak(100, earned = false),
                    ),
                )

            assertEquals(HomeNextBadge("이름 DIET_STREAK_30", 18), streaks.nextDietBadge)
        }

    // S15P31E101-602 T2. 문턱에 닿았지만 아직 받지 않았으면 지급 대기라 남은 날을 두지 않는다
    @Test
    fun nextDietBadgeWaitingForAwardHasNoRemaining() =
        runTest {
            val streaks = streaksWith(30, listOf(dietStreak(7, earned = true), dietStreak(30, earned = false)))

            assertEquals(HomeNextBadge("이름 DIET_STREAK_30", null), streaks.nextDietBadge)
        }

    // S15P31E101-602 T3. 식단 스트릭 뱃지를 모두 받았으면 다음 뱃지가 없다
    @Test
    fun nextDietBadgeAbsentWhenAllEarned() =
        runTest {
            val streaks = streaksWith(104, listOf(3, 7, 30, 100).map { dietStreak(it, earned = true) })

            assertNull(streaks.nextDietBadge)
        }

    // S15P31E101-602 T4. 첫 기록·운동·PR 뱃지는 받지 않았어도 다음 식단 뱃지가 아니다
    @Test
    fun nextDietBadgeIgnoresOtherBadges() =
        runTest {
            val streaks =
                streaksWith(
                    5,
                    listOf(
                        dietStreak(3, earned = true),
                        badgeJson("DIET_FIRST_RECORD", "DIET", "FIRST_RECORD", 1, earned = false),
                        badgeJson("WORKOUT_STREAK_1_WEEKS", "WORKOUT", "STREAK_WEEKS", 1, earned = false),
                        badgeJson("WORKOUT_PR_1", "WORKOUT", "PR_COUNT", 1, earned = false),
                    ),
                )

            assertNull(streaks.nextDietBadge)
        }

    // S15P31E101-602 T5. 서버 순서가 바뀌어도 문턱이 가장 낮은 뱃지를 고른다
    @Test
    fun nextDietBadgeDoesNotRelyOnServerOrder() =
        runTest {
            val streaks = streaksWith(5, listOf(100, 30, 7).map { dietStreak(it, earned = false) })

            assertEquals(HomeNextBadge("이름 DIET_STREAK_7", 2), streaks.nextDietBadge)
        }

    // S15P31E101-601 T20. 최신 리포트의 주 시작일을 읽고, 리포트가 아직 없으면(404) null이다
    @Test
    fun latestReportWeek() =
        runTest {
            val found =
                FakeWeeklyReportService {
                    Response.success(
                        NetworkJson.decodeFromString(
                            """{"success":true,"data":{"weekStartDate":"2026-10-12","periodStartDate":"2026-10-12",
                            "periodEndDate":"2026-10-18","diet":{"periodDays":7,"loggedDays":5,"achievedDays":4,
                            "avgIntakeKcal":1800,"avgTargetKcal":1900,"level":"GOOD"},"nutrients":{"carbRate":null,
                            "proteinRate":null,"fatRate":null,"weakest":null},"workout":{"countedCount":null,
                            "targetCount":null,"level":"NO_GOAL"},"weight":{"firstKg":null,"lastKg":null,"changeKg":null,
                            "trend":"NO_RECORD"},"comment":{"text":"잘했어요","source":"FIXED"}}}""",
                        ),
                    )
                }
            val notFound =
                FakeWeeklyReportService {
                    Response.error(
                        404,
                        """{"success":false,"data":null,"error":{"code":"NOT_FOUND","message":"없음"}}"""
                            .toResponseBody("application/json".toMediaType()),
                    )
                }
            val growth = FakeGrowthService { error("부르지 않는다") }

            assertEquals(
                LocalDate.parse("2026-10-12"),
                DefaultHomeRepository(growth, unusedCoaching, lunchTime, found).loadLatestReportWeek(),
            )
            assertNull(DefaultHomeRepository(growth, unusedCoaching, lunchTime, notFound).loadLatestReportWeek())
        }

    private class FakeWeeklyReportService(
        private val respond: suspend () -> Response<ApiResponseWeeklyReportResponse>,
    ) : WeeklyReportService {
        override suspend fun getLatestWeeklyReport(): Response<ApiResponseWeeklyReportResponse> = respond()

        override suspend fun getWeeklyReport(weekStartDate: String): Response<ApiResponseWeeklyReportResponse> = error("부르지 않는다")
    }

    /** 스트릭 테스트는 칼로리 요약을 부르지 않는다 */
    private val unusedCoaching = FakeCoachingService { error("부르지 않는다") }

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

    /** 부른 날짜를 [dates]에 남긴다 */
    private class FakeCoachingService(
        private val respond: suspend () -> Response<ApiResponseDailySummaryResponse>,
    ) : CoachingService {
        val dates = mutableListOf<String>()
        var weeklyBody: String? = null
        var lastMealBody: String? = null
        var planBody: String? = null
        val lastMealDates = mutableListOf<String>()
        var refreshBody: String? = null
        var refreshErrorBody: String? = null
        val refreshDates = mutableListOf<String>()

        override suspend fun refreshLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> {
            refreshDates += date
            refreshErrorBody?.let { return Response.error(409, it.toResponseBody("application/json".toMediaType())) }
            return Response.success(
                202,
                NetworkJson.decodeFromString<ApiResponseLastMealRecommendationResponse>(requireNotNull(refreshBody)),
            )
        }

        override suspend fun getLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> {
            lastMealDates += date
            return Response.success(NetworkJson.decodeFromString(requireNotNull(lastMealBody)))
        }

        override suspend fun dailySummary(date: String): Response<ApiResponseDailySummaryResponse> {
            dates += date
            return respond()
        }

        override suspend fun putWeightRecord(
            recordedOn: String,
            body: WeightRecordPutRequest,
        ): Response<ApiResponseWeightRecordResponse> = error("홈은 부르지 않는다")

        override suspend fun listWeightRecords(
            from: String,
            to: String,
        ): Response<ApiResponseWeightRecordListResponse> = error("홈은 부르지 않는다")

        override suspend fun getLatestWeightRecord(): Response<ApiResponseLatestWeightResponse> = error("홈은 부르지 않는다")

        override suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse> =
            Response.success(NetworkJson.decodeFromString(requireNotNull(planBody) { "홈은 재계산 대기 테스트에서만 부른다" }))

        override suspend fun changeCoachingPlanTarget(body: TargetChangeRequest): Response<ApiResponseCoachingPlanResponse> =
            error("홈은 부르지 않는다")

        override suspend fun chooseCoachingPlanRecalc(body: RecalcChoiceRequest): Response<ApiResponseVoid> = error("홈은 부르지 않는다")

        override suspend fun getWeeklyWorkoutGoal(): Response<ApiResponseWeeklyWorkoutGoalResponse> =
            Response.success(NetworkJson.decodeFromString(requireNotNull(weeklyBody)))

        override suspend fun putWeeklyWorkoutGoal(body: WeeklyWorkoutGoalPutRequest): Response<ApiResponseWeeklyWorkoutGoalResponse> =
            error("홈은 부르지 않는다")

        override suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse> = error("홈은 부르지 않는다")
    }
}
