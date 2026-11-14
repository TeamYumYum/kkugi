package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.feature.growth.R
import java.time.DayOfWeek
import java.time.LocalDate

// 성장 길 뒤의 정원(시안 garden-blocks.html의 landscape와 하늘·먼 언덕·산 레이어).
// 색은 모두 정원 그림 전용이라 G 토큰에 대응하는 이름이 없다. 다른 화면이 쓰지 않도록 이 파일 안에 값으로 둔다.
// 좌표 숫자는 시안의 px를 dp로 그대로 옮긴 것이다.

/** 오늘 오른쪽에 그리는 앞으로 올 날의 자리 수 */
internal const val FUTURE_SLOTS = 2

/** 길을 끌 때 먼 레이어와 하늘이 따라오는 비율. 가까운 것보다 느리게 움직여야 깊이가 생긴다 */
private const val FAR_PARALLAX = 0.22f
private const val SKY_PARALLAX = 0.07f

/** 시안의 길 영역에서 블럭 윗면 가운데가 놓인 높이. 먼 레이어 자리를 이 기준선에서 잰다 */
private const val DESIGN_FACE_BASE = 268f

/** 먼 레이어가 길 끝까지 끌려도 언덕이 끊기지 않도록 왼쪽으로 더 그려 두는 길이 */
private val FAR_OVERDRAW = 2400.dp

private val SKY_TOP = Color(0xFFC5E1F5)
private val SKY_BOTTOM = Color(0xFFE9F2F3)
private val HILL = Color(0xFFD6E1C5)
private val MEADOW = Color(0xFFD1DEBF)
private val GRASS_TOP = Color(0xFFD3E1BC)
private val GRASS_BOTTOM = Color(0xFFB6CD94)
private val PATH_EDGE = Color(0x36A3AA87)
private val PATH_TOP = Color(0xFFFAF0DE)
private val PATH_BOTTOM = Color(0xFFDFCFAD)
private val PATH_LIGHT_LINE = Color(0x88FFF8E9)
private val PATH_DARK_LINE = Color(0x88C3B48F)
private val PEBBLE = Color(0x66C6BDA3)
private val TUFT = Color(0xFF96B47F)
private val BLOOM_STEM = Color(0xFF90A874)
private val BLOOM_PETAL = Color(0xFFF7F0D8)
private val BLOOM_HEART = Color(0xFFDDC991)
private val FOLIAGE = listOf(Color(0xFFCBDDA9), Color(0xFFADC791), Color(0xFF8EAB79))
private val TREE_LEAVES = listOf(Color(0xFFBBD0B3), Color(0xFF95B69C), Color(0xFF759786))
private val BUSH_SHADOW = Color(0x18748A64)
private val BUSH_LIGHT = Color(0x66DEECC2)
private val TREE_SHADOW = Color(0x215E7655)
private val TRUNK = Color(0xFFA8977A)
private val TRUNK_LIGHT = Color(0xFFD2C3A5)
private val FUTURE_FILL = Color(0x66E9DFCB)
private val FUTURE_LINE = Color(0xFFAFA68C)

/** 지난날 위에 자라는 식물. 그날 무엇을 해냈는지가 정원으로 남는다 */
internal enum class GardenPlant { NONE, BUSH, TREE }

/**
 * 오늘 이전 날만 식물을 키운다. 주간 목표를 채운 날은 나무, 식단을 달성한 날은 덤불이다.
 * 운동만 한 날, 미달, 판정 없음은 비워 둔다. 식물 하나가 한 가지 성취만 가리켜야 정원을 읽을 수 있기 때문이다.
 */
internal fun gardenPlant(block: PathBlock): GardenPlant =
    when {
        block.kind == BlockKind.TODAY -> GardenPlant.NONE
        block.workout == WorkoutBlockMark.WEEKLY_GOAL -> GardenPlant.TREE
        block.kind == BlockKind.DONE -> GardenPlant.BUSH
        else -> GardenPlant.NONE
    }

