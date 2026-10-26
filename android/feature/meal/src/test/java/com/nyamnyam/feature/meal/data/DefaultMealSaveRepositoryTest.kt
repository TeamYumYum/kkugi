package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseFoodSearchResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealResponse
import com.nyamnyam.core.network.generated.model.MealSaveRequest
import com.nyamnyam.core.network.service.MealService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal

class DefaultMealSaveRepositoryTest {
    @Test
    fun saveMappedDraft() =
        runTest {
            val body =
                """
                {
                  "success": true,
                  "data": {
                    "id": 42, "clientUuid": "demo-uuid", "clientRevision": 1,
                    "eatenAt": "2026-10-26T12:30:00+09:00", "mealType": "LUNCH",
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
                    "totalNutrition": {"kcal": 210, "carbohydrateG": 30, "proteinG": 7.5, "fatG": 6}
                  }
                }
                """.trimIndent()
            val service = FakeMealService(Response.success(NetworkJson.decodeFromString<ApiResponseMealResponse>(body)))
            val input =
                MealSaveInput(
                    clientUuid = "demo-uuid",
                    clientRevision = 1,
                    eatenAt = "2026-10-26T12:30+09:00",
                    mealType = "LUNCH",
                    items = listOf(MealSaveItem(foodId = 7, grams = 150), MealSaveItem(foodName = "집 반찬")),
                )

            val saved = DefaultMealSaveRepository(service).save(input)
            val request = service.request!!
            assertEquals("demo-uuid", request.clientUuid)
            assertEquals(1, request.clientRevision)
            assertEquals("2026-10-26T12:30+09:00", request.eatenAt)
            assertEquals(MealSaveRequest.MealType.LUNCH, request.mealType)
            assertEquals(7L, request.items[0].foodId)
            assertEquals(150, request.items[0].grams)
            assertNull(request.items[0].foodName)
            assertNull(request.items[1].foodId)
            assertNull(request.items[1].grams)
            assertEquals("집 반찬", request.items[1].foodName)
            assertEquals(42L, saved.id)
            assertEquals(listOf("김밥", "집 반찬"), saved.foodNames)
            assertEquals(0, BigDecimal("210").compareTo(saved.totalKcal))
        }

    private class FakeMealService(
        private val response: Response<ApiResponseMealResponse>,
    ) : MealService {
        var request: MealSaveRequest? = null

        override suspend fun saveMeal(request: MealSaveRequest): Response<ApiResponseMealResponse> {
            this.request = request
            return response
        }

        override suspend fun searchFoods(
            keyword: String,
            page: Int,
            size: Int,
        ): Response<ApiResponseFoodSearchResponse> = throw UnsupportedOperationException()

        override suspend fun listMealsByDate(date: String) = throw UnsupportedOperationException("저장 테스트에서는 날짜별 목록을 호출하지 않는다")
    }
}
