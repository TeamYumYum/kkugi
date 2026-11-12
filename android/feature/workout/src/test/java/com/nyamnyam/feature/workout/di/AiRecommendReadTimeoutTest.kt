package com.nyamnyam.feature.workout.di

import com.nyamnyam.core.network.generated.model.AiRoutineRecommendationRequest
import com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest
import com.nyamnyam.core.network.networkConverterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

/**
 * 리뷰 F4. 실제 제공 함수로 만든 서비스를 불러, 서버로 나가기 직전 단계의 읽기 대기를 기록한다.
 * 연결하지 않고 기록 인터셉터가 바로 응답한다. 추천 받기 POST만 70초이고 나머지는 공용 값이다
 */
class AiRecommendReadTimeoutTest {
    @Test
    fun `추천_받기만_70초를_기다린다`() =
        runTest {
            val seen = mutableMapOf<String, Int>()
            val shared =
                OkHttpClient
                    .Builder()
                    .readTimeout(SHARED_SECONDS, TimeUnit.SECONDS)
                    .addInterceptor { chain ->
                        val request = chain.request()
                        seen["${request.method} ${request.url.encodedPath}"] = chain.readTimeoutMillis()
                        Response
                            .Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(500)
                            .message("기록만 한다")
                            .body("{}".toResponseBody("application/json".toMediaType()))
                            .build()
                    }.build()
            val retrofit =
                Retrofit
                    .Builder()
                    .baseUrl("http://localhost/")
                    .client(shared)
                    .addConverterFactory(networkConverterFactory())
                    .build()
            val service = WorkoutRepositoryModule.provideAiRoutineRecommendationService(retrofit, shared)

            service.getUsage()
            service.recommend(
                AiRoutineRecommendationRequest(
                    timesPerWeek = 3,
                    style = AiRoutineRecommendationRequest.Style.ANY,
                    goal = AiRoutineRecommendationRequest.Goal.HEALTH,
                    sessionLength = AiRoutineRecommendationRequest.SessionLength.FROM_45_TO_60,
                    experience = AiRoutineRecommendationRequest.Experience.NONE,
                ),
            )
            service.getRecommendation(7)
            service.saveRoutines(7, RoutineRecommendationSaveRequest(emptyList()))

            val sharedMillis = SHARED_SECONDS.toInt() * 1000
            assertEquals(
                mapOf(
                    "GET /api/v1/routine-recommendations/ai" to sharedMillis,
                    "POST /api/v1/routine-recommendations/ai" to AiRecommendReadTimeout.SECONDS * 1000,
                    "GET /api/v1/routine-recommendations/ai/7" to sharedMillis,
                    "POST /api/v1/routine-recommendations/ai/7/routines" to sharedMillis,
                ),
                seen,
            )
        }

    private companion object {
        const val SHARED_SECONDS = 10L
    }
}
