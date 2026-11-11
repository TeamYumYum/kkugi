package com.nyamnyam.designsystem.g

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D
import com.nyamnyam.core.designsystem.KkugiGTypeTokens as T

/**
 * Original 14px notebook grid, drawn in dp without fixing the screen dimensions.
 * CSS `linear-gradient(색 1px, transparent 1px)`처럼 칸마다 위쪽·왼쪽 1px에 선을 칠한다.
 * 기본 선 색은 홈 장면(`.scene::before`, .35)이고 `.hero`는 [GHero]가 .38을 준다.
 */
@Composable
fun GGridBackground(
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.sky,
    gridColor: Color = GTheme.colors.grid,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.background(color)) {
        Canvas(Modifier.matchParentSize()) {
            val step = D.GRID_STEP.dp.toPx()
            val stroke = D.GRID_STROKE.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawRect(gridColor, Offset(x, 0f), Size(stroke, size.height))
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawRect(gridColor, Offset(0f, y), Size(size.width, stroke))
                y += step
            }
        }
        content()
    }
}

/** `.hero`: 하늘색 바탕에 흰 모눈(.38, 14 간격), 모서리 18, 안쪽 여백 16. 화면이 여백을 바꾸면 [contentPadding]을 준다 */
@Composable
fun GHero(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(D.HERO_PADDING.dp),
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    GGridBackground(
        modifier.clip(RoundedCornerShape(GTheme.radius.hero)),
        color = GTheme.colors.sky,
        gridColor = GTheme.colors.heroGrid,
    ) {
        Box(Modifier.padding(contentPadding), contentAlignment = contentAlignment, content = content)
    }
}

/** `.qbar`: 높이 4(화면이 6 등으로 바꿀 수 있다), 모서리 4, 바탕 #E3E8EE, 채움 파랑 */
@Composable
fun GProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.primary,
    track: Color = GTheme.colors.track,
    height: Dp = D.QBAR_HEIGHT.dp,
) {
    val fraction = progress.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(D.QBAR_RADIUS.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
            .background(track, shape),
    ) {
        if (fraction > 0f) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(color, shape))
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
        val area = Size(size.width - stroke, size.height - stroke)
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

/**
 * `.opt`: 회색 바탕, 모서리 14, 안쪽 13·14, 간격 10, 14px. 선택(`.opt.sel`)은 연한 파랑 바탕과 안쪽 1.5 파랑 테두리다.
 * 오른쪽 24 원: 선택이면 파랑 바탕에 흰 체크 14, 아니면 안쪽 2 #CED4DA 고리다(S3).
 */
@Composable
fun GSelectionCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(D.OPTION_RADIUS.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.primarySoft else colors.neutral)
            .then(if (selected) Modifier.border(D.OPTION_SELECTED_RING.dp, colors.primary, shape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = D.OPTION_PADDING_H.dp, vertical = D.OPTION_PADDING_V.dp),
        horizontalArrangement = Arrangement.spacedBy(D.OPTION_GAP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            GText(title, style = GTheme.typography.option.copy(fontWeight = FontWeight.Bold))
            GText(description, style = GTheme.typography.small, color = colors.muted)
        }
        Box(
            Modifier
                .size(D.OPTION_MARK.dp)
                .then(
                    if (selected) {
                        Modifier.background(colors.primary, CircleShape)
                    } else {
                        Modifier.border(D.OPTION_MARK_RING.dp, colors.controlBorder, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) GIcon("check", null, tint = colors.surface, size = D.DAY_CHECK_ICON.dp)
        }
    }
}

/**
 * Seven days; true means completed, null means current day, false means empty.
 * HTML `days()`: 32 원, 완료는 [color] 바탕에 흰 체크 14, 오늘은 흰 바탕과 안쪽 2 [color] 고리에 "오늘",
 * 빈 날은 #E9ECEF. 요일은 11px 회색이며 원과 4 간격이다.
 * 원은 dp로 고정이므로 원 안의 "오늘"도 11dp로 고정한다. 글자 크기 설정을 따르면 큰 글씨에서 고리에 닿는다.
 * 낭독은 원에 단 설명 문구가 맡으므로 글자 크기를 고정해도 읽는 내용은 같다.
 */
@Composable
fun GStreakDays(
    marks: List<Boolean?>,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.pink,
) {
    require(marks.size == 7) { "A week requires seven day states" }
    val labels = listOf("월", "화", "수", "목", "금", "토", "일")
    val colors = GTheme.colors
    val todayStyle = GTheme.typography.caption.copy(fontSize = with(LocalDensity.current) { T.CAPTION.dp.toSp() })
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEachIndexed { index, label ->
            val mark = marks[index]
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
                Box(
                    Modifier
                        .size(D.DAY_MARK.dp)
                        .background(
                            when (mark) {
                                true -> color
                                null -> colors.surface
                                false -> colors.line
                            },
                            CircleShape,
                        ).then(if (mark == null) Modifier.border(D.DAY_TODAY_RING.dp, color, CircleShape) else Modifier)
                        .semantics {
                            contentDescription =
                                "$label ${when (mark) {
                                    true -> "완료"
                                    null -> "오늘"
                                    false -> "미완료"
                                }}"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (mark == true) GIcon("check", null, tint = colors.surface, size = D.DAY_CHECK_ICON.dp)
                    if (mark == null) GText("오늘", style = todayStyle, color = color)
                }
                GText(label, style = GTheme.typography.caption, color = colors.muted)
            }
        }
    }
}

/** `.kw`: 연한 파랑 바탕, 진한 파랑 글자, 알약 모양, 안쪽 6·12, 12px 600 */
@Composable
fun GKeyword(
    text: String,
    modifier: Modifier = Modifier,
) {
    GText(
        text,
        modifier
            .background(GTheme.colors.primarySoft, CircleShape)
            .padding(horizontal = D.KW_PADDING_H.dp, vertical = D.KW_PADDING_V.dp),
        style = GTheme.typography.tag,
        color = GTheme.colors.primaryInk,
        maxLines = 1,
    )
}

/** `.stat`: 회색 바탕, 알약 모양, 안쪽 5·10, 간격 4, 12px 600. 앞에 아이콘 등을 [leading]으로 둔다 */
@Composable
fun GStat(
    text: String,
    modifier: Modifier = Modifier,
    leading: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier
            .background(GTheme.colors.neutral, CircleShape)
            .padding(horizontal = D.STAT_PADDING_H.dp, vertical = D.STAT_PADDING_V.dp),
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke(this)
        GText(text, style = GTheme.typography.tag, maxLines = 1)
    }
}

/** `.banner`: 잉크(#26292E) 바탕, 흰 글자, 모서리 12, 안쪽 9·12, 간격 8, 12px, 아이콘 16 */
@Composable
fun GBanner(
    text: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(GTheme.colors.ink, RoundedCornerShape(GTheme.radius.banner))
            .padding(horizontal = D.BANNER_PADDING_H.dp, vertical = D.BANNER_PADDING_V.dp),
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) GIcon(icon, null, tint = GTheme.colors.surface, size = D.BANNER_ICON.dp)
        GText(text, Modifier.weight(1f), style = GTheme.typography.small, color = GTheme.colors.surface)
    }
}

/** 상태 배너가 바뀌면 보조기술이 읽도록 한다 */
internal fun Modifier.politeLiveRegion(): Modifier = semantics { liveRegion = LiveRegionMode.Polite }
