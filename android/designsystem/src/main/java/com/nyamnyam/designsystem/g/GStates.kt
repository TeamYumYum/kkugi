package com.nyamnyam.designsystem.g

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

/** Inline state: the containing screen owns scrolling and request lifecycle. */
@Composable
fun GLoadingState(
    modifier: Modifier = Modifier,
    message: String = "불러오는 중이에요",
) {
    Column(
        modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        CircularProgressIndicator(color = GTheme.colors.primary)
        GText(message, textAlign = TextAlign.Center)
    }
}

/** E2. Callers must only claim that records are preserved when their state confirms it. */
@Composable
fun GErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "잠깐 문제가 생겼어요",
    message: String = "잠시 뒤에 다시 시도해 주세요.",
    onHome: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.cardPadding),
    ) {
        GCharacter("f-wow", Modifier.size(GTheme.spacing.characterHero), contentDescription = null)
        GText(title, style = GTheme.typography.title, textAlign = TextAlign.Center)
        GText(message, color = GTheme.colors.muted, textAlign = TextAlign.Center)
        GButton("다시 시도", onRetry, Modifier.fillMaxWidth())
        if (onHome != null) GButton("홈으로", onHome, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
    }
}

@Composable
fun GEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    message: String = "",
) {
    Column(
        modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GCharacter("f-idle", Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
        GText(title, style = GTheme.typography.section, textAlign = TextAlign.Center)
        if (message.isNotBlank()) GText(message, color = GTheme.colors.muted, textAlign = TextAlign.Center)
    }
}

/** E1. Pass a real, formatted cache timestamp in message when it is available. */
@Composable
fun GOfflineBanner(
    modifier: Modifier = Modifier,
    message: String = "연결이 없어요.",
) {
    Row(
        modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(GTheme.colors.ink, RoundedCornerShape(GTheme.radius.field))
            .padding(GTheme.spacing.gap),
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon("wifi", null, tint = GTheme.colors.surface)
        GText(message, Modifier.weight(1f), style = GTheme.typography.caption, color = GTheme.colors.surface)
    }
}
