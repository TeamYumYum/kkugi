package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.WeightRecord
import com.nyamnyam.feature.coaching.ui.common.CoachingHint
import com.nyamnyam.feature.coaching.ui.common.wordWrap
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private val CHART_HEIGHT = 168.dp
private val CHART_PAD_X = 10.dp
private val CHART_PAD_Y = 14.dp
private val LINE_WIDTH = 3.dp

/** 기록이 많은 긴 기간의 선 굵기. 굵으면 촘촘한 선이 뭉쳐 보인다 */
private val DENSE_LINE_WIDTH = 2.dp
private val GUIDE_WIDTH = 1.dp
private val DOT_RADIUS = 3.dp
private val LAST_DOT_RADIUS = 5.dp
private val SELECTED_DOT_RADIUS = 7.dp

/** 점을 하나씩 찍는 최대 기록 수. 이보다 많으면 선만 그린다. 점이 겹쳐 추세가 가려지기 때문이다 */
private const val MAX_DOTS = 20

/** 세로축이 나타내는 최소 폭(kg). 하루 이틀의 작은 흔들림이 큰 변화처럼 보이지 않게 한다 */
private const val MIN_SPAN_KG = 2f
private const val SPAN_MARGIN = 0.15f
private const val GUIDE_LINES = 3
private const val FILL_ALPHA = 0.2f

/**
 * 체중 변화 그래프 카드(S15P31E101-604). 기간 칩으로 범위를 바꾸고, 선으로 추세만 그린다.
 * 그래프에는 숫자를 쓰지 않는다. 그래프를 누르거나 좌우로 끌면 가장 가까운 기록의 날짜와 체중을 그래프 위 한 줄에 보인다.
 * 화면 읽기는 그래프를 [WeightRecordTexts.chartSpoken] 한 문장으로 읽는다.
 *
 * @param records 고른 기간 안의 기록, 날짜 오름차순
 * @param hasAnyRecord 기간과 관계없이 기록이 하나라도 있는가. 없으면 첫 기록을 권한다
 */
@Composable
internal fun WeightTrendCard(
    records: List<WeightRecord>,
    period: WeightPeriod,
    today: LocalDate?,
    hasAnyRecord: Boolean,
    onSelectPeriod: (WeightPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 기간이나 기록이 바뀌면 고른 점을 지운다
    var selected by remember(records) { mutableStateOf<WeightRecord?>(null) }
    GCard(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            WeightPeriod.entries.forEach { option ->
                GChip(WeightRecordTexts.periodLabel(option), selected = option == period, onClick = { onSelectPeriod(option) })
            }
        }
        if (today == null || records.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(CHART_HEIGHT), contentAlignment = Alignment.Center) {
                GText(
                    if (hasAnyRecord) WeightRecordTexts.CHART_EMPTY else WeightRecordTexts.EMPTY,
                    style = GTheme.typography.input.wordWrap(),
                    color = GTheme.colors.muted,
                    textAlign = TextAlign.Center,
                )
            }
            return@GCard
        }
        SelectedLine(selected, single = records.size == 1)
        val start = today.minusDays(period.days - 1)
        val points = remember(records, start, period) { chartPoints(records, start, period.days) }
        val spoken = WeightRecordTexts.chartSpoken(period, records)
        val selectedIndex = selected?.let(records::indexOf) ?: -1
        TrendCanvas(
            points = points,
            selectedIndex = selectedIndex,
            onSelect = { index -> selected = records.getOrNull(index) },
            // 그래프는 눌러야 값을 보인다. 화면 읽기는 누를 자리를 찾을 수 없으므로 기록을 하나씩 넘겨 듣는 동작을 준다.
            // 고른 기록은 상태로 읽는다. 처음에는 가장 최근 기록부터 시작한다
            modifier =
                Modifier.semantics {
                    contentDescription = spoken
                    selected?.let { stateDescription = WeightRecordTexts.recordSpoken(it) }
                    customActions =
                        listOf(
                            CustomAccessibilityAction(WeightRecordTexts.PREVIOUS_RECORD) {
                                selected = records[if (selectedIndex < 0) records.lastIndex else (selectedIndex - 1).coerceAtLeast(0)]
                                true
                            },
                            CustomAccessibilityAction(WeightRecordTexts.NEXT_RECORD) {
                                selected =
                                    records[
                                        if (selectedIndex <
                                            0
                                        ) {
                                            records.lastIndex
                                        } else {
                                            (selectedIndex + 1).coerceAtMost(records.lastIndex)
                                        },
                                    ]
                                true
                            },
                        )
                },
        )
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.SpaceBetween) {
            GText(WeightRecordTexts.dateShort(start, today), style = GTheme.typography.label, color = GTheme.colors.muted)
            GText(WeightRecordTexts.TODAY, style = GTheme.typography.label, color = GTheme.colors.muted)
        }
    }
}

/** 그래프 위 한 줄. 고른 점이 있으면 그 날짜와 체중을, 없으면 누르라는 안내를 보인다. 높이를 고정해 눌러도 그래프가 밀리지 않는다 */
@Composable
private fun SelectedLine(
    selected: WeightRecord?,
    single: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = GTheme.spacing.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        if (selected == null) {
            CoachingHint(if (single) WeightRecordTexts.CHART_SINGLE else WeightRecordTexts.CHART_HINT)
        } else {
            GText(
                WeightRecordTexts.dateLabel(selected.date),
                Modifier.weight(1f),
                style = GTheme.typography.input,
                color = GTheme.colors.muted,
            )
            GText(WeightRecordTexts.weightKg(selected.weightKg), style = GTheme.typography.section)
        }
    }
}

