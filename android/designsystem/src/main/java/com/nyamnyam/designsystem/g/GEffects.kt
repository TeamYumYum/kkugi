package com.nyamnyam.designsystem.g

import android.provider.Settings
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.nyamnyam.core.designsystem.KkugiGColorTokens as C

/**
 * G의 누름 효과. 누르는 동안 [shape] 모양대로 #1F2328을 8% 투명도로 덮는다. Material 물결은 쓰지 않는다.
 * 비활성 clickable은 누름 상호작용을 내보내지 않으므로 효과도 없다.
 * 기본 모양은 사각형이다. G 부품은 `clip(shape)` 뒤에 clickable을 두어 모양을 맞춘다.
 */
@Immutable
class GPressIndication(
    private val shape: Shape = RectangleShape,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        GPressNode(interactionSource, shape, Color(C.TEXT).copy(alpha = C.PRESS_ALPHA))

    override fun equals(other: Any?): Boolean = other is GPressIndication && other.shape == shape

    override fun hashCode(): Int = shape.hashCode()
}

private class GPressNode(
    private val interactionSource: InteractionSource,
    private val shape: Shape,
    private val color: Color,
) : Modifier.Node(),
    DrawModifierNode {
    private val presses = mutableListOf<PressInteraction.Press>()

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses += interaction
                    is PressInteraction.Release -> presses -= interaction.press
                    is PressInteraction.Cancel -> presses -= interaction.press
                    else -> return@collect
                }
                invalidateDraw()
            }
        }
    }

    override fun onDetach() {
        presses.clear()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (presses.isNotEmpty()) {
            drawOutline(shape.createOutline(size, layoutDirection, this), color)
        }
    }
}

/**
 * CSS `box-shadow` 한 겹을 그 값 그대로 받는다. `inset` 그림자는 여기에 쓰지 않고 `border`로 옮긴다.
 * [blur]는 CSS의 blur radius이며 [gCssShadow]가 Compose 그림자 반경으로 바꾼다.
 */
@Immutable
data class GCssShadow(
    val x: Dp = 0.dp,
    val y: Dp = 0.dp,
    val blur: Dp = 0.dp,
    val spread: Dp = 0.dp,
    val color: Color,
)

/**
 * CSS blur radius(px)를 Compose `Shadow.radius`(px)로 바꾼다.
 * - CSS: 흐림은 표준편차가 blur의 절반인 가우스 흐림이다(CSS Backgrounds 3, 6.1.2).
 * - Compose 1.9: `Shadow.radius`를 `android.graphics.BlurMaskFilter(radius)`에 그대로 넘긴다(ui-graphics Blur.android.kt).
 *   Android는 이를 Skia `ConvertRadiusToSigma`로 σ = 0.57735 × radius + 0.5 로 바꾼다(hwui MaskFilter.cpp).
 * 따라서 radius = (blur / 2 − 0.5) / 0.57735 이다. 0.5가 화소 단위라 dp가 아니라 px로 계산한다.
 */
internal fun cssBlurToShadowRadiusPx(blurPx: Float): Float =
    if (blurPx <= 0f) 0f else ((blurPx / 2f - SKIA_SIGMA_BIAS) / SKIA_SIGMA_SCALE).coerceAtLeast(0f)

private const val SKIA_SIGMA_SCALE = 0.57735f
private const val SKIA_SIGMA_BIAS = 0.5f

/** CSS `box-shadow`를 `Modifier.dropShadow`로 그린다. elevation을 쓰지 않는다 */
fun Modifier.gCssShadow(
    shape: Shape,
    shadow: GCssShadow,
): Modifier =
    dropShadow(shape) {
        radius = cssBlurToShadowRadiusPx(shadow.blur.toPx())
        spread = shadow.spread.toPx()
        offset = Offset(shadow.x.toPx(), shadow.y.toPx())
        color = shadow.color
    }

/**
 * 기기 설정의 애니메이션 배율(`ANIMATOR_DURATION_SCALE`)이 0이면 true다. 홈 걷기 장면과 같은 기준으로 움직임 줄이기를 판단한다.
 * true이면 G 부품은 전환 없이 바로 옮긴다(시안 `prefers-reduced-motion:reduce`).
 */
@Composable
internal fun rememberGReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
