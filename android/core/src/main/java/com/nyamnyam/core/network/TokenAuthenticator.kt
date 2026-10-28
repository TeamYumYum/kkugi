package com.nyamnyam.core.network

import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.network.generated.model.RefreshTokenRequest
import com.nyamnyam.core.network.service.AuthService
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException

/**
 * 보호 API의 401에서 토큰을 한 번 재발급하고 원래 요청을 한 번만 다시 보낸다(인증 설계 5.3, S15P31E101-134 설계 결정 1~5).
 *
 * - 우리 서버([apiHost])의 보호 경로이고, Bearer 헤더를 실었고, 응답 `code`가 `UNAUTHORIZED`·`AUTH_TOKEN_EXPIRED`이고, 아직 다시 보낸
 *   요청이 아닐 때만 재발급한다. 그 밖의 401(로그인의 `AUTH_SOCIAL_TOKEN_INVALID` 등)은 그대로 호출자에게 간다.
 * - 재발급은 [lock] 안에서 하나씩 한다. 잠금을 얻었을 때 저장된 액세스 토큰이 실패한 요청의 토큰과 다르면 다른 요청이 이미 재발급한
 *   것이므로 새 토큰으로 다시 보내기만 한다. 같은 리프레시 토큰으로 두 번 재발급하면 서버가 둘째를 거절해 회원이 로그아웃되기 때문이다.
 *   단 새 토큰이 실패한 요청의 토큰에서 재발급으로 이어진 같은 계보일 때만 다시 보낸다. 그 사이 로그아웃·다른 로그인을 거쳤으면 이전 회원의
 *   요청이 새 토큰으로 나가지 않게 원래 401을 넘긴다(요구사항 workout 2.9장, S15P31E101-267).
 * - 재발급 결과는 저장된 리프레시 토큰이 보낸 값과 같을 때만 저장한다. 그 사이 로그아웃했으면 저장하지 않고 다시 보내지도 않는다.
 *   원래 호출이 취소돼도 재발급 호출은 따로 끝까지 가서 저장한다. 서버는 이미 이전 토큰을 폐기했기 때문이다.
 * - 재발급이 401 `AUTH_REFRESH_INVALID`나 400 `INVALID_INPUT`이면 확정 실패다. [AuthSession.expire]로 로그아웃하고 원래 401을 넘긴다.
 *   연결 실패·시간 초과·5xx·읽을 수 없는 응답은 일시 실패다. 토큰을 두고 [IOException]을 던져 호출자가 `NETWORK`로 받는다.
 * - 401 `MEMBER_WITHDRAWN`은 회원이 탈퇴했다는 뜻이라 재발급하지 않는다(인증 설계 6장, S15P31E101-286 설계 결정 7). 보낸 토큰이 아직
 *   저장된 토큰이면 [AuthSession.withdrawn]으로 탈퇴 정리를 하고 원래 401을 넘긴다. 재발급 응답이 401 `MEMBER_WITHDRAWN`이어도
 *   [AuthSession.withdrawnOnRefresh]로 같은 정리를 한다(플랜 7장 U5).
 *
 * 재시도 요청은 애플리케이션 인터셉터([BearerInterceptor])를 다시 거치지 않으므로 여기서 헤더를 직접 붙인다. 토큰은 로그와 예외 메시지에 남기지 않는다.
 *
 * @param refreshService 재발급만 부르는 서비스. 이 인증기가 없는 별도 클라이언트로 만들어, 재발급의 401이 다시 이 인증기로 들어오지 않고
 * 원래 호출과 디스패처를 나눠 쓰지 않는다
 */
