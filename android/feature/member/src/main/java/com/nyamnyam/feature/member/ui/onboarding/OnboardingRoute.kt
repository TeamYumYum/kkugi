package com.nyamnyam.feature.member.ui.onboarding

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
import kotlinx.coroutines.launch

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [OnboardingScreen]에 넘기고, 일회성 이벤트(홈 이동, 저장 실패 안내)를 처리한다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onFinished 온보딩을 마쳤거나 이미 마친 회원일 때. :app이 온보딩을 백스택에서 지우고 홈으로 간다
 * @param backHandler 시스템 뒤로 가기를 받는 자리. 이 모듈에는 `BackHandler`가 든 activity-compose가 없어 :app이 넘긴다.
 * `enabled`가 거짓이면 뒤로 가기를 받지 않고 시스템에 맡긴다
 */
@Composable
fun OnboardingRoute(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnFinished by rememberUpdatedState(onFinished)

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
                        if (result == SnackbarResult.ActionPerformed) viewModel.onRetry()
                    }
            }
        }
    }

    backHandler(uiState.handlesBack, viewModel::onBack)

    OnboardingScreen(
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
                onNext = viewModel::onNext,
                onBack = viewModel::onBack,
            ),
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}
