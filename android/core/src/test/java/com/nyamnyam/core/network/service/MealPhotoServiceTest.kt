package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.networkConverterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/** 사진 인식 요청의 multipart 파트 이름과 다시 보내기의 200 응답(S15P31E101-719). 파트 이름이 서버와 어긋나면 중복 방지가 조용히 꺼진다. */
class MealPhotoServiceTest {
    private val server = MockWebServer()
    private lateinit var service: MealPhotoService

    @Before
    fun setUp() {
        server.start()
        service =
            Retrofit
                .Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(networkConverterFactory())
                .build()
                .create(MealPhotoService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun sendsImageAndClientUuidPartsAndReadsResentRecognition() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody(EXISTING))
            val image =
                MultipartBody.Part.createFormData("image", "meal.jpg", byteArrayOf(1, 2, 3).toRequestBody("image/jpeg".toMediaType()))

            val data =
                apiCall({
                    service.recognizeMealPhoto(image, CLIENT_UUID.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                }) { it.data }

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/food-recognitions", request.path)
            val body = request.body.readUtf8()
            assertTrue(body, body.contains("Content-Disposition: form-data; name=\"image\"; filename=\"meal.jpg\""))
            val clientUuidPart = body.substringAfter("Content-Disposition: form-data; name=\"clientUuid\"", missingDelimiterValue = "")
            assertTrue(body, clientUuidPart.isNotEmpty())
            assertTrue(body, clientUuidPart.substringBefore("\r\n\r\n").contains("Content-Type: text/plain; charset=utf-8"))
            assertEquals(CLIENT_UUID, clientUuidPart.substringAfter("\r\n\r\n").substringBefore("\r\n"))
            assertEquals("다시 보내기의 200도 같은 사진 인식으로 읽는다", 42L, data.recognitionId)
        }

    private companion object {
        const val CLIENT_UUID = "1b4e28ba-2fa1-11d2-883f-0016d3cca427"
        const val EXISTING =
            """{"success": true, "data": {"recognitionId": 42, "status": "FAILED", "photoUrl": null, "regions": []}, "error": null}"""
    }
}
