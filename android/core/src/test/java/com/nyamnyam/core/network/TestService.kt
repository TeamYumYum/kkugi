package com.nyamnyam.core.network

import com.nyamnyam.core.network.generated.model.ApiResponseLoginResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.SocialLoginRequest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockWebServer
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/** 테스트 전용 Retrofit 서비스. 실제 서비스는 각 기능 작업이 `network/service`에 만든다. */
interface TestService {
    @POST("api/v1/auth/login/{provider}")
    suspend fun login(
        @Path("provider") provider: String,
        @Body body: SocialLoginRequest,
    ): Response<ApiResponseLoginResponse>

    @POST("api/v1/auth/refresh")
    suspend fun refresh(): Response<ApiResponseVoid>

    @GET("api/v1/growth/me")
    suspend fun protected(): Response<ApiResponseVoid>
}

/** [server]를 바라보는 서비스. 운영과 같은 JSON 설정과 [client]를 쓴다. */
fun testService(
    server: MockWebServer,
    client: OkHttpClient = OkHttpClient(),
): TestService =
    Retrofit
        .Builder()
        .baseUrl(server.url("/"))
        .client(client)
        .addConverterFactory(NetworkJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TestService::class.java)
