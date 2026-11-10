package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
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

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [WeightRecordScreen]에 넘기고, 일회성 이벤트(스낵바)를 처리한다.
 * 토큰이 통하지 않으면 로그인으로, 온보딩 전 회원이면 온보딩으로 간다. 이동을 기다리는 동안 시스템 뒤로를 막는다(마이 화면과 같다).
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onBack 앱바 뒤로. :app이 이전 화면으로 돌아간다
 * @param onLoginRequired 토큰이 통하지 않을 때. :app이 백스택을 지우고 로그인으로 간다
 * @param onOnboardingRequired 서버가 온보딩 전 회원으로 볼 때. :app이 백스택을 지우고 온보딩으로 간다
 */
@Composable
fun WeightRecordRoute(
    onBack: () -> Unit,
    onLoginRequired: () -> Unit,
    onOnboardingRequired: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WeightRecordViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnLoginRequired by rememberUpdatedState(onLoginRequired)
    val currentOnOnboardingRequired by rememberUpdatedState(onOnboardingRequired)
    val leaving = uiState.exit != null

    BackHandler(enabled = leaving) {}

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val (message, tone) =
                when (event) {
                    is WeightRecordEvent.Saved ->
                        (if (event.created) WeightRecordTexts.SAVED else WeightRecordTexts.REPLACED) to
                            KkugiSnackbarTone.Default
                    WeightRecordEvent.SaveNetworkFailed -> WeightRecordTexts.SAVE_NETWORK_FAILED to KkugiSnackbarTone.Critical
                    WeightRecordEvent.SaveFailed -> WeightRecordTexts.SAVE_FAILED to KkugiSnackbarTone.Critical
                }
            snackbarHostState.showSnackbar(KkugiSnackbarVisuals(message = message, tone = tone, duration = SnackbarDuration.Short))
        }
    }

    LaunchedEffect(uiState.exit) {
        when (uiState.exit) {
            WeightRecordExit.LOGIN -> currentOnLoginRequired()
            WeightRecordExit.ONBOARDING -> currentOnOnboardingRequired()
            null -> Unit
        }
    }

    GTheme {
        GWeightRecordScreen(
            uiState = uiState,
            actions =
                WeightRecordActions(
                    onBack = { if (!leaving) onBack() },
                    onRetryLoad = viewModel::onRetryLoad,
                    onDecrease = viewModel::onDecrease,
                    onIncrease = viewModel::onIncrease,
                    onStartEditing = viewModel::onStartEditing,
                    onEditingChange = viewModel::onEditingChange,
                    onCommitEditing = { viewModel.onCommitEditing() },
                    onSave = viewModel::onSave,
                    onSelectPeriod = viewModel::onSelectPeriod,
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}
