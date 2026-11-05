package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/**
 * 성장 탭 위쪽에 꽂는 카드(플랜 S15P31E101-461 D2·D3·D8). :app이 성장 홈의 카드 자리에 넣는다. growth 모듈은 이 카드를 모른다.
 * 화면이 다시 보일 때마다 최신 리포트를 확인한다. 그래서 리포트를 열고 돌아오면 카드가 사라진다.
 *
 * @param onOpen 카드를 눌렀다. 리포트의 주(ISO 날짜)를 넘기고 :app이 리포트 화면으로 간다
 */
@Composable
fun WeeklyReportCardRoute(
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WeeklyReportCardViewModel = hiltViewModel(),
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    WeeklyReportCard(state = state, onOpen = onOpen, modifier = modifier)
}

/** 무상태 카드. [WeeklyReportCardState.Hidden]이면 아무것도 그리지 않는다 */
@Composable
fun WeeklyReportCard(
    state: WeeklyReportCardState,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state !is WeeklyReportCardState.Visible) return
    GCard(
        modifier.fillMaxWidth(),
        onClick = { onOpen(state.weekStartDate.toString()) },
        color = GTheme.colors.primarySoft,
    ) {
        GText(WeeklyReportTexts.CARD_TITLE, style = GTheme.typography.section)
        GText(WeeklyReportTexts.cardCaption(state.weekStartDate))
    }
}
