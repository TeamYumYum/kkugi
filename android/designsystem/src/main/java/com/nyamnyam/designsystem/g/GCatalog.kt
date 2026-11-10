package com.nyamnyam.designsystem.g

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

/** G components with local input, selection, and a dismissible sheet. No repositories or API calls. */
@Composable
fun GCatalog(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
) {
    var nickname by rememberSaveable { mutableStateOf("튼튼이") }
    var selected by rememberSaveable { mutableStateOf(true) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var badgeSheet by rememberSaveable { mutableStateOf(false) }
    val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Column(
        modifier.then(scroll).padding(GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar("시안 G · 공통 부품")
        GGridBackground(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(GTheme.spacing.medium)) {
                GCharacter("wave", Modifier.size(GTheme.spacing.characterHero))
                GText("꾸준히 기록하는 뻐꾸기", style = GTheme.typography.title)
            }
        }
        GSectionHeading("버튼")
        GButtonTone.entries.forEach { tone ->
            GButton(tone.name, onClick = { sheet = true }, modifier = Modifier.fillMaxWidth(), tone = tone)
        }
        GButton("준비 중", {}, enabled = false, modifier = Modifier.fillMaxWidth())
        GSectionHeading("카드와 선택")
        GCard(Modifier.fillMaxWidth()) {
            GText("오늘 남은 칼로리", color = GTheme.colors.muted)
            GText("610 kcal", style = GTheme.typography.number)
            GProgressBar(1240f / 1850f)
        }
        GSelectionCard("체중 줄이기", "하루 목표를 조금 낮게 잡아요", selected, { selected = !selected })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            GChip("선택됨", selected, { selected = !selected })
            GChip("선택 안 함", !selected, { selected = !selected })
        }
        GSectionHeading("화면 상태")
        GLoadingState()
        GErrorState(onRetry = { sheet = true }, onHome = { sheet = true })
        GEmptyState("아직 기록이 없어요", message = "첫 기록을 남겨 주세요")
        GOfflineBanner()
        GSectionHeading("입력")
        GTextField(nickname, { nickname = it }, "닉네임", placeholder = "이름을 입력해 주세요", supportingText = "로컬 예시 입력입니다")
        GSectionHeading("꾸기 · 안내 · 진행")
        GSpeechBubble("점심 든든했겠다! 저녁은 가볍게 가자")
        GCallout("이 카탈로그는 예시 데이터를 사용해요")
        GStreakDays(listOf(true, null, false, false, false, false, false))
        GProgressRing(0.67f, Modifier.size(GTheme.spacing.characterSmall))
        GButton("시트 열기", { sheet = true }, modifier = Modifier.fillMaxWidth())
        GButton("뱃지 획득 시트 열기", { badgeSheet = true }, modifier = Modifier.fillMaxWidth())
        GSectionHeading("시안 G 아이콘 ${GAssets.icons.size}개")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            GAssets.icons.keys.forEach { GIcon(it, it) }
        }
        GSectionHeading("꾸기 포즈 ${GAssets.characters.size}개")
        FlowRow {
            GAssets.characters.keys.forEach { GCharacter(it, Modifier.size(GTheme.spacing.characterSmall)) }
        }
    }
    if (badgeSheet) {
        GBadgeEarnedSheet(
            title = "첫 식사 뱃지를 받았어요",
            description = "첫 식사를 기록했어요.",
            earnedOn = "11월 10일",
            onDismiss = { badgeSheet = false },
            secondaryLabel = "뱃지 모음 보기",
            onSecondaryClick = { badgeSheet = false },
        )
    }
    if (sheet) {
        GSheet({ sheet = false }, "시트 예시") {
            GSpeechBubble("닫기 버튼이나 바깥 영역으로 돌아갈 수 있어요")
            GButton("닫기", { sheet = false }, Modifier.fillMaxWidth())
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun GCatalogPreview() {
    GTheme { GCatalog() }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 780, fontScale = 1.3f)
@Composable
private fun GCatalogLargeFontPreview() {
    GTheme { GCatalog() }
}
