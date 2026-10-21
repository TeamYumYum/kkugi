package com.nyamnyam.feature.member.ui.memberhome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집은 [MemberHomeRoute]가 맡는다. 다른 feature나 :app이 조립할 공개 Composable이다(ADR-05).
 */
@Composable
fun MemberHomeScreen(
    uiState: MemberHomeUiState,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "MemberHome")
        if (uiState.isLoading) {
            CircularProgressIndicator()
        }
        Button(onClick = onRefresh, enabled = !uiState.isLoading) {
            Text(text = "새로고침")
        }
        // 마이 탭이 생기기 전까지의 로그아웃 자리(S15P31E101-134 4장 Q1). 누르는 동안 다시 누를 수 없다
        Button(onClick = onLogout, enabled = !uiState.isLoggingOut && !uiState.loggedOut) {
            Text(text = if (uiState.isLoggingOut) "로그아웃하는 중" else "로그아웃")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MemberHomeScreenPreview() {
    MemberHomeScreen(
        uiState = MemberHomeUiState(),
        onRefresh = {},
        onLogout = {},
    )
}
