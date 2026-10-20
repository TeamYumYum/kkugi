package com.nyamnyam.feature.member.ui.login

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.kakao.sdk.auth.model.OAuthToken
import com.kakao.sdk.common.model.ClientError
import com.kakao.sdk.common.model.ClientErrorCause
import com.kakao.sdk.user.UserApiClient
import com.nyamnyam.feature.member.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 카카오 로그인. 카카오톡이 있으면 카카오톡으로, 없거나 카카오톡에 연결된 카카오계정이 없으면 카카오계정(웹)으로 로그인한다.
 * 카카오톡 로그인 화면에서 회원이 취소하면 웹으로 넘어가지 않는다(카카오 로그인 Android 가이드).
 * 표시 이름은 `profile_nickname` 동의를 받은 경우에만 읽는다. SDK가 Activity를 띄우므로 화면 계층에서 부른다.
 */
suspend fun signInWithKakao(context: Context): SocialSignInResult {
    if (!BuildConfig.KAKAO_CONFIGURED) return SocialSignInResult.NotConfigured
    val client = UserApiClient.instance
    val tokenResult =
        if (client.isKakaoTalkLoginAvailable(context)) {
            when (val talk = kakaoLogin { callback -> client.loginWithKakaoTalk(context, callback = callback) }) {
                is KakaoLogin.Cancelled -> return SocialSignInResult.Cancelled
                is KakaoLogin.Failed -> kakaoLogin { callback -> client.loginWithKakaoAccount(context, callback = callback) }
                is KakaoLogin.Success -> talk
            }
        } else {
            kakaoLogin { callback -> client.loginWithKakaoAccount(context, callback = callback) }
        }
    return when (tokenResult) {
        is KakaoLogin.Success -> SocialSignInResult.Success(tokenResult.token.accessToken, kakaoNickname())
        is KakaoLogin.Cancelled -> SocialSignInResult.Cancelled
        is KakaoLogin.Failed -> SocialSignInResult.Failed(tokenResult.cause)
    }
}

private sealed interface KakaoLogin {
    data class Success(
        val token: OAuthToken,
    ) : KakaoLogin

    data object Cancelled : KakaoLogin

    data class Failed(
        val cause: Throwable,
    ) : KakaoLogin
}

private suspend fun kakaoLogin(start: ((OAuthToken?, Throwable?) -> Unit) -> Unit): KakaoLogin =
    suspendCancellableCoroutine { continuation ->
        start { token, error ->
            val result =
                when {
                    error is ClientError && error.reason == ClientErrorCause.Cancelled -> KakaoLogin.Cancelled
                    error != null -> KakaoLogin.Failed(error)
                    token != null -> KakaoLogin.Success(token)
                    else -> KakaoLogin.Failed(IllegalStateException("카카오 로그인 결과가 비었다"))
                }
            if (continuation.isActive) continuation.resume(result)
        }
    }

/** 카카오 프로필 닉네임. 읽지 못해도 로그인은 이어 간다 */
private suspend fun kakaoNickname(): String? =
    suspendCancellableCoroutine { continuation ->
        UserApiClient.instance.me { user, _ ->
            if (continuation.isActive) continuation.resume(user?.kakaoAccount?.profile?.nickname)
        }
    }

/**
 * 구글 로그인. Credential Manager의 "Google로 로그인" 버튼 흐름으로 ID 토큰을 받는다. [serverClientId]는 서버가 `aud`로 검증하는
 * 웹 클라이언트 ID다(docs/design/auth.md 7장). [context]는 창을 띄울 Activity여야 한다.
 */
suspend fun signInWithGoogle(
    context: Context,
    serverClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID,
): SocialSignInResult {
    if (serverClientId.isBlank()) return SocialSignInResult.NotConfigured
    val request =
        GetCredentialRequest
            .Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(serverClientId).build())
            .build()
    return try {
        val credential = CredentialManager.create(context).getCredential(context, request).credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val google = GoogleIdTokenCredential.createFrom(credential.data)
            SocialSignInResult.Success(providerToken = google.idToken, displayName = google.displayName)
        } else {
            SocialSignInResult.Failed(IllegalStateException("구글 ID 토큰이 아닌 자격 증명: ${credential.type}"))
        }
    } catch (e: GetCredentialCancellationException) {
        SocialSignInResult.Cancelled
    } catch (e: GetCredentialException) {
        SocialSignInResult.Failed(e)
    } catch (e: GoogleIdTokenParsingException) {
        SocialSignInResult.Failed(e)
    }
}
