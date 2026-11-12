package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples

/** 이전 디자인 샘플은 두 기록을 함께 보여 준다. 실제 경로는 G 화면을 사용한다. */
@Composable
fun StreakDetailScreen(
    uiState: StreakDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(title = "스트릭", onBack = onBack) {
            if (!uiState.isLoading) KkugiAppBarTextAction(text = "새로고침", onClick = onRefresh)
        }
        val content = uiState.content
        when {
            content != null ->
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = spacing.x6),
                ) {
                    if (uiState.hasError) {
                        KkugiCallout(
                            text = "최신 기록을 불러오지 못해 이전 값을 보여 드려요. 새로고침으로 다시 확인해 주세요.",
                            modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x3),
                        )
                    }
                    StreakRecords(content, diet = true)
                    StreakRecords(content, diet = false)
                    KkugiDivider()
                    KkugiCallout(
                        title = "이렇게 쌓이고 끊겨요",
                        text =
                            "식단은 하루 목표를 달성하면 다음 날 1일이 쌓여요. 달성하지 못한 날이 지나면 0일부터 다시 시작해요. " +
                                "운동은 주간 목표를 채우면 바로 1주가 쌓여요. 채우지 못한 주가 끝나면 0주가 돼요. 최고 기록은 그대로 남아요.",
                        tone = KkugiCalloutTone.Warning,
                        modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x4),
                    )
                }
            uiState.hasError ->
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(spacing.globalGutter),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("기록을 불러오지 못했어요.", color = KkugiTheme.colors.fgNeutral, style = KkugiTheme.typography.t5)
                    Spacer(Modifier.height(spacing.x4))
                    KkugiButton(text = "다시 시도", onClick = onRefresh)
                }
            else ->
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.clearAndSetSemantics { contentDescription = "스트릭 기록 불러오는 중" })
                }
        }
    }
}

@Composable
private fun StreakRecords(
    content: StreakDetailContent,
    diet: Boolean,
) {
    val colors = KkugiTheme.colors
    val spacing = KkugiTheme.spacing
    val current = if (diet) content.dietCurrent else content.workoutCurrent
    val best = if (diet) content.dietBest else content.workoutBest
    val tint = if (diet) colors.fgBrand else colors.fgInformative
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x6),
        horizontalArrangement = Arrangement.spacedBy(spacing.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
            Text("지금 연속", color = colors.fgNeutralMuted, style = KkugiTheme.typography.t4)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.x2)) {
                KkugiIcon(if (diet) KkugiIcons.flameFill else KkugiIcons.dumbbell, null, size = 28.dp, tint = tint)
                Text(
                    "$current${if (diet) "일" else "주"}",
                    color = tint,
                    style = KkugiTheme.typography.t10.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(spacing.x2),
        ) {
            Text("최고 기록", color = colors.fgNeutralMuted, style = KkugiTheme.typography.t4)
            Text(
                "$best${if (diet) "일" else "주"}",
                color = colors.fgNeutral,
                style = KkugiTheme.typography.t8.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun StreakDetailPreview() {
    KkugiTheme {
        StreakDetailScreen(
            StreakDetailUiState(isLoading = false, content = GrowthSamples.afterMiss.toDetailContent()),
            {},
            {},
        )
    }
}
