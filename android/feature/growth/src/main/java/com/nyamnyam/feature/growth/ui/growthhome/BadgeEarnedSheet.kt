package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeSize
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts

/** 획득 시트의 메달 크기와 그 안 아이콘 크기(화면 설계 `growth-badge-sheet`) */
private val SHEET_MEDAL_SIZE = 112.dp
private val SHEET_MEDAL_ICON_SIZE = 48.dp

/**
 * 뱃지 획득 바텀시트(REQ-GROWTH-08, S15P31E101-301). 받은 뒤 성장 탭을 열면 한 번 뜬다.
 *
 * 받았다는 사실과 표시명·설명은 모두 서버가 정한 값을 그대로 보여 준다. 화면이 스트릭으로 추정하지 않는다(ADR-0016).
 * 메달 색과 아이콘 규칙은 뱃지 모음의 [com.nyamnyam.feature.growth.ui.badges.BadgeMedal]과 같게 두어,
 * 시트에서 본 메달과 모음에서 보는 메달이 어긋나지 않게 한다.
 *
 * 닫기는 [onDismiss]로만 알린다. 시트를 치우는 일은 부르는 쪽이 이 함수를 구성에서 빼서 한다.
 *
 * @param badge 띄울 뱃지. 받은 뱃지만 넘어온다
 * @param next 같은 묶음에서 다음에 받을 뱃지. 없으면 null이고 그 안내 문장을 빼고 그린다
 * @param onOpenCollection "뱃지 모음 보기"를 눌렀을 때. 시트도 함께 닫는다
 */
@Composable
internal fun BadgeEarnedSheet(
    badge: BadgeItem,
    next: BadgeItem?,
    onDismiss: () -> Unit,
    onOpenCollection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val spacing = KkugiTheme.spacing
    KkugiBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = BadgeTexts.earnedTitle(badge),
        description = BadgeTexts.earnedDescription(badge, next),
        header = {
            Box(
                modifier =
                    Modifier
                        .size(SHEET_MEDAL_SIZE)
                        .align(Alignment.CenterHorizontally)
                        .background(if (badge.top) colors.bgWarningWeak else colors.bgBrandWeak, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                KkugiIcon(
                    if (badge.top) KkugiIcons.crownFill else KkugiIcons.flameFill,
                    contentDescription = null,
                    size = SHEET_MEDAL_ICON_SIZE,
                    tint = if (badge.top) colors.fgWarning else colors.fgBrand,
                )
            }
        },
        footer = {
            KkugiButton(BadgeTexts.SHEET_CONFIRM, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            KkugiButton(
                BadgeTexts.SHEET_COLLECTION,
                onClick = onOpenCollection,
                modifier = Modifier.fillMaxWidth(),
                size = KkugiButtonSize.Medium,
                variant = KkugiButtonVariant.Ghost,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.x2, Alignment.CenterHorizontally),
        ) {
            KkugiBadge(BadgeTexts.label(badge), tone = KkugiBadgeTone.Brand, size = KkugiBadgeSize.Large)
            badge.earnedOn?.let {
                KkugiBadge(BadgeTexts.earnedOn(it), tone = KkugiBadgeTone.Neutral, size = KkugiBadgeSize.Large)
            }
        }
    }
}
