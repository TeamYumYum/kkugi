package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** 그래프 한 점: 아래 날짜 글자와 값 */
internal data class ChartPoint(
    val label: String,
    val value: Double,
)

/**
 * 시안 `lineChart`(W54): 날마다 최고 무게를 잇는 선, 아래 옅은 면, 점. 고른 점(기본은 마지막)은 크고 진하다.
 * 세로 눈금은 세 줄 안팎의 반듯한 값이고, 날짜는 하나 건너 하나와 마지막에 적는다. 점을 누르면 [onSelect]로 그 날을 고른다
 */
@Composable
internal fun ExerciseLineChart(
    points: List<ChartPoint>,
    selected: Int,
    unit: String,
    description: String,
    onSelect: (Int) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val colors = GTheme.colors
    val label = TextStyle(fontSize = 10.sp, color = colors.muted)
    val values = points.map { it.value }
    val (ticks, low, high) = lineScale(values)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT.dp)
            .semantics { contentDescription = description }
            .pointerInput(points.size) {
                detectTapGestures { offset ->
                    onSelect(
                        nearest(
                            offset.x,
                            LINE_LEFT.dp.toPx(),
                            size.width - LINE_RIGHT.dp.toPx(),
                            points.size,
                        ),
                    )
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val top = 12.dp.toPx()
        val base = h - 24.dp.toPx()
        val left = LINE_LEFT.dp.toPx()
        val right = w - LINE_RIGHT.dp.toPx()
        val x = { i: Int -> if (points.size == 1) (left + right) / 2 else left + i * (right - left) / (points.size - 1) }
        val y = { v: Double -> (top + (high - v) / (high - low) * (base - top)).toFloat() }
        ticks.forEach { tick ->
            drawLine(colors.line, Offset(30.dp.toPx(), y(tick)), Offset(w, y(tick)), strokeWidth = 1.dp.toPx())
            drawLabel(measurer, "${tick.axisText()}$unit", label, Offset(0f, y(tick)), alignCenterX = false)
        }
        val path = Path()
        points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(i), y(p.value)) else path.lineTo(x(i), y(p.value)) }
        val area =
            Path().apply {
                addPath(path)
                lineTo(x(points.lastIndex), base)
                lineTo(x(0), base)
                close()
            }
        drawPath(area, colors.primary.copy(alpha = AREA_ALPHA))
        drawPath(path, colors.primary, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        points.forEachIndexed { i, p ->
            val on = i == selected
            val r = (if (on) 4.5 else 3.0).dp.toPx()
            drawCircle(colors.surface, r + 2.dp.toPx(), Offset(x(i), y(p.value)))
            drawCircle(if (on) colors.primaryInk else colors.primary, r, Offset(x(i), y(p.value)))
        }
        points.forEachIndexed { i, p ->
            if (i % 2 == 0 ||
                i == points.lastIndex
            ) {
                drawLabel(measurer, p.label, label, Offset(x(i), h - 10.dp.toPx()), alignCenterX = true)
            }
        }
    }
}

/**
 * 시안 `barChart`(W55): 날마다 볼륨 막대. 0에서 시작하고, 고른 막대(기본은 마지막)는 진한 파랑, 나머지는 하늘색이다
 */
@Composable
internal fun ExerciseBarChart(
    points: List<ChartPoint>,
    selected: Int,
    description: String,
    onSelect: (Int) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val colors = GTheme.colors
    val label = TextStyle(fontSize = 10.sp, color = colors.muted)
    val (ticks, high) = barScale(points.maxOfOrNull { it.value } ?: 0.0)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT.dp)
            .semantics { contentDescription = description }
            .pointerInput(points.size) {
                detectTapGestures { offset ->
                    onSelect(
                        nearest(
                            offset.x,
                            BAR_LEFT.dp.toPx(),
                            size.width - BAR_RIGHT.dp.toPx(),
                            points.size,
                        ),
                    )
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val top = 12.dp.toPx()
        val base = h - 24.dp.toPx()
        val left = BAR_LEFT.dp.toPx()
        val right = w - BAR_RIGHT.dp.toPx()
        val bw = 18.dp.toPx()
        val x = { i: Int -> if (points.size == 1) (left + right) / 2 else left + i * (right - left) / (points.size - 1) }
        val y = { v: Double -> (base - v / high * (base - top)).toFloat() }
        ticks.forEach { tick ->
            drawLine(colors.line, Offset(32.dp.toPx(), y(tick)), Offset(w, y(tick)), strokeWidth = 1.dp.toPx())
            drawLabel(measurer, tick.axisText(), label, Offset(0f, y(tick)), alignCenterX = false)
        }
        points.forEachIndexed { i, p ->
            val topY = y(p.value)
            drawRoundRect(
                if (i == selected) colors.primaryInk else colors.sky,
                Offset(x(i) - bw / 2, topY),
                Size(bw, (base - topY).coerceAtLeast(0f)),
                CornerRadius(6.dp.toPx()),
            )
        }
        points.forEachIndexed { i, p ->
            if (i % 2 == 0 ||
                i == points.lastIndex
            ) {
                drawLabel(measurer, p.label, label, Offset(x(i), h - 10.dp.toPx()), alignCenterX = true)
            }
        }
    }
}

