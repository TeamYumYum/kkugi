package com.nyamnyam.feature.member.ui.withdrawal

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [WithdrawalScreen]에 넘긴다(S15P31E101-286 설계 결정 1). 탈퇴하는 동안과 마친 뒤에는
 * 시스템 뒤로를 막는다. 탈퇴를 마치면 화면을 옮기지 않는다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onBack 앱바의 뒤로. :app이 마이 화면으로 돌아간다
 */
@Composable
fun WithdrawalRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WithdrawalViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val busy = uiState.isWithdrawing || uiState.finished

    BackHandler(enabled = busy) {}

    GTheme {
        GWithdrawalScreen(
            uiState = uiState,
            actions =
                WithdrawalActions(
                    onBack = { if (!busy) onBack() },
                    onWithdraw = viewModel::onWithdrawClicked,
                    onConfirm = viewModel::onConfirm,
                    onDismissConfirm = viewModel::onDismissConfirm,
                ),
            modifier = modifier,
        )
    }
}
