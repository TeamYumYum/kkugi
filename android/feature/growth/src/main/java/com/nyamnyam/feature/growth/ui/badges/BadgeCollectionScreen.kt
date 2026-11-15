package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples

/**
 * 배지 모음(플랜 S15P31E101-260 설계 결정 8). 받은 배지와 아직 잠긴 배지를 함께 보여 주고, 받은 배지는 받은 날짜까지 알려 준다.
 * 칸은 서버가 준 배지를 그대로 그리므로 서버가 종류를 늘리면 화면을 고치지 않아도 늘어난다. 배지 상세 화면은 두지 않아서 여기서는 누를 곳이 없다.
 *
 * 상태와 콜백만 받는 무상태 화면이다(규칙 screen-no-viewmodel-param). 상태 수집은 [BadgeCollectionRoute]가 맡는다.
 */
@Composable
fun BadgeCollectionScreen(
    uiState: BadgeCollectionUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(title = BadgeTexts.COLLECTION_TITLE, onBack = onBack) {
            if (!uiState.isLoading) KkugiAppBarTextAction(text = "새로고침", onClick = onRefresh)
        }
        val badges = uiState.badges
        when {
            badges != null ->
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = spacing.x6)) {
                    if (uiState.hasError) {
                        KkugiCallout(
                            text = "최신 기록을 불러오지 못해 이전 값을 보여 드려요. 새로고침으로 다시 확인해 주세요.",
                            modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x3),
                        )
                    }
                    KkugiSectionHeader(title = BadgeTexts.sectionTitle(earnedCount(badges)))
                    if (badges.isEmpty()) {
                        Text(
                            text = BadgeTexts.COLLECTION_EMPTY,
                            color = KkugiTheme.colors.fgNeutralSubtle,
                            style = KkugiTheme.typography.t3,
                            modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x3),
                        )
                    } else {
                        BadgeRow(badges = badges, large = true, withDate = true)
                    }
                    KkugiCallout(
                        title = "배지는 이렇게 받아요",
                        text = BadgeTexts.COLLECTION_HINT,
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
                    Text("배지를 불러오지 못했어요.", color = KkugiTheme.colors.fgNeutral, style = KkugiTheme.typography.t5)
                    Spacer(Modifier.height(spacing.x4))
                    KkugiButton(text = "다시 시도", onClick = onRefresh)
                }
            else -> Spacer(Modifier.weight(1f))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun BadgeCollectionScreenPreview() {
    KkugiTheme {
        BadgeCollectionScreen(
            uiState = BadgeCollectionUiState(isLoading = false, badges = GrowthSamples.ongoing.toBadges()),
            onBack = {},
            onRefresh = {},
        )
    }
}
