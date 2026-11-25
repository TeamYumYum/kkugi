package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseCoachingPlanResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailyMealsResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseFoodSearchResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLatestWeightResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutGoalResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutHistoryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordResponse
import com.nyamnyam.core.network.generated.model.MealSaveRequest
import com.nyamnyam.core.network.generated.model.RecalcChoiceRequest
import com.nyamnyam.core.network.generated.model.TargetChangeRequest
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalPutRequest
import com.nyamnyam.core.network.generated.model.WeightRecordPutRequest
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.MealService
import com.nyamnyam.feature.meal.data.model.MacroGoals
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/**
 * 플랜 S15P31E101-249의 인수 테스트 T1·T2와 S15P31E101-383의 T1·T2·T3, 식사 목록 화면 설계 2의 음식별 kcal과 영양소 목표.
 * 서버 응답은 계약 모양의 JSON 문자열을 [NetworkJson]으로 읽어 만든다.
 */
class DefaultMealRepositoryTest {
    @Test
    fun loadDayMapsResponse() =
        runTest {
            val body =
                """
                {
                  "success": true,
                  "data": {
                    "date": "2026-10-20", "asOf": "2026-10-20T21:05:13.482+09:00",
                    "meals": [
                      {
                        "id": 41, "clientUuid": "a", "version": 0, "eatenAt": "2026-10-20T08:12:00+09:00", "mealType": "BREAKFAST",
                        "items": [
                          {
                            "foodId": 7, "foodName": "김밥", "grams": 150, "listed": true,
                            "nutrition": {"kcal": 210, "carbohydrateG": 30, "proteinG": 7.5, "fatG": 6},
                            "candidateRank": null
                          },
                          {
                            "foodId": null, "foodName": "집 반찬", "grams": 0, "listed": false,
                            "nutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                            "candidateRank": null
                          }
                        ],
                        "totalNutrition": {"kcal": 210, "carbohydrateG": 30, "proteinG": 7.5, "fatG": 6},
                        "photo": null
                      },
                      {
                        "id": 42, "clientUuid": "b", "version": 0, "eatenAt": "2026-10-20T12:30:00+09:00", "mealType": "LUNCH",
                        "items": [
                          {
                            "foodId": 9, "foodName": "비빔밥", "grams": 300, "listed": true,
                            "nutrition": {"kcal": 560, "carbohydrateG": 86, "proteinG": 22, "fatG": 14.3},
                            "candidateRank": null
                          }
                        ],
                        "totalNutrition": {"kcal": 560, "carbohydrateG": 86, "proteinG": 22, "fatG": 14.3}
                      }
                    ],
                    "totalNutrition": {"kcal": 770, "carbohydrateG": 116, "proteinG": 29.5, "fatG": 20.3}
                  }
                }
                """.trimIndent()
            val service = FakeMealService { Response.success(NetworkJson.decodeFromString<ApiResponseDailyMealsResponse>(body)) }

            val day =
                DefaultMealRepository(
                    service,
                    FakeCoachingService {
                        summary(goalReady = false, targetKcal = null)
                    },
                ).loadDay(LocalDate.of(2026, 10, 20))

            assertEquals(listOf("2026-10-20"), service.requests)
            assertEquals(LocalDate.of(2026, 10, 20), day.date)
            assertEquals(listOf(41L, 42L), day.meals.map { it.id })
            assertEquals(listOf("BREAKFAST", "LUNCH"), day.meals.map { it.mealType })
            assertEquals(LocalTime.of(8, 12), day.meals[0].eatenAt)
            assertEquals(listOf("김밥", "집 반찬"), day.meals[0].foodNames)
            // 음식 목록에 없는 음식(listed=false)은 kcal이 없다
            assertEquals(listOf("김밥", "집 반찬"), day.meals[0].foods.map { it.name })
            assertEquals(0, BigDecimal("210").compareTo(day.meals[0].foods[0].kcal))
            assertNull(day.meals[0].foods[1].kcal)
            assertEquals(0, BigDecimal("560").compareTo(day.meals[1].nutrition.kcal))
            assertEquals(0, BigDecimal("770").compareTo(day.total.kcal))
            assertEquals(0, BigDecimal("116").compareTo(day.total.carbohydrateG))
            assertEquals(0, BigDecimal("29.5").compareTo(day.total.proteinG))
            assertEquals(0, BigDecimal("20.3").compareTo(day.total.fatG))
        }

