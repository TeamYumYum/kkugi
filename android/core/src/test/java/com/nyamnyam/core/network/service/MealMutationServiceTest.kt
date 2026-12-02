package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.generated.model.MealChangeRequest
import com.nyamnyam.core.network.generated.model.MealItemRequest
import com.nyamnyam.core.network.networkConverterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/**
 * 식사 수정·삭제가 조건부 쓰기 헤더를 실제 HTTP 요청에 싣는지(meal.md 7장). `If-Match`가 빠지면 서버가 400으로 거절하고,
 * `Idempotency-Key`가 빠지면 응답을 잃은 재시도가 다른 기기의 성공한 쓰기와 부딪혀 409가 된다.
 */
class MealMutationServiceTest {
    private val server = MockWebServer()
    private lateinit var service: MealMutationService

    @Before
    fun setUp() {
        server.start()
        service =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(networkConverterFactory())
                .build()
                .create(MealMutationService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun changeSendsIfMatchAndIdempotencyKeyAndReadsNewVersion() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody(CHANGED))
            val request =
                MealChangeRequest(
                    eatenAt = "2026-10-26T12:00+09:00",
                    mealType = MealChangeRequest.MealType.LUNCH,
                    items = listOf(MealItemRequest(foodId = 7, grams = 250)),
                )

            val changed = apiCall({ service.changeMeal(42, "\"3\"", KEY, request) }) { it.data }

            val sent = server.takeRequest()
            assertEquals("PATCH", sent.method)
            assertEquals("/api/v1/meals/42", sent.path)
            assertEquals("\"3\"", sent.getHeader("If-Match"))
            assertEquals(KEY, sent.getHeader("Idempotency-Key"))
            assertEquals(4L, changed.version)
        }

    @Test
    fun deleteSendsIfMatchAndOmitsMissingIdempotencyKey() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success": true, "data": null, "error": null}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success": true, "data": null, "error": null}"""))

            apiCallUnit { service.deleteMeal(42, "\"5\"", KEY) }
            apiCallUnit { service.deleteMeal(42, "5", null) }

            val withKey = server.takeRequest()
            assertEquals("DELETE", withKey.method)
            assertEquals("/api/v1/meals/42", withKey.path)
            assertEquals("\"5\"", withKey.getHeader("If-Match"))
            assertEquals(KEY, withKey.getHeader("Idempotency-Key"))
            val withoutKey = server.takeRequest()
            assertEquals("5", withoutKey.getHeader("If-Match"))
            assertNull("키가 없으면 헤더를 보내지 않는다", withoutKey.getHeader("Idempotency-Key"))
        }

    private companion object {
        const val KEY = "6f1c2b0e-7c55-4e7a-9a43-2b0c6f0d1a11"
        const val CHANGED =
            """
            {"success": true, "data": {"id": 42, "clientUuid": "uuid", "version": 4, "eatenAt": "2026-10-26T12:00:00+09:00",
              "mealType": "LUNCH", "items": [], "totalNutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0}},
             "error": null}
            """
    }
}
