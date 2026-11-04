package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import com.nyamnyam.feature.growth.ui.badges.GBadgeMedal
import com.nyamnyam.feature.growth.ui.badges.G_BADGE_MEDAL_SIZE
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeTexts

/** H3. 판정 상태를 합치지 않고 날짜와 함께 표시한다. */
@Composable
fun GStreakDetailScreen(
    uiState: StreakDetailUiState,
    selectedType: StreakType,
    onSelect: (StreakType) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .verticalScroll(rememberScrollState())
            .padding(GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 앱바에 heading을 걸면 뒤로가기 버튼이 제목에 합쳐져 따로 누를 수 없다(설계 결정 8 이탈)
        GAppBar("스트릭", onBack = onBack)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            StreakType.entries.forEach { type ->
                GChip(
                    type.label,
                    selectedType == type,
                    { onSelect(type) },
                    Modifier.semantics {
                        role = Role.Tab
                        contentDescription = if (type == StreakType.DIET) "식단 스트릭 보기" else "운동 스트릭 보기"
                    },
                )
            }
        }
        val content = uiState.content
        if (content == null) {
            if (uiState.hasError) {
                GText("기록을 불러오지 못했어요.")
            } else {
                CircularProgressIndicator(
                    color = GTheme.colors.primary,
                    trackColor = GTheme.colors.line,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = "스트릭 기록 불러오는 중" },
                )
            }
        } else {
            if (uiState.hasError) GCallout("최신 기록을 불러오지 못해 이전 값을 보여 드려요. 새로고침으로 다시 확인해 주세요.")
            val diet = selectedType == StreakType.DIET
            val current = if (diet) content.dietCurrent else content.workoutCurrent
            GText("지금 연속", Modifier.semantics { heading() }, style = GTheme.typography.section)
            GFlame(Modifier.size(84.dp), color = if (diet) GTheme.colors.primary else GTheme.colors.pink)
            GText("$current${selectedType.unit}째", style = GTheme.typography.streak)
            GText(
                if (current == 0) {
                    "오늘부터 다시 시작해요"
                } else if (diet) {
                    "하루 목표를 지키고 있어요"
                } else {
                    "주간 운동 목표를 지키고 있어요"
                },
            )
            GCard(Modifier.fillMaxWidth(), color = GTheme.colors.neutral) {
                GText("최고 기록 ${if (diet) content.dietBest else content.workoutBest}${selectedType.unit}")
                GText(
                    "${if (diet) "운동" else "식단"} 스트릭 ${if (diet) content.workoutCurrent else content.dietCurrent}${if (diet) "주" else "일"}",
                )
            }
            val milestones = if (diet) content.dietMilestones else content.workoutMilestones
            if (milestones.isNotEmpty()) {
                StreakMilestones(if (diet) "식단 마일스톤" else "운동 마일스톤", milestones)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).background(GTheme.colors.line))
            if (diet) {
                GText("이번 주 식단 기록", Modifier.semantics { heading() }, style = GTheme.typography.section)
                if (content.week.isNotEmpty()) {
                    GText("${content.week.first().date} ~ ${content.week.last().date}", color = GTheme.colors.muted)
                }
                // GStreakDays는 미판정과 미달성을 합치므로 여기에서는 쓰지 않는다.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
                ) {
                    content.week.forEach { day ->
                        Column(
                            // 요일과 오늘 표시는 눈으로 보는 단서다. 칸의 의미를 지우고 한 문장으로 읽으므로 설명에도 넣는다
                            Modifier.width(48.dp).clearAndSetSemantics {
                                contentDescription = "${day.date} ${GrowthHomeTexts.dayShortName(day.date.dayOfWeek)}" +
                                    (if (day.status == StreakDayStatus.TODAY) ", 오늘" else "") +
                                    ", ${day.status.label}"
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
                        ) {
                            val today = day.status == StreakDayStatus.TODAY
                            GText(
                                if (today) "오늘" else GrowthHomeTexts.dayShortName(day.date.dayOfWeek),
                                style = GTheme.typography.caption,
                                color = GTheme.colors.muted,
                            )
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .background(
                                        if (day.status == StreakDayStatus.ACHIEVED) GTheme.colors.primarySoft else GTheme.colors.neutral,
                                        CircleShape,
                                    ).then(if (today) Modifier.border(2.dp, GTheme.colors.primary, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                GText("${day.date.dayOfMonth}", style = GTheme.typography.label)
                            }
                            GText(day.status.label, style = GTheme.typography.caption)
                        }
                    }
                }
                GText("오늘의 결과는 자정이 지난 뒤 반영돼요. 기록 없음은 아직 판정 결과가 없는 날이에요.", color = GTheme.colors.muted)
            }
            GText("이렇게 쌓이고 끊겨요", Modifier.semantics { heading() }, style = GTheme.typography.section)
            GCallout(
                if (diet) {
                    "하루 목표를 달성하면 다음 날 1일이 쌓여요. 달성하지 못한 날이 지나면 0일부터 다시 시작해요. 최고 기록은 그대로 남아요."
                } else {
                    "주간 운동 목표를 채우면 그 주에 바로 1주가 쌓여요. 목표를 채우지 못한 주가 끝나면 0주가 돼요. 최고 기록은 그대로 남아요."
                },
            )
        }
        GButton(if (uiState.hasError && content == null) "다시 시도" else "새로고침", onRefresh, enabled = !uiState.isLoading)
        GButton("닫기", onBack, Modifier.fillMaxWidth())
    }
}

// 두 스트릭의 마일스톤을 같은 방식으로 읽을 수 있도록 배치를 공유한다.
@Composable
private fun StreakMilestones(
    title: String,
    badges: List<BadgeItem>,
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        GText(title, Modifier.semantics { heading() }, style = GTheme.typography.section)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
            maxItemsInEachRow = 4,
        ) {
            badges.forEach { badge ->
                Column(
                    Modifier.widthIn(min = G_BADGE_MEDAL_SIZE).weight(1f).clearAndSetSemantics {
                        contentDescription = BadgeTexts.description(badge, withDate = true)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
                ) {
                    GBadgeMedal(badge)
                    GText(
                        badge.name,
                        style = GTheme.typography.label,
                        color = if (badge.earned) GTheme.colors.text else GTheme.colors.muted,
                    )
                    GText(BadgeTexts.status(badge), style = GTheme.typography.caption, color = GTheme.colors.muted)
                }
            }
        }
    }
}