/**
 * 정원 Canvas가 쓰는 길 위의 한 자리. [x], [y]는 블럭 윗면 가운데의 트랙 좌표다.
 *
 * @property future 앞으로 올 날의 빈 자리. 점선 타원만 그리고 누를 수 없다
 */
internal data class GardenSpot(
    val date: LocalDate,
    val x: Dp,
    val y: Dp,
    val plant: GardenPlant = GardenPlant.NONE,
    val future: Boolean = false,
)

/** 시안 좌표의 높이를 지금 길의 기준선에 맞춘다. 길 높이가 달라도 산과 구름이 블럭과 같은 거리를 지킨다 */
private fun designY(
    faceBase: Dp,
    y: Float,
): Dp = faceBase - (DESIGN_FACE_BASE - y).dp

/** 길을 과거로 끈 거리에 비율을 곱한 이동량. 처음 재기 전에는 최대값이 정해지지 않아 움직이지 않는다 */
private fun parallax(
    scroll: ScrollState,
    factor: Float,
): Float = if (scroll.maxValue == Int.MAX_VALUE) 0f else (scroll.maxValue - scroll.value) * factor

/** 하늘 그라데이션과 구름. 구름은 길보다 아주 느리게 따라온다 */
@Composable
internal fun GardenSky(
    scroll: ScrollState,
    faceBase: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(0f to SKY_TOP, 0.78f to SKY_BOTTOM))) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = parallax(scroll, SKY_PARALLAX) }) {
            Image(
                painterResource(R.drawable.growth_garden_cloud0),
                contentDescription = null,
                modifier =
                    Modifier
                        .offset(x = (-29).dp, y = designY(faceBase, 127f))
                        .width(85.dp)
                        .aspectRatio(264f / 148f)
                        .alpha(0.86f),
                contentScale = ContentScale.FillBounds,
            )
            Image(
                painterResource(R.drawable.growth_garden_cloud1),
                contentDescription = null,
                modifier =
                    Modifier
                        .offset(x = 121.dp, y = designY(faceBase, 114f))
                        .width(70.dp)
                        .aspectRatio(281f / 110f)
                        .alpha(0.54f),
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/** 산 그림을 정원 색에 맞춰 채도는 낮추고 조금 밝게 한다(시안 saturate .64, brightness 1.07) */
private val MOUNTAIN_FILTER =
    ColorFilter.colorMatrix(
        ColorMatrix().apply {
            setToScale(1.07f, 1.07f, 1.07f, 1f)
            timesAssign(ColorMatrix().apply { setToSaturation(0.64f) })
        },
    )

/** 옅은 산과 그 앞의 먼 언덕. 길보다 느리게 따라와 멀리 있는 것처럼 보인다 */
@Composable
internal fun GardenFar(
    scroll: ScrollState,
    faceBase: Dp,
    viewportWidth: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().graphicsLayer { translationX = parallax(scroll, FAR_PARALLAX) }) {
        Image(
            painterResource(R.drawable.growth_garden_mountain),
            contentDescription = null,
            modifier =
                Modifier
                    .offset(x = viewportWidth * 0.5f, y = designY(faceBase, 116f))
                    .width(270.dp)
                    .aspectRatio(900f / 785f)
                    .graphicsLayer {
                        alpha = 0.67f
                        compositingStrategy = CompositingStrategy.Offscreen
                    }.drawWithContent {
                        drawContent()
                        // 그림 가장자리를 흐려 하늘에 녹아들게 한다. 좌우는 양끝, 아래는 끝 30%를 지운다
                        drawRect(
                            Brush.horizontalGradient(
                                0f to Color.Transparent,
                                0.19f to Color.Black,
                                0.82f to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                        drawRect(Brush.verticalGradient(0.7f to Color.Black, 0.98f to Color.Transparent), blendMode = BlendMode.DstIn)
                    },
            colorFilter = MOUNTAIN_FILTER,
            contentScale = ContentScale.FillBounds,
        )
        Canvas(Modifier.fillMaxSize()) {
            val unit = 1.dp.toPx()
            val shift = (faceBase.toPx() - DESIGN_FACE_BASE * unit)

            fun y(v: Float) = shift + v * unit

            fun x(v: Float) = (v - 70) * unit
            val right = maxOf(size.width, x(520f)) + 50 * unit
            val hill =
                Path().apply {
                    moveTo(-FAR_OVERDRAW.toPx(), y(237f))
                    lineTo(x(0f), y(237f))
                    // 시안의 Q·T 곡선을 이어지는 제어점으로 풀어 썼다
                    quadraticTo(x(75f), y(191f), x(166f), y(211f))
                    quadraticTo(x(257f), y(231f), x(340f), y(207f))
                    quadraticTo(x(423f), y(183f), x(520f), y(235f))
                    lineTo(right, y(235f))
                    lineTo(right, size.height)
                    lineTo(-FAR_OVERDRAW.toPx(), size.height)
                    close()
                }
            drawPath(hill, HILL)
        }
    }
}

/**
 * 길 레이어. 블럭 가운데를 지나는 곡선을 기준으로 잔디 두 겹과 흙길을 깔고, 풀 포기·꽃·식물·앞으로 올 날의 자리를 그린다.
 * 블럭과 꾸기보다 뒤에 놓이므로 식물이 날짜 글자나 블럭을 가리지 않는다.
 * 그림만 있고 의미 정보가 없어 화면 읽기 도구는 읽지 않는다. 앞으로 올 날도 누를 수 없다.
 */
@Composable
internal fun GardenLand(
    spots: List<GardenSpot>,
    modifier: Modifier = Modifier,
) {
    // 자기 층을 두어 가로 스크롤 중에는 다시 그리지 않고 옮기기만 한다
    Spacer(
        modifier.graphicsLayer().drawWithCache {
            val unit = 1.dp.toPx()
            val centers = spots.map { Offset(it.x.toPx(), it.y.toPx()) }
            val points =
                if (centers.isEmpty()) {
                    emptyList()
                } else {
                    listOf(Offset(0f, centers.first().y)) + centers + Offset(size.width, centers.last().y)
                }

            fun along(dy: Float): Path = smoothPath(points.map { it.copy(y = it.y + dy * unit) })

            fun field(dy: Float): Path =
                along(dy).apply {
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
            val meadow = field(-53f)
            val grass = field(-34f)
            val edge = along(0f)
            val road = along(-1f)
            val lightLine = along(-21f)
            val darkLine = along(22f)
            val top = points.minOfOrNull { it.y } ?: 0f
            val bottom = points.maxOfOrNull { it.y } ?: 0f
            val grassBrush = Brush.verticalGradient(listOf(GRASS_TOP, GRASS_BOTTOM), startY = top - 34 * unit, endY = size.height)
            val roadBrush = Brush.verticalGradient(listOf(PATH_TOP, PATH_BOTTOM), startY = top - 22 * unit, endY = bottom + 22 * unit)
            val shapes = GardenShapes()
            val todaySpot = spots.lastOrNull { !it.future }
            onDrawBehind {
                drawPath(meadow, MEADOW)
                drawPath(grass, grassBrush)
                drawPath(edge, PATH_EDGE, style = Stroke(48 * unit))
                drawPath(road, roadBrush, style = Stroke(43 * unit))
                drawPath(lightLine, PATH_LIGHT_LINE, style = Stroke(2 * unit))
                drawPath(darkLine, PATH_DARK_LINE, style = Stroke(1.5f * unit))
                spots.forEachIndexed { index, spot ->
                    val x = centers[index].x / unit
                    val y = centers[index].y / unit
                    val day = spot.date.toEpochDay()
                    val variety = Math.floorMod(day * 37, 10L) / 9f
                    shapes.tuft(this, x - 29, y + 69, 0.7f)
                    if (day % 2 == 0L) shapes.tuft(this, x + 38, y - 31, 0.7f)
                    if (day % 3 == 0L) shapes.bloom(this, x + 35, y + 77, 0.55f)
                    drawOval(PEBBLE, Offset((x + 33) * unit, (y + 4.8f) * unit), Size(4 * unit, 2.4f * unit))
                    when (spot.plant) {
                        GardenPlant.TREE -> shapes.tree(this, x - 7, y - 41, 0.6f + 0.13f * variety, alternate = day % 2 == 0L)
                        GardenPlant.BUSH -> {
                            shapes.bush(this, x + 2, y - 36, 0.3f + 0.14f * variety)
                            if (day % 2 == 1L) shapes.bloom(this, x - 2, y - 55, 0.65f)
                        }
                        GardenPlant.NONE -> Unit
                    }
                    // 주가 바뀌는 자리(일요일과 월요일 사이) 아래쪽에 덤불을 두어 한 주가 한 덩어리로 보이게 한다
                    if (spot.date.dayOfWeek == DayOfWeek.MONDAY && index > 0) {
                        val floor = size.height / unit
                        shapes.bush(this, x - 36, floor - 20, 0.8f + 0.25f * variety)
                        shapes.bloom(this, x - 49, floor - 59, 0.7f)
                    }
                }
                todaySpot?.let { shapes.bush(this, it.x.toPx() / unit + 157, size.height / unit - 29, 1.4f) }
                spots.forEachIndexed { index, spot ->
                    if (spot.future) drawFutureSlot(centers[index] + Offset(0f, 2 * unit), unit)
                }
            }
        },
    )
}

/** 앞으로 올 날의 빈 자리. 점선 타원만 그린다 */
private fun DrawScope.drawFutureSlot(
    center: Offset,
    unit: Float,
) {
    val topLeft = center - Offset(26 * unit, 14 * unit)
    val oval = Size(52 * unit, 28 * unit)
    drawOval(FUTURE_FILL, topLeft, oval)
    drawOval(
        FUTURE_LINE,
        topLeft,
        oval,
        style = Stroke(1.4f * unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * unit, 4 * unit))),
    )
}

/**
 * 정원의 풀 포기, 꽃, 덤불, 나무. 시안의 SVG 모양을 같은 좌표로 옮겼고, 그릴 때 위치와 크기만 바꾼다.
 * 경로는 한 번만 만들어 모든 자리에서 다시 쓴다.
 */
private class GardenShapes {
    private val tuftPath =
        Path().apply {
            moveTo(0f, 0f)
            relativeQuadraticTo(-1f, -7f, -5f, -9f)
            moveTo(0f, 0f)
            relativeQuadraticTo(0f, -8f, 3f, -11f)
        }
    private val bushPath =
        Path().apply {
            moveTo(-36f, -4f)
            cubicTo(-48f, -23f, -31f, -43f, -18f, -38f)
            cubicTo(-23f, -64f, 12f, -72f, 23f, -48f)
            cubicTo(46f, -49f, 54f, -17f, 35f, -8f)
            cubicTo(18f, 4f, -12f, 4f, -36f, -4f)
            close()
        }
    private val bushBrush =
        Brush.radialGradient(
            0f to FOLIAGE[0],
            0.6f to FOLIAGE[1],
            1f to FOLIAGE[2],
            center = Offset(-19.5f, -49.4f),
            radius = 63f,
        )

    /** 시안 좌표 그대로 그리도록 [x], [y]로 옮기고 dp 크기에 [scale]을 곱한다 */
    private inline fun DrawScope.at(
        x: Float,
        y: Float,
        scale: Float,
        block: DrawScope.() -> Unit,
    ) {
        val unit = 1.dp.toPx()
        withTransform({
            translate(x * unit, y * unit)
            scale(scale * unit, scale * unit, pivot = Offset.Zero)
        }, block)
    }

    fun tuft(
        scope: DrawScope,
        x: Float,
        y: Float,
        scale: Float,
    ) = scope.at(x, y, scale) {
        drawPath(tuftPath, TUFT, style = Stroke(2f, cap = StrokeCap.Round))
    }

    fun bloom(
        scope: DrawScope,
        x: Float,
        y: Float,
        scale: Float,
    ) = scope.at(x, y, scale) { drawBloom() }

    private fun DrawScope.drawBloom() {
        drawLine(BLOOM_STEM, Offset(0f, 3f), Offset(0f, 12f), strokeWidth = 2f)
        listOf(Offset(-3f, 0f), Offset(3f, 0f), Offset(0f, -3f), Offset(0f, 3f)).forEach { drawCircle(BLOOM_PETAL, 3.4f, it) }
        drawCircle(BLOOM_HEART, 2.3f, Offset.Zero)
    }

    fun bush(
        scope: DrawScope,
        x: Float,
        y: Float,
        scale: Float,
    ) = scope.at(x, y, scale) {
        drawOval(BUSH_SHADOW, Offset(-35f, -7f), Size(74f, 14f))
        drawPath(bushPath, bushBrush)
        rotate(-25f, pivot = Offset(-15f, -33f)) { drawOval(BUSH_LIGHT, Offset(-22f, -43f), Size(14f, 20f)) }
    }

    /** [alternate]이면 잎 덩어리의 두 색을 바꿔 칠해 이웃한 나무가 똑같아 보이지 않게 한다 */
    fun tree(
        scope: DrawScope,
        x: Float,
        y: Float,
        scale: Float,
        alternate: Boolean,
    ) = scope.at(x, y, scale) {
        drawOval(TREE_SHADOW, Offset(-47f, -5f), Size(94f, 18f))
        listOf(
            Offset(-5f, 1f) to Offset(-7f, -64f),
            Offset(-5f, -28f) to Offset(-29f, -54f),
            Offset(-5f, -35f) to Offset(22f, -61f),
        ).forEach { (from, to) -> drawLine(TRUNK, from, to, strokeWidth = 13f, cap = StrokeCap.Round) }
        drawLine(TRUNK_LIGHT, Offset(-8f, -6f), Offset(-10f, -52f), strokeWidth = 4f, cap = StrokeCap.Round)
        val first = if (alternate) FOLIAGE else TREE_LEAVES
        val second = if (alternate) TREE_LEAVES else FOLIAGE
        drawLeaves(Offset(-21f, -73f), Size(32f, 40f), first)
        drawLeaves(Offset(24f, -72f), Size(31f, 35f), second)
        drawLeaves(Offset(3f, -105f), Size(32f, 35f), first)
        withTransform({
            translate(-22f, -83f)
            scale(0.9f, 0.9f, pivot = Offset.Zero)
        }) { drawBloom() }
        withTransform({
            translate(17f, -110f)
            scale(0.65f, 0.65f, pivot = Offset.Zero)
        }) { drawBloom() }
    }

    /** 잎 덩어리 하나. 빛이 왼쪽 위에서 오도록 그 자리에 밝은 가운데를 둔다 */
    private fun DrawScope.drawLeaves(
        center: Offset,
        radii: Size,
        colors: List<Color>,
    ) {
        val topLeft = center - Offset(radii.width, radii.height)
        val light = topLeft + Offset(radii.width * 2 * 0.25f, radii.height * 2 * 0.18f)
        val brush =
            Brush.radialGradient(
                0f to colors[0],
                0.6f to colors[1],
                1f to colors[2],
                center = light,
                radius =
                    (radii.width + radii.height) * 0.84f,
            )
        drawOval(brush, topLeft, Size(radii.width * 2, radii.height * 2))
    }
}
