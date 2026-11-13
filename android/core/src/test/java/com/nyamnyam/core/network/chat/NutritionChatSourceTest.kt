package com.nyamnyam.core.network.chat

import com.nyamnyam.core.network.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.TimeUnit

class NutritionChatSourceTest {
    @Test
    fun stalledHttpErrorBodyStillReportsTimeout() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse().setResponseCode(503).setBody("{}").setBodyDelay(1, TimeUnit.SECONDS),
                )
                try {
                    NutritionChatSource(OkHttpClient(), server.url("/").toString(), 100).ask("질문").toList()
                    fail("expected timeout")
                } catch (e: ApiException) {
                    assertEquals("CHAT_TIMEOUT", e.code)
                }
            }
        }

    @Test fun timeoutBeforeHeadersHasItsOwnCode() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
                try {
                    NutritionChatSource(OkHttpClient(), server.url("/").toString(), 100).ask("질문").toList()
                    fail("expected timeout")
                } catch (e: ApiException) {
                    assertEquals("CHAT_TIMEOUT", e.code)
                }
            }
        }

    @Test fun cancellationClosesPendingSocketWithoutAUserFacingFailure() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
                val client = OkHttpClient()
                val job = launch { NutritionChatSource(client, server.url("/").toString()).ask("질문").toList() }
                assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(5, TimeUnit.SECONDS) })
                val call = client.dispatcher.runningCalls().single()
                job.cancelAndJoin()
                assertTrue(job.isCancelled)
                assertTrue(call.isCanceled())
            }
        }

    @Test fun postsGeneratedRequestAndReceivesClarification() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse()
                        .setHeader(
                            "Content-Type",
                            "text/event-stream",
                        ).setBody(
                            "event: done\ndata: {\"messageId\":\"id\",\"status\":\"out_of_scope\",\"claimCount\":0,\"clarification\":\"영양 질문을 보내 주세요\",\"pipelineVersion\":\"v1\"}\n\n",
                        ),
                )
                val source = NutritionChatSource(OkHttpClient(), server.url("/").toString())
                val frames = source.ask("영양 질문", "직전 질문").toList()
                assertEquals(
                    "out_of_scope",
                    frames
                        .single()
                        .data.status!!
                        .value,
                )
                val request = server.takeRequest()
                assertEquals("POST", request.method)
                assertEquals("/api/v2/coaching/chat/stream", request.path)
                assertEquals("text/event-stream", request.getHeader("Accept"))
                val body = Json.parseToJsonElement(request.body.readUtf8())
                assertEquals(
                    Json.parseToJsonElement("""{"question":"영양 질문","previousQuestion":"직전 질문"}"""),
                    body,
                )
            }
        }

    @Test fun publicErrorCodeIsPreserved() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse()
                        .setResponseCode(
                            503,
                        ).setHeader(
                            "Content-Type",
                            "application/json",
                        ).setBody("""{"success":false,"data":null,"error":{"code":"RAG_NOT_READY","message":"자료 준비"}}"""),
                )
                try {
                    NutritionChatSource(OkHttpClient(), server.url("/").toString()).ask("질문").toList()
                    fail("expected API failure")
                } catch (e: ApiException) {
                    assertEquals(503, e.status)
                    assertEquals("RAG_NOT_READY", e.code)
                }
            }
        }
}
