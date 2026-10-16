package com.nyamnyam.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.nyamnyam.designsystem.theme.KkugiMotion

/**
 * 눌리는 동안 살짝 작아지는 SEED 눌림 축소(규격 5.1 터치 반응).
 * 줄어드는 양은 SEED `scale-feedback`과 같이 `(기준 - 2) / 기준`이고, 기준은 `max(높이, 너비 / 4, 24)`dp다.
 * 큰 요소일수록 덜 줄어서 어느 크기든 가장자리가 약 1dp씩 들어간다.
 */
@Composable
internal fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val density = LocalDensity.current
    var pressedScale by remember { mutableFloatStateOf(1f) }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = tween(durationMillis = KkugiMotion.D3, easing = KkugiMotion.enter),
        label = "pressScale",
    )
    return this
        .onSizeChanged { size ->
            with(density) {
                val basis = maxOf(size.height.toDp().value, size.width.toDp().value / 4f, 24f)
                pressedScale = (basis - 2f) / basis
            }
        }.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}
