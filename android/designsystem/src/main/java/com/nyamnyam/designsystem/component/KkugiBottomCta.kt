package com.nyamnyam.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 페이드 CTA에서 배경이 완전히 불투명해지는 지점. 위에서부터의 거리다(규격 12 `fade`) */
private val FADE_OPAQUE_AT = 24.dp

/** 하단 CTA 모양(규격 12). 위쪽 경계를 어떻게 나타낼지만 다르다. */
enum class KkugiBottomCtaStyle {
    /** 기본. 위 12 · 좌우 16 · 아래 8 여백에 흰 배경. 높이 72 */
    Default,

    /** 위에 1dp 테두리를 더한다. 목록이나 입력이 스크롤되는 화면 아래(식사 검색, 운동 추천, 운동 수정) */
    Line,

    /** 위 여백 28에, 배경이 투명에서 바탕색으로 번져 24dp 지점에서 불투명해진다. 본문 위에 떠 있는 결과 화면(운동 완료). 높이 88 */
    Fade,
}

/**
 * 화면 아래 고정 행동 영역(`.cta`, 규격 12). 흰 배경 위에 [content]를 가로 한 줄로 놓고 버튼 사이를 8 띄운다.
 * 시스템 제스처 바 자리(16)는 앱 루트의 시스템 바 여백이 맡으므로 여기서 더하지 않는다.
 *
 * 버튼 하나가 가로를 가득 채울 때는 `fillMaxWidth()`를 준다.
 * ```
 * KkugiBottomCta {
 *     KkugiButton(text = "다음", onClick = next, modifier = Modifier.fillMaxWidth())
 * }
 * ```
 * 버튼 둘이 너비를 반씩 나눌 때는 각각 `weight(1f)`를 준다(`cta-row`).
 * ```
 * KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
 *     KkugiButton("삭제", onClick = delete, modifier = Modifier.weight(1f), variant = KkugiButtonVariant.NeutralWeak)
 *     KkugiButton("수정하기", onClick = edit, modifier = Modifier.weight(1f), variant = KkugiButtonVariant.NeutralSolid)
 * }
 * ```
 */
@Composable
fun KkugiBottomCta(
    modifier: Modifier = Modifier,
    style: KkugiBottomCtaStyle = KkugiBottomCtaStyle.Default,
    content: @Composable RowScope.() -> Unit,
) {
    val spacing = KkugiTheme.spacing
    val surface = KkugiTheme.colors.bgLayerDefault
    val fade = style == KkugiBottomCtaStyle.Fade
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (fade) Modifier.ctaFadeBackground(surface) else Modifier.background(surface)),
    ) {
        if (style == KkugiBottomCtaStyle.Line) {
            KkugiHairline()
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = spacing.globalGutter,
                        top = if (fade) spacing.x7 else spacing.x3,
                        end = spacing.globalGutter,
                        bottom = spacing.x2,
                    ),
            horizontalArrangement = Arrangement.spacedBy(spacing.x2),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * 위에서 [FADE_OPAQUE_AT]까지 투명에서 [surface]로 바뀌고 그 아래는 [surface] 그대로인 배경.
 * 시작색은 [surface]의 투명 버전이라야 한다. 검정 투명(`Color.Transparent`)에서 섞으면 중간이 회색으로 번진다.
 */
private fun Modifier.ctaFadeBackground(surface: Color): Modifier =
    drawBehind {
        drawRect(
            brush =
                Brush.verticalGradient(
                    colors = listOf(surface.copy(alpha = 0f), surface),
                    startY = 0f,
                    endY = FADE_OPAQUE_AT.toPx(),
                ),
        )
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiBottomCtaPreview() {
    KkugiTheme {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            KkugiBottomCta {
                KkugiButton(text = "다음", onClick = {}, modifier = Modifier.fillMaxWidth())
            }
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                KkugiButton(text = "저장하기", onClick = {}, modifier = Modifier.weight(1f))
            }
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                KkugiButton(
                    text = "다시 추천",
                    onClick = {},
                    modifier = Modifier.weight(1f),
                    variant = KkugiButtonVariant.NeutralWeak,
                )
                KkugiButton(text = "이 운동으로 시작", onClick = {}, modifier = Modifier.weight(1f))
            }
            Column {
                Text(text = "본문이 아래로 이어지면 위쪽이 은은하게 가려진다", modifier = Modifier.padding(16.dp))
                KkugiBottomCta(style = KkugiBottomCtaStyle.Fade) {
                    KkugiButton(
                        text = "확인",
                        onClick = {},
                        modifier = Modifier.fillMaxWidth(),
                        variant = KkugiButtonVariant.NeutralSolid,
                    )
                }
            }
        }
    }
}
