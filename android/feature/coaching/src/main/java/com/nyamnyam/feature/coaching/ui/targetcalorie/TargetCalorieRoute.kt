package com.nyamnyam.feature.coaching.ui.targetcalorie

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiSnackbarTone
import com.nyamnyam.designsystem.component.KkugiSnackbarVisuals
import com.nyamnyam.designsystem.g.GTheme

/**
 * 목표 칼로리 화면의 진입점(S15P31E101-500). 홈 칼로리 카드를 누르면 :app의 내비게이션 그래프가 이 Route로 보낸다(ADR-05, ADR-0028).
 * 토큰이 통하지 않으면 로그인으로, 온보딩 전 회원이면 온보딩으로 간다. 이동을 기다리는 동안 시스템 뒤로를 막는다(체중 기록과 같다).
 *
 * @param onBack 앱바 뒤로. :app이 이전 화면으로 돌아간다
 * @param onLoginRequired 토큰이 통하지 않을 때. :app이 백스택을 지우고 로그인으로 간다
 * @param onOnboardingRequired 서버가 온보딩 전 회원으로 볼 때. :app이 백스택을 지우고 온보딩으로 간다
 * @param onOpenWeightRecords 근거 아래 "체중 기록하기". 없으면 그 줄을 그리지 않는다(S15P31E101-604 D4)
 */
@Composable
fun TargetCalorieRoute(
    onBack: () -> Unit,
    onLoginRequired: () -> Unit,
    onOnboardingRequired: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenWeightRecords: (() -> Unit)? = null,
    viewModel: TargetCalorieViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnLoginRequired by rememberUpdatedState(onLoginRequired)
    val currentOnOnboardingRequired by rememberUpdatedState(onOnboardingRequired)
    val leaving = uiState.exit != null
    val keyboard = LocalSoftwareKeyboardController.current

    BackHandler(enabled = leaving) {}

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val (message, tone) =
                when (event) {
                    is TargetCalorieEvent.Saved -> TargetCalorieTexts.savedFromTomorrow(event.targetKcal) to KkugiSnackbarTone.Default
                    TargetCalorieEvent.Recalculated -> TargetCalorieTexts.RECALCULATED to KkugiSnackbarTone.Default
                    TargetCalorieEvent.RecalcConflict -> TargetCalorieTexts.RECALC_CONFLICT to KkugiSnackbarTone.Default
                    TargetCalorieEvent.RecalcUnavailable -> TargetCalorieTexts.RECALC_UNAVAILABLE to KkugiSnackbarTone.Critical
                    TargetCalorieEvent.NetworkFailed -> TargetCalorieTexts.NETWORK_FAILED to KkugiSnackbarTone.Critical
                    TargetCalorieEvent.Failed -> TargetCalorieTexts.FAILED to KkugiSnackbarTone.Critical
                    TargetCalorieEvent.RecalcFailed -> TargetCalorieTexts.RECALC_FAILED to KkugiSnackbarTone.Critical
                    TargetCalorieEvent.RecalcDismissed -> TargetCalorieTexts.RECALC_DISMISSED to KkugiSnackbarTone.Default
                    TargetCalorieEvent.RecalculatedReloadFailed ->
                        TargetCalorieTexts.RECALCULATED_RELOAD_FAILED to KkugiSnackbarTone.Default
                }
            // 저장하면 키보드를 닫아 아래 안내가 가려지지 않게 한다(리뷰 U2)
            if (event is TargetCalorieEvent.Saved) keyboard?.hide()
            snackbarHostState.showSnackbar(KkugiSnackbarVisuals(message = message, tone = tone, duration = SnackbarDuration.Short))
        }
    }

    LaunchedEffect(uiState.exit) {
        when (uiState.exit) {
            TargetCalorieExit.LOGIN -> currentOnLoginRequired()
            TargetCalorieExit.ONBOARDING -> currentOnOnboardingRequired()
            null -> Unit
        }
    }

    GTheme {
        GTargetCalorieScreen(
            uiState = uiState,
            actions =
                TargetCalorieActions(
                    onBack = { if (!leaving) onBack() },
                    onRetryLoad = viewModel::onRetryLoad,
                    onInputChange = viewModel::onInputChange,
                    onSave = viewModel::onSave,
                    onRecalculate = viewModel::onRecalculate,
                    onDismissRecalc = viewModel::onDismissRecalc,
                    onOpenWeightRecords = onOpenWeightRecords?.let { open -> { if (!leaving) open() } },
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}
