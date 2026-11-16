package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nyamnyam.designsystem.g.GBadgeEarnedSheet
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts

/** 성장 탭의 배지와 다음 단계 안내를 공통 획득 시트의 문구로 바꾼다. */
@Composable
internal fun BadgeEarnedSheet(
    badge: BadgeItem,
    next: BadgeItem?,
    onDismiss: () -> Unit,
    onOpenCollection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GBadgeEarnedSheet(
        title = BadgeTexts.earnedTitle(badge),
        description = BadgeTexts.earnedDescription(badge, next),
        earnedOn = badge.earnedOn?.let(BadgeTexts::earnedOn),
        onDismiss = onDismiss,
        modifier = modifier,
        newLabel = BadgeTexts.SHEET_NEW,
        confirmLabel = BadgeTexts.SHEET_CONFIRM,
        secondaryLabel = BadgeTexts.SHEET_COLLECTION,
        onSecondaryClick = onOpenCollection,
        badgeCode = badge.code,
    )
}
