package com.nyamnyam.feature.growth.ui.growthhome

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

internal val PATH_BLOCK_WIDTH = 56.dp
internal val PATH_BLOCK_FACE_HEIGHT = 46.dp
private val BLOCK_SIDE = 8.dp

/**
 * 면 색은 식단 판정을 나타낸다. 덤벨은 운동을 나타낸다.
 * 주간 목표를 채운 날만 황금색으로 덮는다.
 */
@Composable
internal fun GrowthPathBlock(
    block: PathBlock,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = pathBlockStyle(block)
    val highlight = GTheme.colors.surface
    Column(
        modifier =
            modifier
                .width(PATH_BLOCK_WIDTH)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "날짜별 기록 확인",
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { contentDescription = GrowthHomeTexts.blockDescription(block) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(width = PATH_BLOCK_WIDTH, height = PATH_BLOCK_FACE_HEIGHT + BLOCK_SIDE)) {
            Canvas(Modifier.fillMaxSize()) {
                val face = Size(size.width, PATH_BLOCK_FACE_HEIGHT.toPx())
                drawOval(style.side, topLeft = Offset(0f, BLOCK_SIDE.toPx()), size = face)
                drawOval(style.face, size = face)
                style.outline?.let { drawOval(it, size = face, style = Stroke(1.5.dp.toPx())) }
                if (style.hasHighlight) {
                    val oval = Path().apply { addOval(Rect(Offset.Zero, face)) }
                    clipPath(oval) {
                        drawLine(highlight.copy(alpha = 0.18f), Offset(0f, face.height), Offset(face.width * 0.65f, 0f), 9.dp.toPx())
                        drawLine(
                            highlight.copy(alpha = 0.12f),
                            Offset(face.width * 0.5f, face.height),
                            Offset(
                                face.width,
                                face.height * 0.2f,
                            ),
                            6.dp.toPx(),
                        )
                    }
                }
            }
            style.icon?.let { icon ->
                Box(Modifier.size(width = PATH_BLOCK_WIDTH, height = PATH_BLOCK_FACE_HEIGHT), contentAlignment = Alignment.Center) {
                    KkugiIcon(
                        icon = icon,
                        contentDescription = null,
                        size =
                            if (block.workout ==
                                WorkoutBlockMark.NONE
                            ) {
                                20.dp
                            } else {
                                30.dp
                            },
                        tint = style.iconTint,
                    )
                }
            }
        }
        Text(
            text = GrowthHomeTexts.blockLabel(block),
            modifier = Modifier.padding(top = KkugiTheme.spacing.x1).clearAndSetSemantics { },
            color = GTheme.colors.muted,
            style = KkugiTheme.typography.t1.copy(fontWeight = if (block.kind == BlockKind.TODAY) FontWeight.Bold else FontWeight.Normal),
            maxLines = 1,
        )
    }
}

/** 화면 전용 색과 아이콘. 서버의 식단 판정은 바꾸지 않는다. */
internal data class PathBlockStyle(
    val face: Color,
    val side: Color,
    val outline: Color? = null,
    @param:DrawableRes val icon: Int? = null,
    val iconTint: Color = Color.Unspecified,
    val hasHighlight: Boolean = false,
)

/** 황금 블럭의 금색. G 토큰에 없어 값으로 둔다(S15P31E101-483) */
private val GOLD_FACE = Color(0xFFF6D745)
private val GOLD_SIDE = Color(0xFFD3A225)
private val GOLD_EDGE = Color(0xFFE9C333)
private val GOLD_ICON = Color(0xFFAC7711)

@Composable
internal fun pathBlockStyle(block: PathBlock): PathBlockStyle {
    val colors = GTheme.colors
    val mealStyle =
        when (block.kind) {
            BlockKind.DONE -> PathBlockStyle(colors.primary, colors.primaryInk)
            BlockKind.MISSED -> PathBlockStyle(colors.neutral, colors.line)
            // 판정 없는 날을 미달성으로 단정하지 않는다. 오늘은 날짜 글자와 꾸기로 구별한다.
            BlockKind.UNKNOWN, BlockKind.TODAY -> PathBlockStyle(colors.primarySoft, colors.primary)
        }
    return when (block.workout) {
        // 주간 보상만 식단 판정을 덮는다. G 토큰에 없는 기존 금색을 유지한다.
        WorkoutBlockMark.WEEKLY_GOAL ->
            PathBlockStyle(GOLD_FACE, GOLD_SIDE, GOLD_EDGE, KkugiIcons.dumbbellFill, GOLD_ICON, hasHighlight = true)
        WorkoutBlockMark.RECORDED ->
            mealStyle.copy(
                icon = KkugiIcons.dumbbellFill,
                iconTint = if (block.kind == BlockKind.DONE) colors.surface else colors.primaryInk,
            )
        WorkoutBlockMark.NONE -> mealStyle
    }
}

/** 블럭 사이 빈 구간을 잇는 곡선 점선. 블럭과 같은 좌표계에서 그린다. */
@Composable
internal fun GrowthPathConnector(
    endY: Dp,
    modifier: Modifier = Modifier,
) {
    val color = GTheme.colors.disabled
    Canvas(modifier.semantics { contentDescription = "블럭 사이 점 연결" }) {
        val start = size.height / 2
        val end = start + endY.toPx()
        val path =
            Path().apply {
                moveTo(0f, start)
                cubicTo(size.width * 0.35f, start + 5.dp.toPx(), size.width * 0.65f, end + 5.dp.toPx(), size.width, end)
            }
        drawPath(
            path,
            color,
            style =
                Stroke(
                    2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())),
                ),
        )
    }
}
