package com.nyamnyam.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import retrofit2.Response
import java.io.IOException

/**
 * 서버 호출 실패. 기능 Repository는 [code]로만 분기한다(API 규약 11장, 인증 설계 6장).
 *
 * @property status HTTP 상태. 네트워크 실패면 null
 * @property code 서버의 `error.code`. 서버가 코드를 주지 않았으면 [UNKNOWN], 연결 실패면 [NETWORK], 사진 주소 만료면 [PHOTO_URL_EXPIRED]
 */
class ApiException(
    val status: Int?,
    val code: String,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message ?: code, cause) {
    companion object {
        const val NETWORK = "NETWORK"
        const val UNKNOWN = "UNKNOWN"

        /**
         * 사진 주소(presigned URL)가 403을 돌려줬다. 서명이 만료됐거나 권한이 없는 것이다. 서버의 `error.code`가 아니라
         * [PhotoDownloader]가 붙이는 코드이며, 받은 쪽은 상세를 다시 읽어 새 주소를 받는다(S15P31E101-388 D2·D3)
         */
        const val PHOTO_URL_EXPIRED = "PHOTO_URL_EXPIRED"
    }
}

/**
 * 생성 DTO의 응답 포장(`success`·`data`·`error`)을 풀어 [data]를 돌려준다. 실패는 모두 [ApiException]으로 바꾼다.
 * 예: `apiCall({ service.login(provider, body) }) { it.data }`
 *
 * @param request Retrofit `suspend` 호출. 반환 타입은 `Response<ApiResponseXxx>`다
 * @param data 포장에서 꺼낼 값. 값이 비면 [ApiException.UNKNOWN]이다. 서버는 실패를 4xx·5xx 상태와 `error`로 알리므로(API 규약)
 * 2xx 응답의 `success`는 따로 보지 않는다
 */
suspend fun <R, T> apiCall(
    request: suspend () -> Response<R>,
    data: (R) -> T?,
): T {
    val response = send(request)
    if (!response.isSuccessful) throw errorOf(response)
    val body = response.body() ?: throw ApiException(response.code(), ApiException.UNKNOWN)
    return data(body) ?: throw ApiException(response.code(), ApiException.UNKNOWN)
}

/** 본문이 `data: null`인 호출(로그아웃 등). 성공 상태만 확인한다. */
suspend fun <R> apiCallUnit(request: suspend () -> Response<R>) {
    val response = send(request)
    if (!response.isSuccessful) throw errorOf(response)
}

/**
 * 연결 실패는 [ApiException.NETWORK]로, 응답 본문을 읽지 못한 경우는 [ApiException.UNKNOWN]으로 바꾼다.
 * 서버가 계약에 없는 값(새 enum 값 등)을 보내 생성 DTO로 읽지 못해도 앱이 죽지 않고 기능이 오류 안내를 띄운다.
 */
private suspend fun <R> send(request: suspend () -> Response<R>): Response<R> =
    try {
        request()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw ApiException(status = null, code = ApiException.NETWORK, cause = e)
    } catch (e: SerializationException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    } catch (e: NumberFormatException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    }

/** 오류 본문 `{"error":{"code":…,"message":…}}`을 읽는다. 읽지 못하면 상태 코드만 남긴다. */
private fun errorOf(response: Response<*>): ApiException {
    val raw = response.errorBody()?.string().orEmpty()
    val error =
        runCatching { NetworkJson.parseToJsonElement(raw).jsonObject["error"]?.jsonObject }
            .getOrNull()
    return ApiException(
        status = response.code(),
        code = error.field("code") ?: ApiException.UNKNOWN,
        message = error.field("message"),
    )
}

/** 문자열 필드만 읽는다. 계약(`ErrorDetail`)과 다른 타입이거나 없으면 null이다(S15P31E101-357) */
private fun JsonObject?.field(name: String): String? = (this?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
