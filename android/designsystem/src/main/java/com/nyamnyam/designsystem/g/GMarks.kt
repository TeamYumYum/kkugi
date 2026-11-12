package com.nyamnyam.designsystem.g

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D
import com.nyamnyam.core.designsystem.KkugiGTypeTokens as T

/**
 * `gauge(w, sw, pct, col)`(W1 이번 주 운동): 위쪽 반원 진행. 폭 [width], 높이 `width / 2 + strokeWidth / 2`, 선 끝은 둥글다.
 * 바탕 선은 #E9ECEF이다. 반원 안쪽에 둘 것(W1의 꾸기 46)은 [content]로 넣고 `Modifier.align`으로 놓는다.
 * 진행 정보는 보조기술에 알리며, 숫자를 따로 읽힐 때는 [contentDescription]을 준다.
 */
@Composable
fun GHalfGauge(
    progress: Float,
    modifier: Modifier = Modifier,
    width: Dp = D.GAUGE_WIDTH.dp,
    strokeWidth: Dp = D.GAUGE_STROKE.dp,
    color: Color = GTheme.colors.pink,
    track: Color = GTheme.colors.line,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier
            .size(width, width / 2 + strokeWidth / 2)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (contentDescription != null) this.contentDescription = contentDescription
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2
            val diameter = size.width - stroke
            val area = Size(diameter, diameter)
            val style = Stroke(stroke, cap = StrokeCap.Round)
            drawArc(track, 180f, 180f, false, Offset(inset, inset), area, style = style)
            if (fraction > 0f) drawArc(color, 180f, 180f * fraction, false, Offset(inset, inset), area, style = style)
        }
        content()
    }
}

/**
 * `sec(no, t, right)`: 높이 20, 간격 7의 번호 붙은 구역 제목. 번호(`.sn`)는 10.5px 800 진한 파랑 글자에 연한 파랑 바탕,
 * 모서리 7, 안쪽 1·6이다. 제목은 14.5px 700, 오른쪽 [trailing]은 11.5px 600 회색이다. 보조기술에는 머리글 하나로 읽힌다.
 */
@Composable
fun GNumberedHeading(
    number: String,
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = D.SECTION_ROW_HEIGHT.dp)
            .semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(D.SECTION_ROW_GAP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            number,
            Modifier
                .background(GTheme.colors.primarySoft, RoundedCornerShape(D.SECTION_NO_RADIUS.dp))
                .padding(horizontal = D.SECTION_NO_PADDING_H.dp, vertical = D.SECTION_NO_PADDING_V.dp),
            style = gTextStyle(T.SECTION_NO, FontWeight.ExtraBold).copy(fontFeatureSettings = "tnum"),
            color = GTheme.colors.primaryInk,
            maxLines = 1,
        )
        GText(title, style = gTextStyle(T.SECTION_TITLE, FontWeight.Bold))
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            GText(trailing, style = gTextStyle(T.SECTION_TRAILING, FontWeight.SemiBold), color = GTheme.colors.muted, maxLines = 1)
        }
    }
}

/**
 * `cells(n, f)`: [total]칸 중 앞의 [filled]칸을 채운 작은 칸. 칸은 6, 모서리 2, 간격 2이고 넘치면 다음 줄로 간다.
 * 빈 칸은 #DCE3EA, 채운 칸은 진한 파랑이다. 시안은 옆에 "0 / 4" 글자를 함께 두므로 기본은 보조기술에 숨긴다.
 * 글자 없이 쓸 때는 [contentDescription]을 준다.
 */
@Composable
fun GProgressCells(
    total: Int,
    filled: Int,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val done = filled.coerceIn(0, total.coerceAtLeast(0))
    val shape = RoundedCornerShape(D.CELL_RADIUS.dp)
    FlowRow(
        modifier.clearAndSetSemantics { if (contentDescription != null) this.contentDescription = contentDescription },
        horizontalArrangement = Arrangement.spacedBy(D.CELL_GAP.dp),
        verticalArrangement = Arrangement.spacedBy(D.CELL_GAP.dp),
    ) {
        repeat(total.coerceAtLeast(0)) { i ->
            Box(Modifier.size(D.CELL_SIZE.dp).background(if (i < done) GTheme.colors.primaryInk else GTheme.colors.cellEmpty, shape))
        }
    }
}

/** W8 주 표시 원의 상태. [Current]는 이번 주(채운 원과 불꽃)다 */
enum class GWeekMarkState { Empty, Done, Current }

/** 원 하나. [contentDescription]을 비우면 "라벨 완료"처럼 상태를 붙여 읽는다 */
@Immutable
data class GWeekMark(
    val label: String,
    val state: GWeekMarkState,
    val contentDescription: String? = null,
)

/**
 * W8 운동 완료의 주 표시: 원 30이 간격 10으로 늘어서고, 아래 4 띄워 날짜(10.5px 회색)를 둔다.
 * 빈 주는 #E9ECEF, 지킨 주는 [color](#FF8FAB) 바탕에 흰 체크 14, 이번 주는 같은 바탕에 흰 불꽃 16이다.
 * 요일 7칸 고정에 오늘을 고리로 그리는 [GStreakDays]와 달리 개수와 라벨이 자유롭다.
 */
@Composable
fun GWeekMarks(
    marks: List<GWeekMark>,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.weekMark,
) {
    val colors = GTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(D.WEEK_MARK_GAP.dp)) {
        marks.forEach { mark ->
            val description =
                mark.contentDescription ?: when (mark.state) {
                    GWeekMarkState.Empty -> "${mark.label} 미완료"
                    GWeekMarkState.Done -> "${mark.label} 완료"
                    GWeekMarkState.Current -> "${mark.label} 완료, 이번 주"
                }
            Column(
                Modifier.clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(D.WEEK_LABEL_GAP.dp),
            ) {
                Box(
                    Modifier
                        .size(D.WEEK_MARK.dp)
                        .background(if (mark.state == GWeekMarkState.Empty) colors.line else color, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    when (mark.state) {
                        GWeekMarkState.Done -> GIcon("check", null, tint = colors.surface, size = D.WEEK_CHECK_ICON.dp)
                        GWeekMarkState.Current -> GFlame(color = colors.surface, size = D.WEEK_FLAME.dp)
                        GWeekMarkState.Empty -> Unit
                    }
                }
                GText(mark.label, style = gTextStyle(T.WEEK_LABEL), color = colors.muted, maxLines = 1)
            }
        }
    }
}
