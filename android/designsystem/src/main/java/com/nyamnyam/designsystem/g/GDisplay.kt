package com.nyamnyam.designsystem.g

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.core.designsystem.KkugiGDimenTokens

/** Original 14px notebook grid, drawn in dp without fixing the screen dimensions. */
@Composable
fun GGridBackground(
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.sky,
    content: @Composable BoxScope.() -> Unit,
) {
    val grid = GTheme.colors.grid
    Box(modifier.background(color)) {
        Canvas(Modifier.matchParentSize()) {
            val step = KkugiGDimenTokens.GRID_STEP.dp.toPx()
            val width = KkugiGDimenTokens.GRID_STROKE.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(grid, Offset(x, 0f), Offset(x, size.height), width)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(grid, Offset(0f, y), Offset(size.width, y), width)
                y += step
            }
        }
        content()
    }
}

@Composable
fun GProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.primary,
    track: Color = GTheme.colors.primarySoft,
) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(GTheme.spacing.small)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
            .background(track, CircleShape),
    ) {
        if (fraction > 0f) {
            Box(Modifier.fillMaxWidth(fraction).height(GTheme.spacing.small).background(color, CircleShape))
        }
    }
}

@Composable
fun GProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.primary,
    track: Color = GTheme.colors.primarySoft,
) {
    val fraction = progress.coerceIn(0f, 1f)
    val width = GTheme.spacing.small
    Canvas(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }) {
        val stroke = width.toPx()
        val inset = stroke / 2
        val area =
            androidx.compose.ui.geometry
                .Size(size.width - stroke, size.height - stroke)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), area, style = Stroke(stroke))
        drawArc(color, -90f, fraction * 360f, false, Offset(inset, inset), area, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
fun GSectionHeading(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        GText(title, Modifier.weight(1f), style = GTheme.typography.section)
        trailing?.invoke()
    }
}

@Composable
fun GSelectionCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) GTheme.colors.primarySoft else GTheme.colors.surface
    androidx.compose.material3.Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        color = color,
        shape = RoundedCornerShape(GTheme.radius.card),
        border =
            androidx.compose.foundation.BorderStroke(
                GTheme.spacing.hairline,
                if (selected) GTheme.colors.primary else GTheme.colors.line,
            ),
    ) {
        Row(
            Modifier.padding(GTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
                GText(title, style = GTheme.typography.button)
                GText(description, style = GTheme.typography.caption, color = GTheme.colors.muted)
            }
            if (selected) GIcon("check", "선택됨", tint = GTheme.colors.primaryInk)
        }
    }
}

/** Seven days; true means completed, null means current day, false means empty. */
@Composable
fun GStreakDays(
    marks: List<Boolean?>,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.pink,
) {
    require(marks.size == 7) { "A week requires seven day states" }
    val labels = listOf("월", "화", "수", "목", "금", "토", "일")
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEachIndexed { index, label ->
            val mark = marks[index]
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
                Box(
                    Modifier
                        .size(GTheme.spacing.xlarge)
                        .background(if (mark == true) color else GTheme.colors.neutral, CircleShape)
                        .then(if (mark == null) Modifier.border(GTheme.spacing.hairline, color, CircleShape) else Modifier)
                        .semantics {
                            contentDescription = "$label ${if (mark == true) {
                                "완료"
                            } else if (mark == null) {
                                "오늘"
                            } else {
                                "미완료"
                            }}"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (mark == true) GIcon("check", null, tint = GTheme.colors.surface)
                    if (mark == null) GText("오늘", style = GTheme.typography.caption, color = GTheme.colors.primaryInk)
                }
                GText(label, style = GTheme.typography.caption, color = GTheme.colors.muted)
            }
        }
    }
}
