package com.nyamnyam.core.network.chat

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkConfig
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.PersonalChatRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Reuses the app's authenticated client; only Spring is addressable from the phone. */
class NutritionChatSource internal constructor(
    client: OkHttpClient,
    private val baseUrl: String,
    timeoutMillis: Long = 125_000,
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, NetworkConfig.baseUrl)

    // Without resends, a pooled connection the server already closed fails before headers as NETWORK
    // (S15P31E101-709). A pool that keeps no idle connections gives every question a fresh one.
    private val streamingClient =
        client
            .newBuilder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .readTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    fun ask(
        question: String,
        previousQuestion: String? = null,
    ): Flow<NutritionChatFrame> =
        callbackFlow {
            val request =
                Request
                    .Builder()
                    .url(baseUrl + "api/v2/coaching/chat/stream")
                    .header("Accept", "text/event-stream")
                    .post(
                        NetworkJson
                            .encodeToString(
                                PersonalChatRequest(question = question, previousQuestion = previousQuestion),
                            ).toRequestBody("application/json".toMediaType()),
                    ).build()
            val call = streamingClient.newCall(request)
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        // A collector cancellation has already closed the channel before awaitClose cancels I/O.
                        close(
                            ApiException(
                                null,
                                if (e is InterruptedIOException ||
                                    call.isCanceled()
                                ) {
                                    "CHAT_TIMEOUT"
                                } else {
                                    ApiException.NETWORK
                                },
                                cause = e,
                            ),
                        )
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        try {
                            response.use {
                                val body = response.body ?: throw IOException("missing chat response")
                                if (response.code != 200) {
                                    val raw = body.string()
                                    val error =
                                        try {
                                            NetworkJson.decodeFromString<ApiResponseVoid>(raw).error
                                        } catch (_: SerializationException) {
                                            null
                                        }
                                    throw ApiException(response.code, error?.code ?: ApiException.UNKNOWN)
                                }
                                if (response
                                        .header("Content-Type")
                                        .orEmpty()
                                        .substringBefore(';')
                                        .trim() != "text/event-stream"
                                ) {
                                    throw IOException("invalid chat content type")
                                }
                                body.byteStream().buffered().use { input ->
                                    val reader = NutritionChatReader(input)
                                    while (true) {
                                        val frame = reader.next() ?: break
                                        if (trySendBlocking(frame).isFailure) return
                                    }
                                }
                                close()
                            }
                        } catch (e: ApiException) {
                            close(e)
                        } catch (e: IOException) {
                            close(
                                ApiException(
                                    null,
                                    if (e is InterruptedIOException ||
                                        call.isCanceled()
                                    ) {
                                        "CHAT_TIMEOUT"
                                    } else {
                                        "STREAM_INTERRUPTED"
                                    },
                                    cause = e,
                                ),
                            )
                        } catch (e: SerializationException) {
                            close(ApiException(null, ApiException.UNKNOWN, cause = e))
                        }
                    }
                },
            )
            awaitClose { call.cancel() }
        }
}
