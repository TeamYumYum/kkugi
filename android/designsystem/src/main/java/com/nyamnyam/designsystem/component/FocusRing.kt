package com.nyamnyam.designsystem.component

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 키보드나 리모컨으로 포커스가 왔을 때 바깥에 그리는 SEED 포커스 링. 굵기 2dp, 요소에서 2dp 떨어져 `stroke-focus-ring` 색으로 그린다.
 * 터치로 누를 때는 보이지 않는다. 요소를 [Modifier.clip]하기 전에 붙여야 링이 잘리지 않는다.
 * [inside]가 true면 SEED 안쪽 링(요소 안쪽 2dp, 규격 18)으로 그린다. 앱바 아이콘 버튼처럼 바깥 링이 이웃과 겹치는 요소에 쓴다.
 */
@Composable
internal fun Modifier.focusRing(
    interactionSource: InteractionSource,
    shape: Shape,
    inside: Boolean = false,
): Modifier {
    val focused by interactionSource.collectIsFocusedAsState()
    val color = KkugiTheme.colors.strokeFocusRing
    return drawWithContent {
        drawContent()
        if (focused) {
            val stroke = 2.dp.toPx()
            val inset = if (inside) -(2.dp.toPx() + stroke / 2) else 2.dp.toPx() + stroke / 2
            val outline = shape.createOutline(Size(size.width + inset * 2, size.height + inset * 2), layoutDirection, this)
            translate(left = -inset, top = -inset) {
                drawOutline(outline = outline, color = color, style = Stroke(width = stroke))
            }
        }
    }
}
