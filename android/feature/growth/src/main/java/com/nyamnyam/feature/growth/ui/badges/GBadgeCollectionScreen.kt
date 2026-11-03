package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/** G2. 서버가 정한 이름·획득일·조건을 그대로 그린다. */
@Composable
fun GBadgeCollectionScreen(
    uiState: BadgeCollectionUiState,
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
    ) {
        GAppBar("뱃지", onBack = onBack)
        val badges = uiState.badges?.filter { it.category != "PR" }
        if (badges == null) {
            if (uiState.hasError) GText("뱃지를 불러오지 못했어요.") else CircularProgressIndicator()
        } else {
            if (uiState.hasError) GCallout("최신 기록을 불러오지 못해 이전 값을 보여 드려요.")
            GText(BadgeTexts.sectionTitle(earnedCount(badges)), style = GTheme.typography.section)
            if (badges.isEmpty()) GText(BadgeTexts.COLLECTION_EMPTY)
            badges.groupBy { it.category }.forEach { (category, group) ->
                GText(
                    when (category) {
                        "DIET" -> "식단 스트릭"
                        "WORKOUT" -> "운동 스트릭"
                        else -> "기록 뱃지"
                    },
                    style = GTheme.typography.section,
                )
                GText("${earnedCount(group)} / ${group.size}", color = GTheme.colors.muted)
                group.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                        row.forEach { badge ->
                            GCard(
                                Modifier
                                    .weight(
                                        1f,
                                    ).clearAndSetSemantics { contentDescription = BadgeTexts.description(badge, withDate = true) },
                                color = if (badge.earned) GTheme.colors.primarySoft else GTheme.colors.neutral,
                            ) {
                                Box(
                                    Modifier.size(62.dp).background(GTheme.colors.surface, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    GIcon(
                                        if (badge.earned) "badge" else "lock",
                                        null,
                                        tint = if (badge.earned) GTheme.colors.primaryInk else GTheme.colors.muted,
                                    )
                                }
                                GText(badge.name, style = GTheme.typography.label)
                                GText(badge.earnedOn?.toString() ?: "아직 받지 않았어요", style = GTheme.typography.caption)
                                badge.remainingDays?.let { GText("${it}일 남음", style = GTheme.typography.caption) }
                            }
                        }
                    }
                }
            }
            GCallout("기록을 쌓으면 뱃지를 받을 수 있어요. 받은 뱃지는 스트릭이 끊겨도 남아요.")
        }
        GButton(if (uiState.hasError) "다시 시도" else "새로고침", onRefresh, enabled = !uiState.isLoading)
    }
}
