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
            "id": 42, "clientUuid": "uuid", "version": 3, "eatenAt": "2026-10-26T03:30:00Z", "mealType": "LUNCH",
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
            assertEquals(3L, meal.version)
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
                {"success": true, "data": {"id": 42, "clientUuid": "uuid", "version": 4, "eatenAt": "2026-10-26T12:00:00+09:00",
                  "mealType": "DINNER", "items": [], "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0}}}
                """.trimIndent()
            val service = FakeService(changeMeal = Response.success(NetworkJson.decodeFromString<ApiResponseChangedMealResponse>(changed)))
            val cache = MealPhotoCache()
            cache.load(42) { byteArrayOf(1) }
            val newVersion =
                DefaultMealMutationRepository(service, cache).change(
                    42,
                    3,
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
                    "key-1",
                )

            assertEquals("성공 응답의 새 버전을 돌려준다", 4L, newVersion)
            assertEquals(2, cache.load(42) { byteArrayOf(2) }.single().toInt())
            val (mealId, request) = service.changes.single()
            assertEquals(42L, mealId)
            assertEquals("If-Match는 회원이 본 버전의 ETag다", "\"3\"", service.ifMatches.single())
            assertEquals("key-1", service.idempotencyKeys.single())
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
            DefaultMealMutationRepository(ok, cache).delete(42, 7, "key-d")
            assertEquals(2, cache.load(42) { byteArrayOf(2) }.single().toInt())
            assertEquals(listOf(42L), ok.deletes)
            assertEquals(listOf("\"7\""), ok.ifMatches)
            assertEquals(listOf("key-d"), ok.idempotencyKeys)

            val locked =
                FakeService(
                    deleteMeal =
                        Response.error(
                            409,
                            """{"success":false,"error":{"code":"MEAL_PAST_DAY_LOCKED","message":"지난 날짜"}}""".toResponseBody(),
                        ),
                )
            val error = runCatching { DefaultMealMutationRepository(locked, cache).delete(42, 7, "key-d") }.exceptionOrNull()
            assertEquals(2, cache.load(42) { error("failed deletion keeps photo") }.single().toInt())
            assertTrue(error is ApiException)
            assertEquals("MEAL_PAST_DAY_LOCKED", (error as ApiException).code)
        }

    @Test
    fun versionConflictRefetchesLatestMealWithoutOverwriting() =
        runTest {
            val latest = detail.replace("\"version\": 3", "\"version\": 5")
            val service =
                FakeService(
                    getMeal = Response.success(NetworkJson.decodeFromString<ApiResponseMealDetailResponse>(latest)),
                    changeMeal = Response.error(409, VERSION_CONFLICT.toResponseBody()),
                    deleteMeal = Response.error(409, VERSION_CONFLICT.toResponseBody()),
                )
            val repository = DefaultMealMutationRepository(service)

            val changeError = runCatching { repository.change(42, 3, INPUT, "key-1") }.exceptionOrNull()
            val deleteError = runCatching { repository.delete(42, 3, "key-2") }.exceptionOrNull()

            assertTrue(changeError is MealVersionConflictException)
            assertEquals("최신 식사를 다시 읽어 담는다", 5L, (changeError as MealVersionConflictException).latest!!.version)
            assertTrue(deleteError is MealVersionConflictException)
            assertEquals(5L, (deleteError as MealVersionConflictException).latest!!.version)
            assertEquals("충돌마다 한 번씩만 다시 읽는다", 2, service.gets)
            assertEquals("스스로 다시 보내지 않는다", 1, service.changes.size)
            assertEquals(1, service.deletes.size)
        }

    @Test
    fun versionConflictOnDeletedMealBecomesNotFound() =
        runTest {
            val service =
                FakeService(
                    getMeal = Response.error(404, """{"success":false,"error":{"code":"NOT_FOUND","message":"없음"}}""".toResponseBody()),
                    changeMeal = Response.error(409, VERSION_CONFLICT.toResponseBody()),
                )

            val error = runCatching { DefaultMealMutationRepository(service).change(42, 3, INPUT, "key-1") }.exceptionOrNull()

            assertTrue(error is ApiException)
            assertEquals("다시 읽었더니 지워졌으면 NOT_FOUND로 알린다", "NOT_FOUND", (error as ApiException).code)
        }

    @Test
    fun versionConflictWithoutLatestWhenRefetchFails() =
        runTest {
            val service =
                FakeService(
                    getMeal = Response.error(500, "".toResponseBody()),
                    changeMeal = Response.error(409, VERSION_CONFLICT.toResponseBody()),
                )

            val error = runCatching { DefaultMealMutationRepository(service).change(42, 3, INPUT, "key-1") }.exceptionOrNull()

            assertTrue(error is MealVersionConflictException)
            assertNull((error as MealVersionConflictException).latest)
        }

    private class FakeService(
        private val getMeal: Response<ApiResponseMealDetailResponse>? = null,
        private val changeMeal: Response<ApiResponseChangedMealResponse>? = null,
        private val deleteMeal: Response<ApiResponseVoid>? = null,
    ) : MealMutationService {
        val changes = mutableListOf<Pair<Long, MealChangeRequest>>()
        val deletes = mutableListOf<Long>()
        val ifMatches = mutableListOf<String>()
        val idempotencyKeys = mutableListOf<String?>()
        var gets = 0

        override suspend fun getMeal(mealId: Long): Response<ApiResponseMealDetailResponse> {
            gets++
            return checkNotNull(getMeal)
        }

        override suspend fun changeMeal(
            mealId: Long,
            ifMatch: String,
            idempotencyKey: String?,
            request: MealChangeRequest,
        ): Response<ApiResponseChangedMealResponse> {
            changes += mealId to request
            ifMatches += ifMatch
            idempotencyKeys += idempotencyKey
            return checkNotNull(changeMeal)
        }

        override suspend fun deleteMeal(
            mealId: Long,
            ifMatch: String,
            idempotencyKey: String?,
        ): Response<ApiResponseVoid> {
            deletes += mealId
            ifMatches += ifMatch
            idempotencyKeys += idempotencyKey
            return checkNotNull(deleteMeal)
        }
    }

    private companion object {
        val INPUT =
            MealChangeInput(
                eatenAt = "2026-10-26T12:00+09:00",
                mealType = "LUNCH",
                items = listOf(MealChangeItem(foodId = 7, grams = 250)),
            )
        const val VERSION_CONFLICT =
            """{"success":false,"data":{"version":5,"deleted":false,"meal":null},"error":{"code":"MEAL_VERSION_CONFLICT","message":"버전"}}"""
    }
}
