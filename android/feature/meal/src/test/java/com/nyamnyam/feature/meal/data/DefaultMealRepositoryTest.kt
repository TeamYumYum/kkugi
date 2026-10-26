package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseDailyMealsResponse
import com.nyamnyam.core.network.generated.model.ApiResponseFoodSearchResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealResponse
import com.nyamnyam.core.network.generated.model.MealSaveRequest
import com.nyamnyam.core.network.service.MealService
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/** 플랜 S15P31E101-249의 인수 테스트 T1·T2. 서버 응답은 계약 모양의 JSON 문자열을 [NetworkJson]으로 읽어 만든다. */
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
                        "id": 41, "clientUuid": "a", "eatenAt": "2026-10-20T08:12:00+09:00", "mealType": "BREAKFAST",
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
                        "id": 42, "clientUuid": "b", "eatenAt": "2026-10-20T12:30:00+09:00", "mealType": "LUNCH",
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

            val day = DefaultMealRepository(service).loadDay(LocalDate.of(2026, 10, 20))

            assertEquals(listOf("2026-10-20"), service.requests)
            assertEquals(LocalDate.of(2026, 10, 20), day.date)
            assertEquals(listOf(41L, 42L), day.meals.map { it.id })
            assertEquals(listOf("BREAKFAST", "LUNCH"), day.meals.map { it.mealType })
            assertEquals(LocalTime.of(8, 12), day.meals[0].eatenAt)
            assertEquals(listOf("김밥", "집 반찬"), day.meals[0].foodNames)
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
                DefaultMealRepository(service).loadDay(LocalDate.of(2026, 10, 20))
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals("MEMBER_NOT_ONBOARDED", e.code)
            }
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