class TokenAuthenticator(
    private val apiHost: String,
    private val tokenStore: AuthTokenStore,
    private val authSession: AuthSession,
    private val refreshService: AuthService,
) : Authenticator {
    private val lock = Any()

    /**
     * 재발급한 액세스 토큰 → 그 직전 액세스 토큰. [lock] 안에서만 쓴다. 로그인은 여기에 기록되지 않으므로 새 계보가 된다.
     * ponytail: 최근 [LINEAGE_LIMIT]개만 둔다. 그보다 오래 기다린 요청은 재전송하지 않는 쪽으로 실패한다
     */
    private val renewedFrom =
        object : LinkedHashMap<String, String>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > LINEAGE_LIMIT
        }

    override fun authenticate(
        route: Route?,
        response: Response,
    ): Request? {
        val request = response.request
        if (response.code != UNAUTHORIZED_STATUS || response.priorResponse != null) return null
        if (request.url.host != apiHost || BearerInterceptor.isPublicPath(request.url.encodedPath)) return null
        val sentToken =
            request.header(BearerInterceptor.AUTHORIZATION)?.takeIf { it.startsWith(BEARER) }?.removePrefix(BEARER) ?: return null
        val code = errorCode(response)
        if (code == MEMBER_WITHDRAWN) {
            blocking(response) { authSession.withdrawn(sentToken) }
            return null
        }
        if (code !in REFRESHABLE_CODES) return null
        synchronized(lock) {
            val current = blocking(response) { tokenStore.read() } ?: return null
            if (current.accessToken != sentToken) {
                return if (isSameLineage(sentToken, current.accessToken)) request.withAccessToken(current.accessToken) else null
            }
            val renewed = refresh(current, response) ?: return null
            renewedFrom[renewed.accessToken] = current.accessToken
            return request.withAccessToken(renewed.accessToken)
        }
    }

    /** [current]가 [sent]에서 이 인증기의 재발급으로만 이어진 토큰인지. [lock] 안에서만 부른다 */
    private fun isSameLineage(
        sent: String,
        current: String,
    ): Boolean = generateSequence(current) { renewedFrom[it] }.any { it == sent }

    /** 재발급하고 저장한다. 확정 실패나 그 사이의 로그아웃이면 null이다. 일시 실패면 [IOException]을 던진다 */
    private fun refresh(
        current: AuthTokens,
        response: Response,
    ): AuthTokens? {
        val renewed =
            try {
                blocking(
                    response,
                ) { apiCall({ refreshService.refresh(RefreshTokenRequest(refreshToken = current.refreshToken)) }) { it.data } }
            } catch (e: ApiException) {
                if (e.status == UNAUTHORIZED_STATUS && e.code == MEMBER_WITHDRAWN) {
                    blocking(response) { authSession.withdrawnOnRefresh(current.refreshToken) }
                    return null
                }
                if (!e.isRejection()) throw response.failure("토큰을 재발급하지 못했다: ${e.code}", e)
                blocking(response) { authSession.expire(current.refreshToken) }
                return null
            }
        val tokens = AuthTokens(accessToken = renewed.accessToken, refreshToken = renewed.refreshToken)
        val saved = blocking(response) { tokenStore.replaceIfRefreshMatches(current.refreshToken, tokens) }
        return if (saved) tokens else null
    }

    /**
     * OkHttp 스레드에서 저장소·재발급을 기다린다. [ApiException]은 그대로 두고, 그 밖의 예외(저장소 오류)는 [IOException]으로 바꾼다.
     * 인증기가 다른 예외를 던지면 OkHttp가 비동기 호출 스레드에서 다시 던져 앱이 종료되기 때문이다
     */
    private fun <T> blocking(
        response: Response,
        block: suspend () -> T,
    ): T =
        try {
            runBlocking { block() }
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            response.close()
            throw e
        } catch (e: Exception) {
            throw response.failure("재발급 중 저장소 오류", e)
        }

    private fun Response.failure(
        message: String,
        cause: Exception,
    ): IOException {
        close()
        return IOException(message, cause)
    }

    private fun ApiException.isRejection(): Boolean =
        (status == UNAUTHORIZED_STATUS && code == AUTH_REFRESH_INVALID) || (status == BAD_REQUEST_STATUS && code == INVALID_INPUT)

    private fun Request.withAccessToken(token: String): Request =
        newBuilder().header(BearerInterceptor.AUTHORIZATION, "$BEARER$token").build()

    /** 401 본문의 `error.code`. 본문은 호출자가 다시 읽으므로 복사본으로 읽는다 */
    private fun errorCode(response: Response): String? =
        runCatching {
            val body = response.peekBody(ERROR_BODY_LIMIT).string()
            NetworkJson
                .parseToJsonElement(body)
                .jsonObject["error"]
                ?.jsonObject
                ?.get("code")
                ?.jsonPrimitive
                ?.contentOrNull
        }.getOrNull()

    private companion object {
        const val BEARER = "Bearer "
        const val UNAUTHORIZED_STATUS = 401
        const val BAD_REQUEST_STATUS = 400
        const val ERROR_BODY_LIMIT = 16L * 1024

        /** 기억하는 재발급 수. 액세스 토큰 30분 기준 약 8시간이다 */
        const val LINEAGE_LIMIT = 16

        /** 재발급을 시도하는 401(인증 설계 6장) */
        val REFRESHABLE_CODES = setOf("UNAUTHORIZED", "AUTH_TOKEN_EXPIRED")

        /** 재발급의 확정 실패. 다시 시도해도 풀리지 않으므로 로그아웃한다 */
        const val AUTH_REFRESH_INVALID = "AUTH_REFRESH_INVALID"
        const val INVALID_INPUT = "INVALID_INPUT"

        /** 탈퇴한 회원의 토큰(인증 설계 6장). 재발급하지 않고 탈퇴 정리를 한다 */
        const val MEMBER_WITHDRAWN = "MEMBER_WITHDRAWN"
    }
}