    @Test
    fun loadDayFailureThrowsApiException() =
        runTest {
            val errorBody =
                """{"success":false,"error":{"code":"MEMBER_NOT_ONBOARDED","message":"온보딩 전"}}"""
                    .toResponseBody("application/json".toMediaType())
            val service = FakeMealService { Response.error(403, errorBody) }

            try {
                DefaultMealRepository(
                    service,
                    FakeCoachingService { summary(goalReady = false, targetKcal = null) },
                ).loadDay(LocalDate.of(2026, 10, 20))
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals("MEMBER_NOT_ONBOARDED", e.code)
            }
        }

    @Test
    fun loadDayIncludesTargetKcal() =
        runTest {
            val coaching = FakeCoachingService { summary(goalReady = true, targetKcal = "1850.4") }

            val day = DefaultMealRepository(emptyDayService(), coaching).loadDay(LocalDate.of(2026, 10, 20))

            assertEquals(listOf("2026-10-20"), coaching.dates)
            assertEquals(0, BigDecimal("1850.4").compareTo(day.targetKcal))
        }

    @Test
    fun loadDayWithoutGoalHasNoTarget() =
        runTest {
            val day =
                DefaultMealRepository(emptyDayService(), FakeCoachingService { summary(goalReady = false, targetKcal = null) })
                    .loadDay(LocalDate.of(2026, 10, 20))

            assertNull(day.targetKcal)
            assertEquals(LocalDate.of(2026, 10, 20), day.date)
        }

    @Test
    fun summaryFailureKeepsMeals() =
        runTest {
            val coaching = FakeCoachingService { throw ApiException(null, ApiException.NETWORK) }

            val day = DefaultMealRepository(emptyDayService(), coaching).loadDay(LocalDate.of(2026, 10, 20))

            assertNull(day.targetKcal)
            assertEquals(LocalDate.of(2026, 10, 20), day.date)
        }

    @Test
    fun loadDayComputesMacroGoalsFromPlanRatios() =
        runTest {
            val coaching =
                FakeCoachingService(respondPlan = { plan(targetKcal = "2000", carb = "50", protein = "25", fat = "25") }) {
                    summary(goalReady = true, targetKcal = "1850")
                }

            val day = DefaultMealRepository(emptyDayService(), coaching).loadDay(LocalDate.of(2026, 10, 20))

            // 그날 목표 1850kcal: 탄수화물 1850×0.5÷4 = 231.25 → 231, 단백질 1850×0.25÷4 = 115.6 → 116, 지방 1850×0.25÷9 = 51.4 → 51
            assertEquals(MacroGoals(carbohydrateG = 231, proteinG = 116, fatG = 51), day.macroGoals)
        }

    @Test
    fun macroGoalsUsePlanTargetWithoutDayGoal() =
        runTest {
            val coaching =
                FakeCoachingService(respondPlan = { plan(targetKcal = "2000", carb = "50", protein = "25", fat = "25") }) {
                    summary(goalReady = false, targetKcal = null)
                }

            val day = DefaultMealRepository(emptyDayService(), coaching).loadDay(LocalDate.of(2026, 10, 20))

            assertNull(day.targetKcal)
            assertEquals(MacroGoals(carbohydrateG = 250, proteinG = 125, fatG = 56), day.macroGoals)
        }

    @Test
    fun planFailureKeepsMealsWithoutMacroGoals() =
        runTest {
            val coaching =
                FakeCoachingService(respondPlan = { throw ApiException(null, ApiException.NETWORK) }) {
                    summary(goalReady = true, targetKcal = "1850")
                }

            val day = DefaultMealRepository(emptyDayService(), coaching).loadDay(LocalDate.of(2026, 10, 20))

            assertNull(day.macroGoals)
            assertEquals(0, BigDecimal("1850").compareTo(day.targetKcal))
        }

