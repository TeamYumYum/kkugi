package com.nyamnyam.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * 플랜 S15P31E101-388의 인수 테스트 T1에서 T3까지. 사진 주소를 인증 헤더 없이 받고 실패를 코드로 나눈다(D1·D2).
 * 코루틴을 취소하면 HTTP 호출도 취소되는지 함께 본다(분리 리뷰 R1 F2).
 */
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

    @Test
    fun cancellationCancelsCall() =
        // OkHttp가 실제 스레드에서 응답을 기다리므로 가상 시간(runTest) 대신 실제 시간으로 돌린다
        runBlocking {
            // 서버가 요청을 받고 답하지 않는다. 읽기 제한을 60초로 두어, 취소가 호출에 전달되지 않으면 60초를 기다려야 끝난다
            // (지연 응답(setHeadersDelay)은 서버 스레드가 잠들어 tearDown의 shutdown이 기다리다 실패하므로 쓰지 않는다)
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()
            val started = System.nanoTime()

            val job = launch(Dispatchers.IO) { PhotoDownloader(client).download(photoUrl()) }
            assertNotNull("요청이 서버에 닿아야 한다", server.takeRequest(10, TimeUnit.SECONDS))
            job.cancelAndJoin()

            assertTrue(job.isCancelled)
            // 취소된 호출은 지연을 기다리지 않고 끝난다. 실행 중인 호출이 0이 될 때까지 넉넉히 10초 안에서 기다린다
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (client.dispatcher.runningCallsCount() > 0 && System.nanoTime() < deadline) Thread.sleep(20)
            assertEquals(0, client.dispatcher.runningCallsCount())
            val elapsedSeconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started)
            assertTrue("읽기 제한(60초)보다 일찍 끝나야 한다: ${elapsedSeconds}초", elapsedSeconds < 20)
        }
}
