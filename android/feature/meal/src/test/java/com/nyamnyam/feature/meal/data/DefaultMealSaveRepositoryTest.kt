package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.badge.ShownBadgeStore
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseFoodSearchResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealResponse
import com.nyamnyam.core.network.generated.model.MealSaveRequest
import com.nyamnyam.core.network.service.MealService
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal

class DefaultMealSaveRepositoryTest {
    @Test
    fun cardFlagIsSerializedOnlyWhenRequested() =
        runTest {
            val body =
                """
                {"success":true,"data":{"id":42,"clientUuid":"u","version":0,"clientRevision":1,
                  "eatenAt":"2026-11-17T11:00:00+09:00","mealType":"LUNCH","items":[],
                  "totalNutrition":{"kcal":0,"carbohydrateG":0,"proteinG":0,"fatG":0},"newBadges":[]}}
                """.trimIndent()
            val service = FakeMealService(Response.success(NetworkJson.decodeFromString<ApiResponseMealResponse>(body)))
            val repository = DefaultMealSaveRepository(service, shownBadges)
            val input = MealSaveInput("u", 1, "2026-11-17T11:00:00+09:00", "LUNCH", listOf(MealSaveItem(foodName = "김밥")))
            for (card in listOf(true, false)) {
                repository.save(input.copy(fromLastMealCard = card))
                val json =
                    NetworkJson
                        .parseToJsonElement(
                            NetworkJson.encodeToString(MealSaveRequest.serializer(), service.request!!),
                        ).jsonObject
                if (card) {
                    assertEquals("true", json.getValue("fromLastMealCard").jsonPrimitive.content)
                } else {
                    assertTrue(json["fromLastMealCard"] == null || json["fromLastMealCard"]?.jsonPrimitive?.content == "false")
                }
            }
            repository.save(input.copy(photoRecognitionId = 42))
            assertEquals(false, service.request!!.fromLastMealCard)
        }

