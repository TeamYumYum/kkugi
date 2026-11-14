package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.LastMealRecommendationResponse
import com.nyamnyam.core.network.networkConverterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/** 마지막 끼니 다시 추천 요청의 경로와 202 응답, 409 거절(docs/design/last-meal-recommendation.md 2.1). */
class CoachingServiceTest {
    private val server = MockWebServer()
    private lateinit var service: CoachingService

    @Before
    fun setUp() {
        server.start()
        service =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(networkConverterFactory())
                .build()
                .create(CoachingService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun refreshPostsDateAndReadsAcceptedBody() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(202).setBody(ACCEPTED))

            val data = apiCall({ service.refreshLastMealRecommendation("2026-11-14") }) { it.data }

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/last-meal-recommendations/2026-11-14/refresh", request.path)
            assertEquals(true, data.refreshing)
            assertEquals(2, data.refreshRemaining)
            assertEquals(LastMealRecommendationResponse.Status.RECOMMENDED, data.status)
        }

    @Test
    fun refreshConflictKeepsServerCode() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(409)
                    .setBody("""{"success":false,"data":null,"error":{"code":"LAST_MEAL_REFRESH_IN_PROGRESS","message":"진행 중"}}"""),
            )

            try {
                apiCall({ service.refreshLastMealRecommendation("2026-11-14") }) { it.data }
                fail("ApiException이 나야 한다")
            } catch (e: ApiException) {
                assertEquals(409, e.status)
                assertEquals("LAST_MEAL_REFRESH_IN_PROGRESS", e.code)
            }
        }

    private companion object {
        const val ACCEPTED =
            """{"success":true,"data":{"status":"RECOMMENDED","hidden":false,"food":null,"reason":null,"basis":null,
            "asOf":"2026-11-14T18:30:00+09:00","pages":[],"refreshRemaining":2,"refreshing":true,
            "lastRefreshResult":null,"refreshBlockedReason":null,"foods":[],"lightDinner":false,"shortfalls":[],
            "insufficient":false},"error":null}"""
    }
}
