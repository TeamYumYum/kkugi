package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiColors
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.KkugiTypography

/** 배지 색 계열(규격 6). 알림 점·숫자 배지는 규격에 없어 만들지 않았다. */
enum class KkugiBadgeTone {
    /** 회색. 일반 상태 표시(내가 고침, 대기 중, 요일) */
    Neutral,

    /** 주황. 꾸기 안내(AI 추천, 남은 칼로리, 최근 로그인) */
    Brand,

    /** 초록. 좋아진 상태(UP, 달성) */
    Positive,

    /** 파랑. 진행 중 알림(계산 중, 운동 기록) */
    Informative,

    /** 노랑. 주의(오프라인 기준 시각, PR) */
    Warning,
}

/** 배지 모양(규격 6). 굵기는 [Weak]만 Medium이고 [Solid]와 [Outline]은 Bold다. */
enum class KkugiBadgeVariant {
    /** 연한 면에 진한 글자. 가장 많이 쓴다 */
    Weak,

    /** 진한 면에 흰 글자(경고만 검정 글자). 새 기록처럼 눈에 띄어야 할 때 */
    Solid,

    /** 면 없이 1dp 테두리만. 보조 표시(가정값, AI) */
    Outline,
}

/** 배지 크기(규격 6). 높이, 안쪽 여백, 모서리, 앞 아이콘 크기는 SEED badge 값이다. */
enum class KkugiBadgeSize(
    internal val minHeight: Dp,
    internal val horizontalPadding: Dp,
    internal val verticalPadding: Dp,
    internal val radius: Dp,
    internal val iconSize: Dp,
) {
    /** 높이 20, 글자 t1. 대부분의 배지 */
    Medium(20.dp, 6.dp, 2.dp, 4.dp, 12.dp),

    /** 높이 24, 글자 t2. 시트와 목표 화면의 큰 배지 */
    Large(24.dp, 8.dp, 4.dp, 6.dp, 14.dp),
}

/**
 * 꾸기 배지(규격 6). 예: `KkugiBadge("내가 고침")`, `KkugiBadge("NEW PR", tone = KkugiBadgeTone.Warning, variant = KkugiBadgeVariant.Solid)`
 * 글자는 한 줄이며 넘치면 말줄임한다. [prefixIcon]을 주면 글자 앞에 아이콘이 붙는다.
 * 규격에서 쓰지 않는 조합(예: 파란 Solid, 초록 Outline)은 같은 규칙으로 이어서 채웠다.
 */
@Composable
fun KkugiBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: KkugiBadgeTone = KkugiBadgeTone.Neutral,
    variant: KkugiBadgeVariant = KkugiBadgeVariant.Weak,
    size: KkugiBadgeSize = KkugiBadgeSize.Medium,
    @DrawableRes prefixIcon: Int? = null,
) {
    val colors = badgeColors(KkugiTheme.colors, tone, variant)
    val shape = RoundedCornerShape(size.radius)
    val weight = if (variant == KkugiBadgeVariant.Weak) FontWeight.Medium else FontWeight.Bold
    Row(
        modifier =
            modifier
                .heightIn(min = size.minHeight)
                .background(colors.background, shape)
                .then(if (colors.border != null) Modifier.border(1.dp, colors.border, shape) else Modifier)
                .padding(horizontal = size.horizontalPadding, vertical = size.verticalPadding),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        prefixIcon?.let {
            KkugiIcon(it, contentDescription = null, size = size.iconSize, tint = colors.content)
        }
        Text(
            text = text,
            color = colors.content,
            style = size.textStyle(KkugiTheme.typography).copy(fontWeight = weight),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// 글자는 medium이 t1, large가 t2
private fun KkugiBadgeSize.textStyle(typography: KkugiTypography): TextStyle =
    when (this) {
        KkugiBadgeSize.Medium -> typography.t1
        KkugiBadgeSize.Large -> typography.t2
    }

private class BadgeColors(
    val background: Color,
    val content: Color,
    val border: Color? = null,
)

// 규격 6 표. 표에 없는 조합은 같은 색 계열 규칙(약한 면은 contrast 글자, 진한 면은 흰 글자)으로 채웠다
private fun badgeColors(
    c: KkugiColors,
    tone: KkugiBadgeTone,
    variant: KkugiBadgeVariant,
): BadgeColors =
    when (variant) {
        KkugiBadgeVariant.Weak ->
            when (tone) {
                KkugiBadgeTone.Neutral -> BadgeColors(c.bgNeutralWeak, c.fgNeutralMuted)
                KkugiBadgeTone.Brand -> BadgeColors(c.bgBrandWeak, c.fgBrand)
                KkugiBadgeTone.Positive -> BadgeColors(c.bgPositiveWeak, c.fgPositiveContrast)
                KkugiBadgeTone.Informative -> BadgeColors(c.bgInformativeWeak, c.fgInformativeContrast)
                KkugiBadgeTone.Warning -> BadgeColors(c.bgWarningWeak, c.fgWarningContrast)
            }
        KkugiBadgeVariant.Solid ->
            when (tone) {
                KkugiBadgeTone.Neutral -> BadgeColors(c.bgNeutralSolid, c.staticWhite)
                KkugiBadgeTone.Brand -> BadgeColors(c.bgBrandSolid, c.staticWhite)
                KkugiBadgeTone.Positive -> BadgeColors(c.bgPositiveSolid, c.staticWhite)
                KkugiBadgeTone.Informative -> BadgeColors(c.bgInformativeSolid, c.staticWhite)
                KkugiBadgeTone.Warning -> BadgeColors(c.bgWarningSolid, c.fgOnWarningSolid)
            }
        KkugiBadgeVariant.Outline ->
            when (tone) {
                KkugiBadgeTone.Neutral ->
                    BadgeColors(Color.Transparent, c.fgNeutralMuted, border = c.strokeNeutralMuted)
                KkugiBadgeTone.Brand ->
                    BadgeColors(Color.Transparent, c.fgBrand, border = c.strokeBrandSolid)
                KkugiBadgeTone.Positive ->
                    BadgeColors(Color.Transparent, c.fgPositiveContrast, border = c.bgPositiveSolid)
                KkugiBadgeTone.Informative ->
                    BadgeColors(Color.Transparent, c.fgInformativeContrast, border = c.bgInformativeSolid)
                KkugiBadgeTone.Warning ->
                    BadgeColors(Color.Transparent, c.fgWarningContrast, border = c.bgWarningSolid)
            }
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiBadgePreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 행은 색 계열, 열은 왼쪽부터 Weak, Solid, Outline
            KkugiBadgeTone.entries.forEach { tone ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KkugiBadgeVariant.entries.forEach { variant ->
                        KkugiBadge(text = "${tone.name} ${variant.name}", tone = tone, variant = variant)
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KkugiBadge(text = "대기 중", size = KkugiBadgeSize.Large)
                KkugiBadge(text = "최근 로그인", tone = KkugiBadgeTone.Brand, variant = KkugiBadgeVariant.Solid, size = KkugiBadgeSize.Large)
                KkugiBadge(text = "12:05 기준", tone = KkugiBadgeTone.Warning, prefixIcon = KkugiIcons.clock)
            }
            // 좁은 폭에서 말줄임
            KkugiBadge(text = "아주 긴 배지 글자는 한 줄에서 말줄임으로 잘립니다", modifier = Modifier.padding(end = 200.dp))
        }
    }
}
