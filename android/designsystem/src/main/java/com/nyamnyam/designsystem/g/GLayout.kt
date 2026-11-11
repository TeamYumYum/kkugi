package com.nyamnyam.designsystem.g

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D

/** [GListCard] 안에서 행을 쌓는다. 행 사이 구분선(`.it+.it`)은 카드가 그린다 */
class GListScope internal constructor() {
    internal val rows = mutableListOf<@Composable (divided: Boolean) -> Unit>()

    /** `.gl>.it`: 가로 정렬, 간격 10, 위아래 11, 최소 높이 44. [onClick]을 주면 행 전체를 누를 수 있다 */
    fun item(
        onClick: (() -> Unit)? = null,
        content: @Composable RowScope.() -> Unit,
    ) {
        rows += { divided -> GListRow(divided, onClick, content) }
    }

    /** `.it.link`: 진한 파랑 600 글자와 16 크기 아이콘(예: `plus` 다른 음식 찾기) */
    fun link(
        text: String,
        onClick: () -> Unit,
        icon: String? = null,
    ) {
        rows += { divided ->
            GListRow(divided, onClick) {
                val ink = GTheme.colors.primaryInk
                if (icon != null) GIcon(icon, null, tint = ink, size = D.LIST_ICON.dp)
                GText(text, style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = ink)
            }
        }
    }
}

/**
 * `.card.gl`: 카드(흰 바탕, 모서리 16, 그림자) 안쪽 좌우 14, 행 사이에 1 #E9ECEF 구분선.
 * 사용 예: `GListCard { item { GText("합계") }; link("다른 음식 찾기", onFind, icon = "plus") }`
 */
@Composable
fun GListCard(
    modifier: Modifier = Modifier,
    content: GListScope.() -> Unit,
) {
    val scope = GListScope().apply(content)
    GCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = D.LIST_PADDING.dp),
        verticalSpacing = 0.dp,
    ) {
        scope.rows.forEachIndexed { index, row -> row(index > 0) }
    }
}

@Composable
private fun GListRow(
    divided: Boolean,
    onClick: (() -> Unit)?,
    content: @Composable RowScope.() -> Unit,
) {
    val line = GTheme.colors.line
    val border = D.HAIRLINE.dp
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = D.LIST_ITEM_MIN_HEIGHT.dp)
            .then(
                if (divided) {
                    Modifier.drawBehind { drawRect(line, Offset.Zero, Size(size.width, border.toPx())) }
                } else {
                    Modifier
                },
            ).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(top = D.LIST_ITEM_PADDING.dp + if (divided) border else 0.dp, bottom = D.LIST_ITEM_PADDING.dp),
        horizontalArrangement = Arrangement.spacedBy(D.LIST_ITEM_GAP.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** [GFootBar]의 자식에 `flex` 비율을 준다. 주지 않으면 1(`.foot>*{flex:1}`)이다 */
@Immutable
object GFootScope {
    fun Modifier.flex(weight: Float): Modifier = this.then(GFlex(weight))
}

private data class GFlex(
    val weight: Float,
) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@GFlex
}

/**
 * `.foot`: 화면 아래 고정 버튼 영역. 안쪽 12·18·26, 간격 8, 바탕은 아래 78%까지 #F5F7FA이고 위로 투명해진다.
 * 자식은 남는 폭을 `flex` 비율(기본 1)로 나눈다. [vertical]이면 S1처럼 세로로 쌓고 폭을 채운다.
 * 화면 아래에 겹쳐 두는 것이므로 시스템 내비게이션 영역 여백은 호출하는 화면이 정한다.
 */
@Composable
fun GFootBar(
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    content: @Composable GFootScope.() -> Unit,
) {
    val background = GTheme.colors.background
    val solidFrom = 1f - D.FOOT_SOLID_FRACTION
    Layout(
        modifier =
            modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to background.copy(alpha = 0f), solidFrom to background, 1f to background))
                .padding(
                    start = GTheme.spacing.gutter,
                    end = GTheme.spacing.gutter,
                    top = D.FOOT_PADDING_TOP.dp,
                    bottom = D.FOOT_PADDING_BOTTOM.dp,
                ),
        content = { GFootScope.content() },
    ) { measurables, constraints ->
        val gap = D.FOOT_GAP.dp.roundToPx()
        val width = constraints.maxWidth
        if (vertical) {
            val placeables = measurables.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
            val height = placeables.sumOf { it.height } + gap * (placeables.size - 1).coerceAtLeast(0)
            layout(width, height) {
                var y = 0
                placeables.forEach {
                    it.place(0, y)
                    y += it.height + gap
                }
            }
        } else {
            val weights = measurables.map { (it.parentData as? GFlex)?.weight ?: 1f }
            val total = weights.sum().takeIf { it > 0f } ?: 1f
            val free = (width - gap * (measurables.size - 1)).coerceAtLeast(0)
            var used = 0
            val placeables =
                measurables.mapIndexed { index, measurable ->
                    val w = if (index == measurables.lastIndex) free - used else (free * weights[index] / total).toInt()
                    used += w
                    measurable.measure(Constraints(minWidth = w, maxWidth = w))
                }
            val height = placeables.maxOfOrNull { it.height } ?: 0
            layout(width, height) {
                var x = 0
                placeables.forEach {
                    it.place(x, (height - it.height) / 2)
                    x += it.width + gap
                }
            }
        }
    }
}
