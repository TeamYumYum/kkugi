package com.nyamnyam.feature.member.ui.login

import android.util.Log
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiSnackbarTone
import com.nyamnyam.designsystem.component.KkugiSnackbarVisuals
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.data.model.SocialProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 로그인 화면의 진입점. 버튼을 누르면 소셜 SDK로 로그인하고(Activity가 필요해 여기서 부른다) 결과를 [LoginViewModel]에 넘긴다.
 * :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onLoggedIn 로그인했을 때. [onboarded]가 거짓이면 :app이 온보딩으로, 참이면 홈으로 보낸다
 */
@Composable
fun LoginRoute(
    onLoggedIn: (onboarded: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnLoggedIn by rememberUpdatedState(onLoggedIn)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LoginEvent.LoggedIn -> currentOnLoggedIn(event.onboarded)
                is LoginEvent.ShowMessage ->
                    launch {
                        snackbarHostState.showSnackbar(
                            KkugiSnackbarVisuals(message = LoginTexts.message(event.message), tone = KkugiSnackbarTone.Critical),
                        )
                    }
            }
        }
    }

    fun signIn(provider: SocialProvider) {
        if (!viewModel.onSignInStart(provider)) return
        scope.launch {
            val result =
                try {
                    when (provider) {
                        SocialProvider.KAKAO -> signInWithKakao(context)
                        SocialProvider.GOOGLE -> signInWithGoogle(context)
                    }
                } catch (e: CancellationException) {
                    // 화면이 다시 만들어지면(회전, 글자 크기 변경) 이 코루틴은 취소되지만 ViewModel은 남는다.
                    // 로그인 중 상태를 풀지 않으면 두 버튼이 계속 막히므로 취소로 알리고 끝낸다
                    viewModel.onSignInResult(provider, SocialSignInResult.Cancelled)
                    throw e
                }
            // SDK 실패 원인은 화면에 보이지 않으므로 로그로 남긴다. 토큰은 남기지 않는다
            if (result is SocialSignInResult.Failed) Log.w(LOG_TAG, "${provider.name} 로그인 실패", result.cause)
            viewModel.onSignInResult(provider, result)
        }
    }

    GTheme {
        GLoginScreen(
            uiState = uiState,
            onKakaoClick = { signIn(SocialProvider.KAKAO) },
            onGoogleClick = { signIn(SocialProvider.GOOGLE) },
            onReviewLogin = viewModel::onReviewLogin,
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}

private const val LOG_TAG = "KkugiLogin"
