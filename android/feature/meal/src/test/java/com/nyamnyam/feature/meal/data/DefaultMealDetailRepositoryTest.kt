package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.PhotoDownloader
import com.nyamnyam.core.network.generated.model.ApiResponseMealDetailResponse
import com.nyamnyam.core.network.service.MealDetailService
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * 플랜 S15P31E101-255의 인수 테스트 T1에서 T4까지와 S15P31E101-388의 T4. 서버 응답은 계약 모양의 JSON 문자열을 [NetworkJson]으로 읽어 만든다.
 * 사진은 네트워크 없이 응답을 돌려주는 클라이언트로 [PhotoDownloader]를 만들어 받는다.
 */
class DefaultMealDetailRepositoryTest {
    @Test
    fun loadMealMapsPhotoMeal() =
        runTest {
            val body =
                """
                {
                  "success": true,
                  "data": {
                    "id": 42, "clientUuid": "b", "version": 0, "eatenAt": "2026-10-26T03:31:00Z", "mealType": "LUNCH",
                    "items": [
                      {
                        "foodId": 9, "foodName": "비빔밥", "grams": 300, "listed": true,
                        "nutrition": {"kcal": 560, "carbohydrateG": 86, "proteinG": 22, "fatG": 14.3},
                        "candidateRegionNo": 1, "candidateRank": 1
                      },
                      {
                        "foodId": null, "foodName": "집 반찬", "grams": 0, "listed": false,
                        "nutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                        "candidateRegionNo": null, "candidateRank": null
                      }
                    ],
                    "totalNutrition": {"kcal": 560, "carbohydrateG": 86, "proteinG": 22, "fatG": 14.3},
                    "photo": {
                      "recognitionId": 7, "status": "RECOGNIZED", "photoUrl": "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/meal-photos/2026/10/a.jpeg?X-Amz-Signature=abc", "corrected": true,
                      "regions": [{"regionNo": 1, "box": null, "candidates": [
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
                      ]}]
                    }
                  }
                }
                """.trimIndent()
            val service =
                FakeMealDetailService(detail = { Response.success(NetworkJson.decodeFromString<ApiResponseMealDetailResponse>(body)) })

            val meal = repository(service).loadMeal(42)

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
                    "id": 5, "clientUuid": "a", "version": 0, "eatenAt": "2026-10-20T08:12:00+09:00", "mealType": "BREAKFAST",
                    "items": [],
                    "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                    "photo": null
                  }
                }
                """.trimIndent()
            val service =
                FakeMealDetailService(detail = { Response.success(NetworkJson.decodeFromString<ApiResponseMealDetailResponse>(body)) })

            val meal = repository(service).loadMeal(5)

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
                repository(service).loadMeal(99)
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals("NOT_FOUND", e.code)
                assertEquals(404, e.status)
            }
        }

    @Test
    fun photoUrlMapped() =
        runTest {
            val url = "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/meal-photos/2026/10/a.jpeg?X-Amz-Signature=abc"
            val withUrl = repository(FakeMealDetailService(detail = { photoMeal(photoUrl = "\"$url\"") })).loadMeal(42)
            val legacy = repository(FakeMealDetailService(detail = { photoMeal(photoUrl = "null") })).loadMeal(42)

            assertEquals(url, withUrl.photo!!.photoUrl)
            // S3로 옮기기 전의 옛 사진은 주소가 없다
            assertNull(legacy.photo!!.photoUrl)
            assertEquals(7L, legacy.photo!!.recognitionId)
        }

    @Test
    fun loadPhotoReadsBytesFromUrl() =
        runTest {
            val bytes = byteArrayOf(1, 2, 3, 4)
            val requested = mutableListOf<Request>()
            val client =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        requested += chain.request()
                        okhttp3.Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(bytes.toResponseBody("image/jpeg".toMediaType()))
                            .build()
                    }.build()
            val url = "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/meal-photos/2026/10/a.jpeg?X-Amz-Signature=abc"

            val loaded = DefaultMealDetailRepository(FakeMealDetailService(), PhotoDownloader(client)).loadPhoto(url)

            assertArrayEquals(bytes, loaded)
            assertEquals(listOf(url), requested.map { it.url.toString() })
            assertNull(requested.single().header("Authorization"))
        }

    @Test
    fun signedUrlChangesReusePhotoAcrossRepositoryInstances() =
        runTest {
            var downloads = 0
            val client =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        downloads++
                        okhttp3.Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(byteArrayOf(1, 2).toResponseBody())
                            .build()
                    }.build()
            val cache = MealPhotoCache()
            val list = DefaultMealDetailRepository(FakeMealDetailService(), PhotoDownloader(client), cache)
            val detail = DefaultMealDetailRepository(FakeMealDetailService(), PhotoDownloader(client), cache)
            val edit = DefaultMealDetailRepository(FakeMealDetailService(), PhotoDownloader(client), cache)
            val first = list.loadPhoto(42, "https://example.com/photo?signature=1")
            assertArrayEquals(first, detail.loadPhoto(42, "https://example.com/photo?signature=2"))
            assertArrayEquals(first, edit.loadPhoto(42, "https://example.com/photo?signature=3"))
            assertEquals(1, downloads)
            cache.invalidate(42)
            detail.loadPhoto(42, "https://example.com/photo?signature=4")
            assertEquals(2, downloads)
        }

    private fun repository(service: FakeMealDetailService) = DefaultMealDetailRepository(service, PhotoDownloader(OkHttpClient()))

    /** 사진 하나가 있는 상세 응답. [photoUrl]은 JSON 값 그대로다(문자열이면 따옴표 포함, 없으면 `null`) */
    private fun photoMeal(photoUrl: String): Response<ApiResponseMealDetailResponse> =
        Response.success(
            NetworkJson.decodeFromString<ApiResponseMealDetailResponse>(
                """
                {
                  "success": true,
                  "data": {
                    "id": 42, "clientUuid": "b", "version": 0, "eatenAt": "2026-10-26T12:31:00+09:00", "mealType": "LUNCH",
                    "items": [],
                    "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                    "photo": {"recognitionId": 7, "status": "FAILED", "photoUrl": $photoUrl, "corrected": null, "regions": []}
                  }
                }
                """.trimIndent(),
            ),
        )

    private class FakeMealDetailService(
        private val detail: () -> Response<ApiResponseMealDetailResponse> = { throw UnsupportedOperationException("상세를 호출하지 않는다") },
    ) : MealDetailService {
        val mealRequests = mutableListOf<Long>()

        override suspend fun getMeal(mealId: Long): Response<ApiResponseMealDetailResponse> {
            mealRequests += mealId
            return detail()
        }
    }
}
