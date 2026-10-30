package com.nyamnyam.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 플랜 S15P31E101-388의 인수 테스트 T1에서 T3까지. 사진 주소를 인증 헤더 없이 받고 실패를 코드로 나눈다(D1·D2). */
class PhotoDownloaderTest {
    private val server = MockWebServer()
    private val downloader = PhotoDownloader(OkHttpClient())

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun photoUrl(): String = server.url("/meal-photos/2026/10/a.jpeg?X-Amz-Signature=abc").toString()

    @Test
    fun downloadsWithoutAuthorization() =
        runTest {
            val bytes = byteArrayOf(1, 2, 3, 4)
            server.enqueue(MockResponse().setBody(Buffer().write(bytes)).setHeader("Content-Type", "image/jpeg"))

            val loaded = downloader.download(photoUrl())

            assertArrayEquals(bytes, loaded)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/meal-photos/2026/10/a.jpeg?X-Amz-Signature=abc", request.path)
            assertNull(request.getHeader("Authorization"))
        }

    @Test
    fun forbiddenIsExpired() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(403).setBody("<Error><Code>AccessDenied</Code></Error>"))

            try {
                downloader.download(photoUrl())
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals(ApiException.PHOTO_URL_EXPIRED, e.code)
                assertEquals(403, e.status)
            }
        }

    @Test
    fun connectionFailureIsNetwork() =
        runTest {
            // 따로 띄운 서버를 닫아 그 주소로의 연결이 거부되게 한다
            val closed = MockWebServer()
            closed.start()
            val url = closed.url("/meal-photos/2026/10/a.jpeg").toString()
            closed.shutdown()

            try {
                downloader.download(url)
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals(ApiException.NETWORK, e.code)
                assertNull(e.status)
            }
        }

    @Test
    fun otherFailureIsUnknown() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(404))

            try {
                downloader.download(photoUrl())
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals(ApiException.UNKNOWN, e.code)
                assertEquals(404, e.status)
            }
        }
}
