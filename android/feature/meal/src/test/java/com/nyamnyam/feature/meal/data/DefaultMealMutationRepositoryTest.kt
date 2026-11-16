package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseChangedMealResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealDetailResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.MealChangeRequest
import com.nyamnyam.core.network.service.MealMutationService
import com.nyamnyam.feature.meal.data.model.MealChangeInput
import com.nyamnyam.feature.meal.data.model.MealChangeItem
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal
import java.time.LocalDateTime

class DefaultMealMutationRepositoryTest {
    private val detail =
        """
        {
          "success": true,
          "data": {
            "id": 42, "clientUuid": "uuid", "eatenAt": "2026-10-26T03:30:00Z", "mealType": "LUNCH",
            "items": [
              {
                "foodId": 7, "foodName": "비빔밥", "grams": 300, "listed": true,
                "nutrition": {"kcal": 560, "carbohydrateG": 80.1, "proteinG": 18, "fatG": 15},
                "candidateRegionNo": 1, "candidateRank": 2
              },
              {
                "foodId": null, "foodName": "집 반찬", "grams": 0, "listed": false,
                "nutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                "candidateRegionNo": 1, "candidateRank": 1
              }
            ],
            "totalNutrition": {"kcal": 560, "carbohydrateG": 80.1, "proteinG": 18, "fatG": 15},
            "photo": null
          }
        }
        """.trimIndent()

    @Test
    fun loadMapsListedDirectAndCandidateRank() =
        runTest {
            val service = FakeService(getMeal = Response.success(NetworkJson.decodeFromString<ApiResponseMealDetailResponse>(detail)))
            val meal = DefaultMealMutationRepository(service).load(42)

            assertEquals(LocalDateTime.parse("2026-10-26T12:30:00"), meal.eatenAt)
            assertEquals("LUNCH", meal.mealType)
            val (listed, direct) = meal.items
            assertEquals(7L, listed.foodId)
            assertEquals(300, listed.grams)
            assertEquals(1, listed.candidateRegionNo)
            assertEquals(2, listed.candidateRank)
            assertEquals(BigDecimal("80.1"), listed.nutrition!!.carbohydrateG)
            assertNull(direct.foodId)
            assertNull(direct.grams)
            // 직접 입력 음식의 0은 "영양 없음"이므로 숫자로 옮기지 않는다
            assertNull(direct.nutrition)
            assertEquals(1, direct.candidateRank)
        }

    @Test
    fun changeSendsOnlyAllowedFields() =
        runTest {
            val changed =
                """
                {"success": true, "data": {"id": 42, "clientUuid": "uuid", "eatenAt": "2026-10-26T12:00:00+09:00",
                  "mealType": "DINNER", "items": [], "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0}}}
                """.trimIndent()
            val service = FakeService(changeMeal = Response.success(NetworkJson.decodeFromString<ApiResponseChangedMealResponse>(changed)))
            val cache = MealPhotoCache()
            cache.load(42) { byteArrayOf(1) }
            DefaultMealMutationRepository(service, cache).change(
                42,
                MealChangeInput(
                    eatenAt = "2026-10-26T12:00+09:00",
                    mealType = "DINNER",
                    items =
                        listOf(
                            MealChangeItem(foodId = 7, grams = 250, candidateRegionNo = 1, candidateRank = 2),
                            MealChangeItem(foodName = "집 반찬"),
                            MealChangeItem(foodId = 11, grams = 100),
                        ),
                ),
            )

            assertEquals(2, cache.load(42) { byteArrayOf(2) }.single().toInt())
            val (mealId, request) = service.changes.single()
            assertEquals(42L, mealId)
            assertEquals(MealChangeRequest.MealType.DINNER, request.mealType)
            assertEquals("2026-10-26T12:00+09:00", request.eatenAt)
            val items = NetworkJson.encodeToJsonElement(MealChangeRequest.serializer(), request).jsonObject["items"]!!.jsonArray

            fun keys(index: Int) = items[index].jsonObject.filterValues { it.toString() != "null" }.keys
            assertEquals(setOf("foodId", "grams", "candidateRegionNo", "candidateRank"), keys(0))
            assertEquals(setOf("foodName"), keys(1))
            assertEquals(setOf("foodId", "grams"), keys(2))
        }

    @Test
    fun deleteAndErrorsBecomeApiException() =
        runTest {
            val ok =
                FakeService(
                    deleteMeal = Response.success(NetworkJson.decodeFromString<ApiResponseVoid>("""{"success":true,"data":null}""")),
                )
            val cache = MealPhotoCache()
            cache.load(42) { byteArrayOf(1) }
            DefaultMealMutationRepository(ok, cache).delete(42)
            assertEquals(2, cache.load(42) { byteArrayOf(2) }.single().toInt())
            assertEquals(listOf(42L), ok.deletes)

            val locked =
                FakeService(
                    deleteMeal =
                        Response.error(
                            409,
                            """{"success":false,"error":{"code":"MEAL_PAST_DAY_LOCKED","message":"지난 날짜"}}""".toResponseBody(),
                        ),
                )
            val error = runCatching { DefaultMealMutationRepository(locked, cache).delete(42) }.exceptionOrNull()
            assertEquals(2, cache.load(42) { error("failed deletion keeps photo") }.single().toInt())
            assertTrue(error is ApiException)
            assertEquals("MEAL_PAST_DAY_LOCKED", (error as ApiException).code)
        }

    private class FakeService(
        private val getMeal: Response<ApiResponseMealDetailResponse>? = null,
        private val changeMeal: Response<ApiResponseChangedMealResponse>? = null,
        private val deleteMeal: Response<ApiResponseVoid>? = null,
    ) : MealMutationService {
        val changes = mutableListOf<Pair<Long, MealChangeRequest>>()
        val deletes = mutableListOf<Long>()

        override suspend fun getMeal(mealId: Long) = checkNotNull(getMeal)

        override suspend fun changeMeal(
            mealId: Long,
            request: MealChangeRequest,
        ): Response<ApiResponseChangedMealResponse> {
            changes += mealId to request
            return checkNotNull(changeMeal)
        }

        override suspend fun deleteMeal(mealId: Long): Response<ApiResponseVoid> {
            deletes += mealId
            return checkNotNull(deleteMeal)
        }
    }
}
