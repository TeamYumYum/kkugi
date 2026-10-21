package com.nyamnyam.feature.member.ui.memberhome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [MemberHomeScreen]에 넘긴다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 * 로그아웃을 마치면 화면을 옮기지 않는다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다(S15P31E101-134 설계 결정 7).
 */
@Composable
fun MemberHomeRoute(
    modifier: Modifier = Modifier,
    viewModel: MemberHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    MemberHomeScreen(
        uiState = uiState,
        onRefresh = viewModel::onRefresh,
        onLogout = viewModel::onLogout,
        modifier = modifier,
    )
}