    @Test
    fun saveMappedDraft() =
        runTest {
            val body =
                """
                {
                  "success": true,
                  "data": {
                    "id": 42, "clientUuid": "demo-uuid", "version": 0, "clientRevision": 1,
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
                    "totalNutrition": {"kcal": 210, "carbohydrateG": 30, "proteinG": 7.5, "fatG": 6},
                    "newBadges": []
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

            val saved = DefaultMealSaveRepository(service, shownBadges).save(input)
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

    /** 사진 식사는 인식 ID와 후보 순번을 보내고, 후보에 없던 항목은 순번을 생략한다(S15P31E101-262, `saveMeal` 계약) */
    @Test
    fun photoMealSendsRecognitionIdAndCandidateRanks() =
        runTest {
            val body =
                """
                {"success": true, "data": {"id": 9, "clientUuid": "photo-uuid", "version": 0, "clientRevision": 1,
                  "eatenAt": "2026-10-27T12:30:00+09:00", "mealType": "LUNCH", "items": [],
                  "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                  "newBadges": []}}
                """.trimIndent()
            val service = FakeMealService(Response.success(NetworkJson.decodeFromString<ApiResponseMealResponse>(body)))
            val input =
                MealSaveInput(
                    clientUuid = "photo-uuid",
                    clientRevision = 1,
                    eatenAt = "2026-10-27T12:30+09:00",
                    mealType = "LUNCH",
                    items =
                        listOf(
                            MealSaveItem(foodId = 7, grams = 250, candidateRank = 1),
                            MealSaveItem(foodName = "돼지고기김치찌개", candidateRank = 2),
                            MealSaveItem(foodName = "김밥"),
                        ),
                    photoRecognitionId = 42,
                )

            DefaultMealSaveRepository(service, shownBadges).save(input)

            val json =
                NetworkJson
                    .parseToJsonElement(
                        NetworkJson.encodeToString(MealSaveRequest.serializer(), service.request!!),
                    ).jsonObject
            assertEquals(42L, json.getValue("photoRecognitionId").jsonPrimitive.long)
            val items = json.getValue("items").jsonArray.map { it.jsonObject }
            assertEquals(1, items[0].getValue("candidateRank").jsonPrimitive.int)
            assertEquals(7L, items[0].getValue("foodId").jsonPrimitive.long)
            assertEquals(2, items[1].getValue("candidateRank").jsonPrimitive.int)
            assertEquals("돼지고기김치찌개", items[1].getValue("foodName").jsonPrimitive.content)
            val added = items[2]
            assertTrue("후보에 없던 항목은 순번을 보내지 않는다", added["candidateRank"] == null || added["candidateRank"] is JsonNull)
            assertEquals("김밥", added.getValue("foodName").jsonPrimitive.content)
        }

    @Test
    fun mealWithoutPhotoSendsNoRecognitionId() =
        runTest {
            val body =
                """
                {"success": true, "data": {"id": 9, "clientUuid": "u", "version": 0, "clientRevision": 1,
                  "eatenAt": "2026-10-27T12:30:00+09:00", "mealType": "LUNCH", "items": [],
                  "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                  "newBadges": []}}
                """.trimIndent()
            val service = FakeMealService(Response.success(NetworkJson.decodeFromString<ApiResponseMealResponse>(body)))

            DefaultMealSaveRepository(
                service,
                shownBadges,
            ).save(MealSaveInput("u", 1, "2026-10-27T12:30+09:00", "LUNCH", listOf(MealSaveItem(foodName = "김밥"))))

            assertNull(service.request!!.photoRecognitionId)
            assertNull(
                service.request!!
                    .items
                    .single()
                    .candidateRank,
            )
        }

    @Test
    fun `저장_응답의_새_배지를_옮긴다`() =
        runTest {
            val saved =
                saveWithBadges(
                    """[{"code":"DIET_FIRST_RECORD","name":"첫 식사","description":"첫 식사를 기록했어요.",
                    "category":"DIET","conditionKind":"FIRST_RECORD","threshold":1,
                    "earnedAt":"2026-11-10T12:30:00+09:00"}]""",
                )

            assertEquals(
                listOf(EarnedBadge("DIET_FIRST_RECORD", "첫 식사", "첫 식사를 기록했어요.", "2026-11-10T12:30:00+09:00")),
                saved.newBadges,
            )
        }

    // S15P31E101-675. 저장 직후 시트로 띄울 배지를 본 것으로 적는다. 성장 탭이 같은 배지를 다시 띄우지 않게 하기 위해서다
    @Test
    fun `새_배지를_본_배지로_적는다`() =
        runTest {
            saveWithBadges(
                """[{"code":"DIET_FIRST_RECORD","name":"첫 식사","description":"첫 식사를 기록했어요.",
                "category":"DIET","conditionKind":"FIRST_RECORD","threshold":1,
                "earnedAt":"2026-11-10T12:30:00+09:00"}]""",
            )

            assertEquals(listOf(setOf("DIET_FIRST_RECORD")), shownBadges.marked)
        }

    @Test
    fun `새_배지가_없으면_적지_않는다`() =
        runTest {
            saveWithBadges("[]")
            assertTrue(shownBadges.marked.isEmpty())
        }

    @Test
    fun `새_배지가_비면_빈_목록이다`() =
        runTest {
            assertTrue(saveWithBadges("[]").newBadges.isEmpty())
        }

    private suspend fun saveWithBadges(newBadges: String): SavedMeal {
        val body =
            """
            {"success":true,"data":{"id":42,"clientUuid":"u","version":0,"clientRevision":1,
              "eatenAt":"2026-11-10T12:30:00+09:00","mealType":"LUNCH","items":[],
              "totalNutrition":{"kcal":0,"carbohydrateG":0,"proteinG":0,"fatG":0},
              "newBadges":$newBadges}}
            """.trimIndent()
        val service = FakeMealService(Response.success(NetworkJson.decodeFromString<ApiResponseMealResponse>(body)))
        return DefaultMealSaveRepository(service, shownBadges).save(
            MealSaveInput("u", 1, "2026-11-10T12:30:00+09:00", "LUNCH", listOf(MealSaveItem(foodName = "김밥"))),
        )
    }

    private val shownBadges = FakeShownBadgeStore()

    /** 식사 저장소가 부르는 [ShownBadgeStore.rememberIfStarted]만 기록한다 */
    private class FakeShownBadgeStore : ShownBadgeStore {
        val marked = mutableListOf<Set<String>>()

        override suspend fun read(): Set<String>? = null

        override suspend fun remember(codes: Set<String>) = Unit

        override suspend fun rememberIfStarted(codes: Set<String>) {
            marked += codes
        }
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
