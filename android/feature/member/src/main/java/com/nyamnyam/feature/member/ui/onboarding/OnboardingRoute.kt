package com.nyamnyam.feature.member.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiSnackbarTone
import com.nyamnyam.designsystem.component.KkugiSnackbarVisuals
import com.nyamnyam.designsystem.g.GTheme
import kotlinx.coroutines.launch

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [OnboardingScreen]에 넘기고, 일회성 이벤트(홈 이동, 저장 실패 안내)를 처리한다.
 * 다시 로그인해야 하면 안내한 뒤 로그인으로 간다. 이것은 상태라서 안내 중에 화면이 다시 만들어져도 다시 안내하고 간다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onFinished 온보딩을 마쳤거나 이미 마친 회원일 때. :app이 온보딩을 백스택에서 지우고 홈으로 간다
 * @param onLoginRequired 토큰이 통하지 않을 때. :app이 온보딩을 백스택에서 지우고 로그인으로 간다
 */
@Composable
fun OnboardingRoute(
    onFinished: () -> Unit,
    onLoginRequired: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.onGEntered() }
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnLoginRequired by rememberUpdatedState(onLoginRequired)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                OnboardingEvent.Finished -> currentOnFinished()
                OnboardingEvent.SubmitFailed ->
                    launch {
                        val result =
                            snackbarHostState.showSnackbar(
                                KkugiSnackbarVisuals(
                                    message = OnboardingTexts.SUBMIT_FAILED,
                                    actionLabel = OnboardingTexts.RETRY,
                                    tone = KkugiSnackbarTone.Critical,
                                    duration = SnackbarDuration.Long,
                                ),
                            )
                        if (result == SnackbarResult.ActionPerformed) viewModel.onGRetry()
                    }
            }
        }
    }

    // 안내를 닫거나 "로그인"을 누르면 로그인 화면으로 간다
    LaunchedEffect(uiState.loginRequired) {
        if (!uiState.loginRequired) return@LaunchedEffect
        snackbarHostState.showSnackbar(
            KkugiSnackbarVisuals(
                message = OnboardingTexts.LOGIN_REQUIRED,
                actionLabel = OnboardingTexts.LOGIN,
                tone = KkugiSnackbarTone.Critical,
                duration = SnackbarDuration.Short,
            ),
        )
        currentOnLoginRequired()
    }

    // 첫 단계에서는 뒤로 가기를 받지 않고 시스템(이전 화면 복귀)에 맡긴다
    BackHandler(enabled = uiState.step != OnboardingStep.NICKNAME, onBack = viewModel::onGBack)

    GTheme {
        GOnboardingScreen(
            uiState = uiState,
            actions =
                OnboardingActions(
                    onHealthGoalSelect = viewModel::onHealthGoalSelect,
                    onGenderSelect = viewModel::onGenderSelect,
                    onBirthDateChange = viewModel::onBirthDateChange,
                    onHeightChange = viewModel::onHeightChange,
                    onWeightChange = viewModel::onWeightChange,
                    onActivityLevelSelect = viewModel::onActivityLevelSelect,
                    onNicknameChange = viewModel::onNicknameChange,
                    onNext = viewModel::onGNext,
                    onBack = viewModel::onGBack,
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}
