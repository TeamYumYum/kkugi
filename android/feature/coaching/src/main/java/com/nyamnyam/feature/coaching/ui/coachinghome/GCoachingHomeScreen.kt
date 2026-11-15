package com.nyamnyam.feature.coaching.ui.coachinghome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/** 조회 계약이 없는 골격에서는 리포트 값이나 진입 버튼을 만들지 않는다. */
@Composable
fun GCoachingHomeScreen(
    uiState: CoachingHomeUiState,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .verticalScroll(rememberScrollState())
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar("코칭", padHorizontal = false)
        if (uiState.isLoading) {
            CircularProgressIndicator()
            GText("불러오는 중이에요")
        } else {
            GText("아직 표시할 코칭 내용이 없어요", color = GTheme.colors.muted)
        }
        GButton("새로고침", onRefresh, enabled = !uiState.isLoading)
    }
}