    private fun plan(
        targetKcal: String,
        carb: String,
        protein: String,
        fat: String,
    ): Response<ApiResponseCoachingPlanResponse> {
        val body =
            """
            {"success": true, "data": {"targetKcal": $targetKcal, "carbRatio": $carb, "proteinRatio": $protein, "fatRatio": $fat,
              "startedOn": "2026-10-01", "recalcPending": false}}
            """.trimIndent()
        return Response.success(NetworkJson.decodeFromString<ApiResponseCoachingPlanResponse>(body))
    }

    private fun emptyDayService() =
        FakeMealService {
            val body =
                """
                {"success": true, "data": {"date": "2026-10-20", "asOf": "2026-10-20T21:05:13.482+09:00", "meals": [],
                  "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0}}}
                """.trimIndent()
            Response.success(NetworkJson.decodeFromString<ApiResponseDailyMealsResponse>(body))
        }

    private fun summary(
        goalReady: Boolean,
        targetKcal: String?,
    ): Response<ApiResponseDailySummaryResponse> {
        val body =
            """
            {"success": true, "data": {"date": "2026-10-20", "goalReady": $goalReady, "targetKcal": $targetKcal,
              "intakeKcal": 0, "remainingKcal": $targetKcal, "asOf": "2026-10-20T21:05:13.482+09:00"}}
            """.trimIndent()
        return Response.success(NetworkJson.decodeFromString<ApiResponseDailySummaryResponse>(body))
    }

    /** 부른 날짜를 [dates]에 남긴다 */
    private class FakeCoachingService(
        private val respondPlan: suspend () -> Response<ApiResponseCoachingPlanResponse> = { error("계획 응답을 정하지 않았다") },
        private val respond: suspend () -> Response<ApiResponseDailySummaryResponse>,
    ) : CoachingService {
        override suspend fun getLastMealRecommendation(
            date: String,
        ): Response<com.nyamnyam.core.network.generated.model.ApiResponseLastMealRecommendationResponse> = error("unused")

        override suspend fun refreshLastMealRecommendation(
            date: String,
        ): Response<com.nyamnyam.core.network.generated.model.ApiResponseLastMealRecommendationResponse> = error("unused")

        val dates = mutableListOf<String>()

        override suspend fun dailySummary(date: String): Response<ApiResponseDailySummaryResponse> {
            dates += date
            return respond()
        }

        override suspend fun putWeightRecord(
            recordedOn: String,
            body: WeightRecordPutRequest,
        ): Response<ApiResponseWeightRecordResponse> = error("식사 탭은 부르지 않는다")

        override suspend fun listWeightRecords(
            from: String,
            to: String,
        ): Response<ApiResponseWeightRecordListResponse> = error("식사 탭은 부르지 않는다")

        override suspend fun getLatestWeightRecord(): Response<ApiResponseLatestWeightResponse> = error("식사 탭은 부르지 않는다")

        override suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse> = respondPlan()

        override suspend fun changeCoachingPlanTarget(body: TargetChangeRequest): Response<ApiResponseCoachingPlanResponse> =
            error("식사 탭은 부르지 않는다")

        override suspend fun chooseCoachingPlanRecalc(body: RecalcChoiceRequest): Response<ApiResponseVoid> = error("식사 탭은 부르지 않는다")

        override suspend fun getWeeklyWorkoutGoal(): Response<ApiResponseWeeklyWorkoutGoalResponse> = error("식사 탭은 부르지 않는다")

        override suspend fun putWeeklyWorkoutGoal(body: WeeklyWorkoutGoalPutRequest): Response<ApiResponseWeeklyWorkoutGoalResponse> =
            error("식사 탭은 부르지 않는다")

        override suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse> = error("식사 탭은 부르지 않는다")
    }

    private class FakeMealService(
        private val respond: () -> Response<ApiResponseDailyMealsResponse>,
    ) : MealService {
        val requests = mutableListOf<String>()

        override suspend fun listMealsByDate(date: String): Response<ApiResponseDailyMealsResponse> {
            requests += date
            return respond()
        }

        override suspend fun saveMeal(request: MealSaveRequest): Response<ApiResponseMealResponse> =
            throw UnsupportedOperationException("목록 테스트에서는 저장을 호출하지 않는다")

        override suspend fun searchFoods(
            keyword: String,
            page: Int,
            size: Int,
        ): Response<ApiResponseFoodSearchResponse> = throw UnsupportedOperationException("목록 테스트에서는 검색을 호출하지 않는다")
    }
}
