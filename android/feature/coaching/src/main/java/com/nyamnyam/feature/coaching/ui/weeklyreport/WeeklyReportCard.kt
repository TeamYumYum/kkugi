package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/**
 * 성장 탭 위쪽에 꽂는 카드(플랜 S15P31E101-461 D2·D3·D8). :app이 성장 홈의 카드 자리에 넣는다. growth 모듈은 이 카드를 모른다.
 * 화면이 다시 보일 때마다 최신 리포트를 확인한다. 그래서 리포트를 열고 돌아오면 도착 카드가 작은 진입 줄로 바뀐다(525 D1).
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

/**
 * 무상태 카드. 새 리포트면 도착 카드, 이미 본 최신 리포트면 작은 진입 줄(플랜 S15P31E101-525 D1)을 그린다.
 * [WeeklyReportCardState.Hidden]이면 아무것도 그리지 않는다
 */
@Composable
fun WeeklyReportCard(
    state: WeeklyReportCardState,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        WeeklyReportCardState.Hidden -> Unit
        is WeeklyReportCardState.Visible ->
            GCard(
                modifier.fillMaxWidth(),
                onClick = { onOpen(state.weekStartDate.toString()) },
                color = GTheme.colors.primarySoft,
            ) {
                // 꾸기 얼굴을 앞에 두어 리포트가 코칭에서 온 것임을 알린다(S15P31E101-604)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
                    GCharacter("f-spark", Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
                    Column(Modifier.weight(1f)) {
                        GText(WeeklyReportTexts.CARD_TITLE, style = GTheme.typography.section)
                        GText(WeeklyReportTexts.cardCaption(state.weekStartDate), style = GTheme.typography.input)
                    }
                }
            }
        is WeeklyReportCardState.Entry ->
            GCard(modifier.fillMaxWidth(), onClick = { onOpen(state.weekStartDate.toString()) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                    GIcon("chart", null, tint = GTheme.colors.primaryInk)
                    GText(WeeklyReportTexts.ENTRY_TITLE, Modifier.weight(1f), style = GTheme.typography.button)
                    GText(WeeklyReportTexts.weekLabel(state.weekStartDate), color = GTheme.colors.muted)
                }
            }
    }
}