private fun DrawScope.drawLabel(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    anchor: Offset,
    alignCenterX: Boolean,
) {
    val layout = measurer.measure(text, style)
    val dx = if (alignCenterX) layout.size.width / 2f else 0f
    drawText(layout, topLeft = Offset(anchor.x - dx, anchor.y - layout.size.height / 2f))
}

/** 누른 x에 가장 가까운 점 */
private fun nearest(
    tapX: Float,
    left: Float,
    right: Float,
    count: Int,
): Int {
    if (count <= 1) return 0
    return (0 until count).minBy { i -> abs(left + i * (right - left) / (count - 1) - tapX) }
}

/**
 * 선 그래프 눈금. 반듯한 간격 중 눈금이 세 줄 이하가 되는 가장 작은 간격을 고른다. 아래 끝은 가장 낮은 눈금보다 반 칸 낮다.
 * 75–82.5kg이면 75·80·85kg 눈금에 72.5–85kg 범위다(시안 W54)
 */
internal fun lineScale(values: List<Double>): Triple<List<Double>, Double, Double> {
    val min = values.minOrNull() ?: 0.0
    val max = values.maxOrNull() ?: 0.0
    val step = LINE_STEPS.firstOrNull { ceil(max / it) - floor(min / it) <= 2 } ?: LINE_STEPS.last()
    var lowTick = floor(min / step) * step
    var highTick = ceil(max / step) * step
    if (lowTick == highTick) {
        lowTick -= step
        highTick += step
    }
    val ticks = generateSequence(lowTick) { it + step }.takeWhile { it <= highTick + step / 1000 }.toList()
    return Triple(ticks, lowTick - step / 2, highTick)
}

/** 막대 그래프 눈금. 가장 큰 값 아래에 눈금 두세 줄이 들도록 간격을 고르고, 위 끝은 반 칸 더 둔다(시안 W55: 1,000·2,000·3,000, 3,500) */
internal fun barScale(max: Double): Pair<List<Double>, Double> {
    if (max <= 0.0) return listOf(BAR_STEPS.first()) to BAR_STEPS.first() * 1.5
    val step = BAR_STEPS.firstOrNull { floor(max / it) <= 3 } ?: BAR_STEPS.last()
    val count = floor(max / step).toInt().coerceAtLeast(1)
    val ticks = (1..count).map { it * step }
    return ticks to maxOf((count + 0.5) * step, max * 1.05)
}

/** 눈금 글자. 정수면 천 단위 쉼표, 소수면 한 자리 */
private fun Double.axisText(): String =
    if (this == floor(this)) {
        "%,d".format(toLong())
    } else {
        "%.1f".format(this)
    }

private val LINE_STEPS = listOf(1.0, 2.0, 2.5, 5.0, 10.0, 20.0, 25.0, 50.0, 100.0, 200.0, 250.0, 500.0)
private val BAR_STEPS = listOf(10.0, 20.0, 25.0, 50.0, 100.0, 200.0, 250.0, 500.0, 1000.0, 2000.0, 2500.0, 5000.0, 10000.0, 20000.0)
private const val CHART_HEIGHT = 128
private const val LINE_LEFT = 34
private const val LINE_RIGHT = 16
private const val BAR_LEFT = 44
private const val BAR_RIGHT = 12
private const val AREA_ALPHA = 0.12f
