package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 성장 탭 뱃지 줄의 메달 크기와, 뱃지 모음 화면의 더 큰 메달 크기 */
internal val MEDAL_SIZE = 54.dp
internal val MEDAL_SIZE_LARGE = 72.dp

/** 메달 안 아이콘 크기 */
private val MEDAL_ICON_SIZE = 24.dp
private val MEDAL_ICON_SIZE_LARGE = 32.dp

/**
 * 뱃지 한 칸(플랜 S15P31E101-260 설계 결정 7·12). 받은 뱃지는 색이 있고, 잠긴 뱃지는 회색이다.
 * 색만으로 구분하지 않도록 아래 글자로도 받음·잠김을 알린다(규격 7.5).
 * 화면 읽기 도구에는 "식단 7일 뱃지, 받았어요"처럼 한 문장으로 읽힌다. 뱃지 모음에서는 받은 날짜까지 함께 읽힌다.
 *
 * @param onClick 누를 수 있으면 넘긴다. 성장 탭에서는 뱃지 모음으로 가고, 뱃지 모음에서는 누를 곳이 없어 null이다
 * @param withDate 받은 날짜를 함께 보일지. 뱃지 모음에서만 true다(S15P31E101-300 설계 결정 6)
 */
@Composable
internal fun BadgeMedal(
    badge: BadgeItem,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    withDate: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val description = BadgeTexts.description(badge, withDate = withDate)
    val icon =
        when (medalKindOf(badge)) {
            BadgeMedalKind.LOCKED -> KkugiIcons.lockFill
            BadgeMedalKind.PR -> KkugiIcons.starFill
            BadgeMedalKind.RECORD -> KkugiIcons.trophyFill
            BadgeMedalKind.DIET, BadgeMedalKind.WORKOUT -> if (badge.top) KkugiIcons.crownFill else KkugiIcons.flameFill
        }
    val background =
        when {
            !badge.earned -> colors.bgNeutralWeak
            badge.top -> colors.bgWarningWeak
            else -> colors.bgBrandWeak
        }
    val tint =
        when {
            !badge.earned -> colors.fgDisabled
            badge.top -> colors.fgWarning
            else -> colors.fgBrand
        }
    Column(
        modifier =
            modifier
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.x1),
    ) {
        Box(
            modifier = Modifier.size(if (large) MEDAL_SIZE_LARGE else MEDAL_SIZE).clip(CircleShape).background(background),
            contentAlignment = Alignment.Center,
        ) {
            KkugiIcon(
                icon = icon,
                contentDescription = null,
                size = if (large) MEDAL_ICON_SIZE_LARGE else MEDAL_ICON_SIZE,
                tint = tint,
            )
        }
        Text(
            text = BadgeTexts.label(badge),
            color = colors.fgNeutral,
            style = KkugiTheme.typography.t3.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
        Text(
            text = if (withDate) BadgeTexts.statusWithDate(badge) else BadgeTexts.status(badge),
            color = colors.fgNeutralSubtle,
            style = KkugiTheme.typography.t1,
            textAlign = TextAlign.Center,
        )
    }
}

/** 뱃지 칸을 가로로 고르게 나눈 줄. 성장 탭과 뱃지 모음이 같이 쓴다. 칸 수는 서버가 준 뱃지 수를 따른다 */
@Composable
internal fun BadgeRow(
    badges: List<BadgeItem>,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    withDate: Boolean = false,
    onClickBadge: (() -> Unit)? = null,
    horizontalPadding: Dp = KkugiTheme.spacing.globalGutter,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x1),
    ) {
        badges.forEach { badge ->
            BadgeMedal(
                badge = badge,
                modifier = Modifier.weight(1f),
                large = large,
                withDate = withDate,
                onClick = onClickBadge,
            )
        }
    }
}