@Composable
private fun TrendCanvas(
    points: List<ChartPoint>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val line = GTheme.colors.primary
    val surface = GTheme.colors.surface
    val guide = GTheme.colors.line
    val ink = GTheme.colors.ink
    // 좌표가 같아도 기록이 바뀌면(기록 1건의 값을 바꿔 저장) 새 콜백을 써야 한다. 제스처는 좌표가 바뀔 때만 다시 시작하므로 최신 콜백을 따로 든다
    val currentOnSelect by rememberUpdatedState(onSelect)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .pointerInput(points) {
                detectTapGestures { offset -> currentOnSelect(nearestIndex(points, offset.x, size.width.toFloat(), CHART_PAD_X.toPx())) }
            }.pointerInput(points) {
                detectHorizontalDragGestures { change, _ ->
                    currentOnSelect(nearestIndex(points, change.position.x, size.width.toFloat(), CHART_PAD_X.toPx()))
                }
            },
    ) {
        val offsets = points.map { it.toOffset(size.width, size.height, CHART_PAD_X.toPx(), CHART_PAD_Y.toPx()) }
        drawGuides(guide)
        drawTrend(offsets, line, if (offsets.size <= MAX_DOTS) LINE_WIDTH else DENSE_LINE_WIDTH)
        if (offsets.size <= MAX_DOTS) {
            offsets.forEach { drawDot(it, DOT_RADIUS, line, surface) }
        }
        drawDot(offsets.last(), LAST_DOT_RADIUS, line, surface)
        offsets.getOrNull(selectedIndex)?.let { at ->
            drawLine(ink, Offset(at.x, 0f), Offset(at.x, size.height), GUIDE_WIDTH.toPx())
            drawDot(at, SELECTED_DOT_RADIUS, ink, surface)
        }
    }
}

/** 값 없는 가로 안내선. 높낮이를 가늠하게만 한다 */
private fun DrawScope.drawGuides(color: Color) {
    val pad = CHART_PAD_Y.toPx()
    repeat(GUIDE_LINES) { index ->
        val y = pad + (size.height - pad * 2) * index / (GUIDE_LINES - 1)
        drawLine(color, Offset(0f, y), Offset(size.width, y), GUIDE_WIDTH.toPx())
    }
}

/** 추세선과 그 아래 옅은 채움. 기록이 하나면 선을 그리지 않는다 */
private fun DrawScope.drawTrend(
    offsets: List<Offset>,
    color: Color,
    width: Dp,
) {
    if (offsets.size < 2) return
    val path =
        Path().apply {
            moveTo(offsets.first().x, offsets.first().y)
            offsets.drop(1).forEach { lineTo(it.x, it.y) }
        }
    val fill =
        Path().apply {
            addPath(path)
            lineTo(offsets.last().x, size.height)
            lineTo(offsets.first().x, size.height)
            close()
        }
    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = FILL_ALPHA), Color.Transparent)))
    drawPath(path, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** 바탕색 테두리를 두른 점. 선 위에서도 또렷하게 보인다 */
private fun DrawScope.drawDot(
    at: Offset,
    radius: Dp,
    color: Color,
    ring: Color,
) {
    drawCircle(ring, radius.toPx() + GUIDE_WIDTH.toPx() * 2, at)
    drawCircle(color, radius.toPx(), at)
}

/**
 * 그래프 안의 한 점. 둘 다 0~1이다.
 *
 * @property x 기간의 첫날이 0, 오늘이 1
 * @property y 세로축의 가장 낮은 값이 0, 가장 높은 값이 1
 */
internal data class ChartPoint(
    val x: Float,
    val y: Float,
) {
    fun toOffset(
        width: Float,
        height: Float,
        padX: Float,
        padY: Float,
    ): Offset = Offset(padX + (width - padX * 2) * x, height - padY - (height - padY * 2) * y)
}

/**
 * 기록을 그래프 좌표로 바꾼다. 가로는 날짜 간격 그대로 둔다. 기록하지 않은 날이 길면 그만큼 점 사이가 벌어진다.
 * 세로는 기록의 최소~최대에 여유를 두되, 폭이 [MIN_SPAN_KG]보다 좁으면 가운데를 기준으로 그 폭까지 넓힌다.
 *
 * @param start 기간의 첫날
 * @param days 오늘을 포함한 기간 일수
 */
internal fun chartPoints(
    records: List<WeightRecord>,
    start: LocalDate,
    days: Long,
): List<ChartPoint> {
    if (records.isEmpty()) return emptyList()
    val weights = records.map { it.weightKg.toFloat() }
    val min = weights.min()
    val max = weights.max()
    val span = maxOf(max - min, MIN_SPAN_KG) * (1 + SPAN_MARGIN * 2)
    val bottom = (min + max) / 2 - span / 2
    val lastDay = (days - 1).coerceAtLeast(1)
    return records.mapIndexed { index, record ->
        val day = ChronoUnit.DAYS.between(start, record.date).coerceIn(0, lastDay)
        ChartPoint(x = day.toFloat() / lastDay, y = (weights[index] - bottom) / span)
    }
}

/** 누른 가로 위치에 가장 가까운 점의 순번. 점이 없으면 -1 */
internal fun nearestIndex(
    points: List<ChartPoint>,
    touchX: Float,
    width: Float,
    padX: Float,
): Int {
    if (points.isEmpty()) return -1
    val usable = (width - padX * 2).coerceAtLeast(1f)
    val fraction = (touchX - padX) / usable
    return points.indices.minBy { abs(points[it].x - fraction) }
}
