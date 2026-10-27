package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseMealDetailResponse
import com.nyamnyam.core.network.service.MealDetailService
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal
import java.time.LocalDateTime

/** 플랜 S15P31E101-255의 인수 테스트 T1에서 T4까지. 서버 응답은 계약 모양의 JSON 문자열을 [NetworkJson]으로 읽어 만든다. */
class DefaultMealDetailRepositoryTest {
    @Test
    fun loadMealMapsPhotoMeal() =
        runTest {
            val body =
                """
                {
                  "success": true,
                  "data": {
                    "id": 42, "clientUuid": "b", "eatenAt": "2026-10-26T03:31:00Z", "mealType": "LUNCH",
                    "items": [
                      {
                        "foodId": 9, "foodName": "비빔밥", "grams": 300, "listed": true,
                        "nutrition": {"kcal": 560, "carbohydrateG": 86, "proteinG": 22, "fatG": 14.3},
                        "candidateRank": 1
                      },
                      {
                        "foodId": null, "foodName": "집 반찬", "grams": 0, "listed": false,
                        "nutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                        "candidateRank": null
                      }
                    ],
                    "totalNutrition": {"kcal": 560, "carbohydrateG": 86, "proteinG": 22, "fatG": 14.3},
                    "photo": {
                      "recognitionId": 7, "status": "RECOGNIZED", "photoUrl": "/api/v1/food-recognitions/7/photo", "corrected": true,
                      "candidates": [
                        {
                          "rank": 2, "foodId": null, "foodName": "모르는 국", "grams": 0,
                          "nutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                          "nutritionPer100g": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0}
                        },
                        {
                          "rank": 1, "foodId": 3, "foodName": "돌솥비빔밥", "grams": 300,
                          "nutrition": {"kcal": 620, "carbohydrateG": 90, "proteinG": 20, "fatG": 18},
                          "nutritionPer100g": {"kcal": 206.67, "carbohydrateG": 30, "proteinG": 6.67, "fatG": 6}
                        }
                      ]
                    }
                  }
                }
                """.trimIndent()
            val service =
                FakeMealDetailService(detail = { Response.success(NetworkJson.decodeFromString<ApiResponseMealDetailResponse>(body)) })

            val meal = DefaultMealDetailRepository(service).loadMeal(42)

            assertEquals(listOf(42L), service.mealRequests)
            assertEquals(42L, meal.id)
            assertEquals("LUNCH", meal.mealType)
            // UTC로 온 시각도 한국 시각으로 바꾼다
            assertEquals(LocalDateTime.of(2026, 10, 26, 12, 31), meal.eatenAt)
            assertEquals(listOf("비빔밥", "집 반찬"), meal.items.map { it.name })
            assertEquals(300, meal.items[0].grams)
            assertEquals(0, BigDecimal("14.3").compareTo(meal.items[0].nutrition!!.fatG))
            assertEquals(1, meal.items[0].candidateRank)
            // 목록 밖 음식은 0이 아니라 영양 없음이다
            assertNull(meal.items[1].grams)
            assertNull(meal.items[1].nutrition)
            assertEquals(0, BigDecimal("560").compareTo(meal.total.kcal))
            val photo = meal.photo!!
            assertEquals(7L, photo.recognitionId)
            assertEquals(RecognitionStatus.RECOGNIZED, photo.status)
            assertEquals(true, photo.corrected)
            assertEquals(listOf(1, 2), photo.candidates.map { it.rank })
            assertEquals(0, BigDecimal("620").compareTo(photo.candidates[0].nutrition!!.kcal))
            assertNull(photo.candidates[1].nutrition)
            assertNull(photo.candidates[1].grams)
        }

    @Test
    fun loadMealWithoutPhoto() =
        runTest {
            val body =
                """
                {
                  "success": true,
                  "data": {
                    "id": 5, "clientUuid": "a", "eatenAt": "2026-10-20T08:12:00+09:00", "mealType": "BREAKFAST",
                    "items": [],
                    "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                    "photo": null
                  }
                }
                """.trimIndent()
            val service =
                FakeMealDetailService(detail = { Response.success(NetworkJson.decodeFromString<ApiResponseMealDetailResponse>(body)) })

            val meal = DefaultMealDetailRepository(service).loadMeal(5)

            assertNull(meal.photo)
            assertEquals(LocalDateTime.of(2026, 10, 20, 8, 12), meal.eatenAt)
        }

    @Test
    fun notFoundThrowsApiException() =
        runTest {
            val errorBody =
                """{"success":false,"error":{"code":"NOT_FOUND","message":"없는 식사"}}"""
                    .toResponseBody("application/json".toMediaType())
            val service = FakeMealDetailService(detail = { Response.error(404, errorBody) })

            try {
                DefaultMealDetailRepository(service).loadMeal(99)
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals("NOT_FOUND", e.code)
                assertEquals(404, e.status)
            }
        }

    @Test
    fun loadPhotoReadsBytesByRecognitionId() =
        runTest {
            val bytes = byteArrayOf(1, 2, 3, 4)
            val service = FakeMealDetailService(photo = { Response.success(bytes.toResponseBody("image/jpeg".toMediaType())) })

            val loaded = DefaultMealDetailRepository(service).loadPhoto(7)

            assertEquals(listOf(7L), service.photoRequests)
            assertArrayEquals(bytes, loaded)
        }

    private class FakeMealDetailService(
        private val detail: () -> Response<ApiResponseMealDetailResponse> = { throw UnsupportedOperationException("상세를 호출하지 않는다") },
        private val photo: () -> Response<ResponseBody> = { throw UnsupportedOperationException("사진을 호출하지 않는다") },
    ) : MealDetailService {
        val mealRequests = mutableListOf<Long>()
        val photoRequests = mutableListOf<Long>()

        override suspend fun getMeal(mealId: Long): Response<ApiResponseMealDetailResponse> {
            mealRequests += mealId
            return detail()
        }

        override suspend fun getMealPhoto(recognitionId: Long): Response<ResponseBody> {
            photoRequests += recognitionId
            return photo()
        }
    }
}
