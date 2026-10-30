package com.nyamnyam.core.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.HttpURLConnection

/**
 * 서버가 준 사진 주소(`MealPhotoResponse.photoUrl`, S3 GET presigned URL)에서 사진 바이트를 받는다(REQ-MEAL-12, API 규약 4장 사진 절).
 *
 * 공용 클라이언트(NetworkModule)를 쓰지 않고 인터셉터·인증기·로깅이 없는 전용 클라이언트로 받는다(플랜 S15P31E101-388 D1).
 * 사진 요청에는 인증 헤더를 싣지 않아야 하고, 공용 클라이언트의 debug 로깅은 요청 줄 전체, 곧 서명된 주소를 logcat에 남기기 때문이다.
 * 바이트는 돌려주기만 하고 파일이나 디스크 캐시에 남기지 않는다(ADR-0023).
 *
 * 실패는 [ApiException]이다. 403은 주소가 만료됐거나 권한이 없는 것이라 [ApiException.PHOTO_URL_EXPIRED]이고,
 * 연결 실패는 [ApiException.NETWORK], 그 밖은 [ApiException.UNKNOWN]이다(D2). 예외 메시지에는 주소를 넣지 않는다.
 *
 * @param client 인터셉터·인증기가 없는 클라이언트. 테스트가 바꿔 넣는다
 */
class PhotoDownloader(
    private val client: OkHttpClient,
) {
    /** 사진 전용 클라이언트를 새로 만든다. 공용 클라이언트의 `newBuilder()`는 인터셉터를 함께 복사하므로 쓰지 않는다 */
    constructor() : this(OkHttpClient())

    /** [url]을 인증 헤더 없이 GET 해 본문 바이트를 돌려준다. 코루틴이 취소되면 요청도 취소한다 */
    suspend fun download(url: String): ByteArray {
        val httpUrl = url.toHttpUrlOrNull() ?: throw ApiException(status = null, code = ApiException.UNKNOWN, message = "사진 주소를 읽지 못했다")
        val call =
            client.newCall(
                Request
                    .Builder()
                    .url(httpUrl)
                    .get()
                    .build(),
            )
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        // 취소한 뒤의 실패는 이미 끝난 코루틴에 전달되지 않는다
                        continuation.resumeWith(Result.failure(ApiException(status = null, code = ApiException.NETWORK, cause = e)))
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        // 본문은 OkHttp의 배경 스레드에서 읽는다
                        continuation.resumeWith(runCatching { response.use { read(it) } })
                    }
                },
            )
        }
    }

    private fun read(response: Response): ByteArray {
        if (!response.isSuccessful) {
            val code = if (response.code == HttpURLConnection.HTTP_FORBIDDEN) ApiException.PHOTO_URL_EXPIRED else ApiException.UNKNOWN
            throw ApiException(status = response.code, code = code)
        }
        val body = response.body ?: throw ApiException(status = response.code, code = ApiException.UNKNOWN)
        return try {
            body.bytes()
        } catch (e: IOException) {
            throw ApiException(status = null, code = ApiException.NETWORK, cause = e)
        }
    }
}
