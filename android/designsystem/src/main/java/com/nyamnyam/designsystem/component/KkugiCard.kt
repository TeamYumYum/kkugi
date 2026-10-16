package com.nyamnyam.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiColors
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 카드 종류(규격 1). 어느 종류에도 그림자는 없다. */
enum class KkugiCardStyle {
    /** 기본 카드 `box-line`. 흰 면에 1dp 연한 테두리 */
    Line,

    /** 강조 카드. 연한 주황 면에 주황 계열 테두리(저녁 추천, 성장 카드) */
    BrandTint,

    /** 테두리 없는 회색 면 `box-weak`(스트릭 타일, 요약 상자) */
    Weak,
}

/**
 * 꾸기 카드(규격 1). 모서리는 r4(16dp)다.
 * 안쪽 여백은 화면마다 달라서(14, 16, 18 등) [contentPadding]으로 받는다. 카드 사이 간격은 바깥에서 정한다.
 * [onClick]이 있으면 눌리는 동안 어두운 막이 씌워지고(`bgTransparentPressed`), 포커스 링과 버튼 역할이 붙는다.
 * 가로를 채우려면 [modifier]에 `fillMaxWidth()`를 준다.
 */
@Composable
fun KkugiCard(
    modifier: Modifier = Modifier,
    style: KkugiCardStyle = KkugiCardStyle.Line,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = KkugiTheme.colors
    val shape = RoundedCornerShape(KkugiRadius.r4)
    val cardColors = style.colors(colors)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // 투명으로 바뀔 때 검정을 거치지 않도록 눌림 막의 알파 0을 쓴다
    val overlay by animateColorAsState(
        targetValue = if (pressed) colors.bgTransparentPressed else colors.bgTransparentPressed.copy(alpha = 0f),
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "cardPressed",
    )
    val clickModifier =
        if (onClick != null) {
            Modifier.clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
        } else {
            Modifier
        }
    Column(
        modifier =
            modifier
                .focusRing(interactionSource, shape)
                .clip(shape)
                .background(cardColors.background)
                .then(if (onClick != null) Modifier.background(overlay) else Modifier)
                .then(if (cardColors.border != null) Modifier.border(1.dp, cardColors.border, shape) else Modifier)
                .then(clickModifier)
                .padding(contentPadding),
        content = content,
    )
}

private class CardColors(
    val background: Color,
    val border: Color?,
)

private fun KkugiCardStyle.colors(c: KkugiColors): CardColors =
    when (this) {
        KkugiCardStyle.Line -> CardColors(c.bgLayerDefault, c.strokeNeutralMuted)
        KkugiCardStyle.BrandTint -> CardColors(c.bgBrandWeak, c.strokeBrandWeak)
        KkugiCardStyle.Weak -> CardColors(c.bgNeutralWeak, null)
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiCardPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KkugiCard(modifier = Modifier.fillMaxWidth()) {
                CardPreviewText("기본 카드")
            }
            KkugiCard(modifier = Modifier.fillMaxWidth(), style = KkugiCardStyle.BrandTint) {
                CardPreviewText("브랜드 틴트 카드")
            }
            KkugiCard(modifier = Modifier.fillMaxWidth(), style = KkugiCardStyle.Weak) {
                CardPreviewText("회색 카드")
            }
            KkugiCard(modifier = Modifier.fillMaxWidth(), onClick = {}) {
                CardPreviewText("누를 수 있는 카드")
            }
        }
    }
}

@Composable
private fun CardPreviewText(text: String) {
    Text(text = text, style = KkugiTheme.typography.t5, color = KkugiTheme.colors.fgNeutral)
}
