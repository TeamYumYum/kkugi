package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeTexts

/** 서버가 제공하는 현재·최고 기록과 이번 주만 보여 준다. 월별·운동 주별 이력은 추측해서 채우지 않는다. */
@Composable
fun StreakDetailScreen(
    uiState: StreakDetailUiState,
    selectedType: StreakType,
    onSelect: (StreakType) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(title = "스트릭", onBack = onBack) {
            if (!uiState.isLoading) KkugiAppBarTextAction(text = "새로고침", onClick = onRefresh)
        }
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup().padding(horizontal = spacing.globalGutter),
            horizontalArrangement = Arrangement.spacedBy(spacing.x2),
        ) {
            StreakType.entries.forEach { type ->
                KkugiChip(text = type.label, selected = selectedType == type, onClick = { onSelect(type) }, role = Role.Tab)
            }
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
                    StreakRecords(content, selectedType)
                    KkugiDivider()
                    if (selectedType == StreakType.DIET) DietWeek(content.week)
                    KkugiCallout(
                        title = "이렇게 쌓이고 끊겨요",
                        text =
                            if (selectedType == StreakType.DIET) {
                                "하루 목표를 달성하면 다음 날 1일이 쌓여요. 달성하지 못한 날이 지나면 0일부터 다시 시작해요. 최고 기록은 그대로 남아요."
                            } else {
                                "주간 운동 목표를 채우면 그 주에 바로 1주가 쌓여요. 목표를 채우지 못한 주가 끝나면 0주가 돼요. 최고 기록은 그대로 남아요."
                            },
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
    type: StreakType,
) {
    val colors = KkugiTheme.colors
    val spacing = KkugiTheme.spacing
    val current = if (type == StreakType.DIET) content.dietCurrent else content.workoutCurrent
    val best = if (type == StreakType.DIET) content.dietBest else content.workoutBest
    val tint = if (type == StreakType.DIET) colors.fgBrand else colors.fgInformative
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x6),
        horizontalArrangement = Arrangement.spacedBy(spacing.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
            Text("지금 연속", color = colors.fgNeutralMuted, style = KkugiTheme.typography.t4)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.x2)) {
                KkugiIcon(if (type == StreakType.DIET) KkugiIcons.flameFill else KkugiIcons.dumbbell, null, size = 28.dp, tint = tint)
                Text("$current${type.unit}", color = tint, style = KkugiTheme.typography.t10.copy(fontWeight = FontWeight.Bold))
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(spacing.x2),
        ) {
            Text("최고 기록", color = colors.fgNeutralMuted, style = KkugiTheme.typography.t4)
            Text("$best${type.unit}", color = colors.fgNeutral, style = KkugiTheme.typography.t8.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun DietWeek(week: List<StreakDay>) {
    val spacing = KkugiTheme.spacing
    KkugiSectionHeader(title = "이번 주 식단 기록")
    Text(
        text = "${week.first().date} ~ ${week.last().date}",
        modifier = Modifier.padding(horizontal = spacing.globalGutter),
        color = KkugiTheme.colors.fgNeutralMuted,
        style = KkugiTheme.typography.t3,
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x4),
        horizontalArrangement = Arrangement.spacedBy(spacing.x1),
    ) {
        week.forEach { day -> StreakDayCell(day, Modifier.weight(1f)) }
    }
    Text(
        text = "오늘의 결과는 자정이 지난 뒤 반영돼요. 기록 없음은 아직 판정 결과가 없는 날이에요.",
        modifier = Modifier.padding(horizontal = spacing.globalGutter),
        color = KkugiTheme.colors.fgNeutralMuted,
        style = KkugiTheme.typography.t3,
    )
}

@Composable
private fun StreakDayCell(
    day: StreakDay,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val achieved = day.status == StreakDayStatus.ACHIEVED
    val today = day.status == StreakDayStatus.TODAY
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = "${day.date}, ${day.status.label}" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
    ) {
        Text(
            if (today) "오늘" else GrowthHomeTexts.dayShortName(day.date.dayOfWeek),
            color = colors.fgNeutralMuted,
            style = KkugiTheme.typography.t2,
        )
        Box(
            modifier =
                Modifier
                    .size(34.dp)
                    .background(if (achieved) colors.bgBrandWeak else colors.bgNeutralWeak, CircleShape)
                    .border(2.dp, if (today) colors.fgBrand else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("${day.date.dayOfMonth}", color = colors.fgNeutral, style = KkugiTheme.typography.t4)
        }
        Text(day.status.label, color = colors.fgNeutralMuted, style = KkugiTheme.typography.t2, textAlign = TextAlign.Center)
    }
}

@Preview(showBackground = true)
@Composable
private fun StreakDetailPreview() {
    KkugiTheme {
        StreakDetailScreen(
            StreakDetailUiState(isLoading = false, content = GrowthSamples.afterMiss.toDetailContent()),
            StreakType.DIET,
            {},
            {},
            {},
        )
    }
}
