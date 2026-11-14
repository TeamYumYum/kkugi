package com.nyamnyam.feature.growth.ui.growthhome

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GTheme
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

internal val PATH_BLOCK_WIDTH = 56.dp

/** 점토 윗면의 높이. 시안 clay의 타원(가로 반지름 28, 세로 반지름 15)을 그대로 옮겼다 */
internal val PATH_BLOCK_FACE_HEIGHT = 30.dp

/** 옆면 두께. 같은 윗면을 1dp씩 이만큼 아래로 겹쳐 옆면을 만든다 */
private const val CLAY_DEPTH_STEPS = 5
private val CLAY_STEP = 1.dp

/** 표시 크기와 세로 눌림. 윗면이 납작한 타원이라 표시도 같은 비율로 눌러야 바닥에 찍힌 것처럼 보인다 */
private val MARK_SIZE = 23.dp
private const val MARK_SQUASH = 0.56f

/** 밝은 표시를 진한 표시보다 오른쪽 아래로 밀어 두는 거리. 홈 아래쪽 벽에 빛이 닿은 것처럼 보이게 한다 */
private val MARK_EMBOSS = 0.6.dp

/**
 * 점토 디딤돌 블럭. 식단 달성은 포크, 운동 기록은 덤벨로 나타내고, 주간 목표를 채운 날만 금색이다.
 * 반짝이는 하이라이트는 두지 않는다. 정원 배경이 무광이라 광택이 있으면 블럭만 떠 보이기 때문이다.
 */
@Composable
internal fun GrowthPathBlock(
    block: PathBlock,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val style = pathBlockStyle(block)
    // 날짜에서 모양을 정한다. 다시 그리거나 화면을 다시 열어도 같은 날의 돌은 같은 모양이어야 한다
    val wobble = remember(block.date) { clayWobble(block.date) }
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
        Box(
            Modifier
                .size(width = PATH_BLOCK_WIDTH, height = PATH_BLOCK_FACE_HEIGHT + CLAY_STEP * CLAY_DEPTH_STEPS)
                .drawWithCache {
                    val rx = size.width / 2
                    val ry = PATH_BLOCK_FACE_HEIGHT.toPx() / 2
                    val outline = clayOutline(Offset(rx, ry), rx, ry, wobble)
                    val faceBrush =
                        Brush.linearGradient(
                            0f to mixColor(style.face, Color.White, 0.2f),
                            0.5f to style.face,
                            1f to mixColor(style.face, style.side, 0.22f),
                            start = Offset.Zero,
                            end = Offset(size.width, ry * 2),
                        )
                    val sideBrush =
                        Brush.horizontalGradient(
                            0f to mixColor(style.side, style.face, 0.32f),
                            0.45f to style.side,
                            1f to mixColor(style.side, CLAY_SOIL, 0.14f),
                        )
                    val grain = clayGrainBrush(density)
                    val step = CLAY_STEP.toPx()
                    onDrawWithContent {
                        if (style.look == ClayLook.TODAY) drawTodayGlow(Offset(rx, ry + step * CLAY_DEPTH_STEPS / 2))
                        drawClayShadow(Offset(rx + 3.dp.toPx(), ry + step * (CLAY_DEPTH_STEPS + 1)))
                        for (k in CLAY_DEPTH_STEPS downTo 1) {
                            translate(top = step * k) { drawPath(outline, sideBrush) }
                        }
                        drawPath(outline, faceBrush)
                        drawContent()
                        drawPath(outline, grain, alpha = CLAY_GRAIN_ALPHA)
                    }
                },
        ) {
            Box(Modifier.size(width = PATH_BLOCK_WIDTH, height = PATH_BLOCK_FACE_HEIGHT), contentAlignment = Alignment.Center) {
                // 도장처럼 눌러 찍는다. 밝은 표시를 조금 밀어 먼저 그리고, 그 위에 진한 표시를 그린다
                StreakMarkIcon(
                    mark = style.icon,
                    size = MARK_SIZE,
                    tint = mixColor(style.face, Color.White, 0.3f),
                    modifier = Modifier.offset(MARK_EMBOSS, MARK_EMBOSS).graphicsLayer { scaleY = MARK_SQUASH },
                )
                StreakMarkIcon(
                    mark = style.icon,
                    size = MARK_SIZE,
                    tint = style.iconTint,
                    modifier = Modifier.graphicsLayer { scaleY = MARK_SQUASH },
                )
            }
        }
        PathDateLabel(block.date, today = block.kind == BlockKind.TODAY, Modifier.padding(top = LABEL_GAP))
        // 꾸기가 선 블럭 표시. 자리는 늘 비워 두어 선택이 바뀌어도 글자가 움직이지 않게 한다
        Box(
            Modifier
                .padding(top = SELECTION_GAP)
                .size(width = 12.dp, height = 3.dp)
                .then(
                    if (selected) {
                        Modifier.background(GTheme.colors.primaryInk, RoundedCornerShape(1.5.dp)).testTag("growth-path-selected")
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

/** 윗면 가운데에서 날짜 글자 위쪽까지 26dp(시안 `.label` top). 블럭 상자 높이를 뺀 나머지다 */
private val LABEL_GAP = 26.dp - PATH_BLOCK_FACE_HEIGHT / 2 - CLAY_STEP * CLAY_DEPTH_STEPS

/** 두 줄 글자(14 + 14)와 막대 사이. 시안에서 막대가 글자 아래 끝에 거의 붙어 있다 */
private val SELECTION_GAP = 0.dp

/** 정원 위 날짜 글자 색. 풀색 바탕에서 읽히도록 회색에 초록을 조금 섞었다(시안 `.label`). G 토큰에 없어 값으로 둔다 */
private val GARDEN_LABEL = Color(0xFF5D6655)

/**
 * 블럭과 앞으로 올 날 아래의 두 줄 날짜. 위 줄은 요일(오늘은 "오늘"), 아래 줄은 "11/12"다.
 * 블럭 설명이 같은 내용을 읽으므로 화면 읽기 도구에는 내보내지 않는다.
 */
@Composable
internal fun PathDateLabel(
    date: LocalDate,
    today: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = if (today) GTheme.colors.primaryInk else GARDEN_LABEL
    val base = GTheme.typography.body.copy(fontSize = 10.sp, lineHeight = 14.sp, color = color)
    Column(
        modifier.width(64.dp).clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(GrowthHomeTexts.blockWeekday(date, today), style = base.copy(fontWeight = FontWeight.Bold), maxLines = 1)
        Text(GrowthHomeTexts.blockDate(date), style = base.copy(fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** 블럭 재질의 종류. 시안 `look()`의 네 가지다 */
internal enum class ClayLook {
    /** 식단 달성이나 운동 기록처럼 표시가 있는 날 */
    BLUE,

    /** 주간 운동 목표를 채운 날 */
    GOLD,

    /** 표시가 없는 날(식단 미달·판정 없음이면서 운동 없음). 길과 같은 흙색 맨돌이다 */
    PLAIN,

    /** 판정 전인 오늘. 중립색 돌 아래에 옅은 파란 빛을 깐다 */
    TODAY,
}

/** 화면 전용 색과 아이콘. 서버의 식단 판정은 바꾸지 않는다. */
internal data class PathBlockStyle(
    val look: ClayLook,
    val face: Color,
    val side: Color,
    val iconTint: Color,
    val icon: StreakMark = StreakMark.NONE,
)

/** 블럭에 찍을 표시. 오늘은 식단 판정 전이라 운동 기록이 있을 때 덤벨만 남는다(StreakMark 규칙 그대로) */
internal fun PathBlock.streakMark(): StreakMark =
    StreakMark.of(
        dietAchieved = kind == BlockKind.DONE,
        workedOut =
            workout != WorkoutBlockMark.NONE,
    )

/** 블럭 재질을 고른다. 금색이 오늘보다 앞선다. 오늘 주간 목표를 채웠으면 그 보상이 먼저 보여야 하기 때문이다 */
internal fun clayLook(block: PathBlock): ClayLook =
    when {
        block.workout == WorkoutBlockMark.WEEKLY_GOAL -> ClayLook.GOLD
        block.kind == BlockKind.TODAY -> ClayLook.TODAY
        block.streakMark() == StreakMark.NONE -> ClayLook.PLAIN
        else -> ClayLook.BLUE
    }

// 점토 블럭 색(시안 garden-blocks.html의 PAL). G 토큰의 primarySoft·primary와 금색을 무광으로 조금 누른 값이라
// 토큰에 대응하는 이름이 없다. 정원 배경과 함께 정한 화면 전용 색이므로 다른 화면에 쓰지 않도록 이 파일 안에 값으로 둔다
private val BLUE_FACE = Color(0xFFDCEBFA)
private val BLUE_SIDE = Color(0xFF7DB0E6)

/** 황금 블럭의 금색. G 토큰에 없어 값으로 둔다(S15P31E101-483). 광택을 뺀 만큼 면과 옆면을 조금 눌렀다 */
private val GOLD_FACE = Color(0xFFF4D865)
private val GOLD_SIDE = Color(0xFFD0A43A)
private val GOLD_ICON = Color(0xFFAC7711)

/** 표시 없는 날은 흙길과 같은 계열이라 길에 놓인 맨돌로 읽힌다 */
private val PLAIN_FACE = Color(0xFFEADFC9)
private val PLAIN_SIDE = Color(0xFFD2C2A2)

/** 오늘은 판정 전이라 색을 싣지 않은 중립색이다. 아래의 파란 빛([TODAY_GLOW])으로 오늘을 알린다 */
private val TODAY_FACE = Color(0xFFF7F4EC)
private val TODAY_SIDE = Color(0xFFD8D0BF)

/** 옆면 오른쪽을 어둡게 누를 때 섞는 흙색과 바닥 그림자 색 */
private val CLAY_SOIL = Color(0xFF4E4232)
private val CLAY_SHADOW = Color(0xFF6A5838)

/** 오늘 블럭 아래의 옅은 파란 빛. 가운데에서 바깥으로 흐려진다 */
private val TODAY_GLOW = listOf(Color(0xFFC9E0F6), Color(0xFFCFE3F7), Color(0xFFD6E8F8))

@Composable
internal fun pathBlockStyle(block: PathBlock): PathBlockStyle {
    val ink = GTheme.colors.primaryInk
    val mark = block.streakMark()
    return when (val look = clayLook(block)) {
        ClayLook.GOLD -> PathBlockStyle(look, GOLD_FACE, GOLD_SIDE, GOLD_ICON, mark)
        ClayLook.TODAY -> PathBlockStyle(look, TODAY_FACE, TODAY_SIDE, ink, mark)
        ClayLook.PLAIN -> PathBlockStyle(look, PLAIN_FACE, PLAIN_SIDE, ink, mark)
        ClayLook.BLUE -> PathBlockStyle(look, BLUE_FACE, BLUE_SIDE, ink, mark)
    }
}

/** 손으로 빚은 외곽선의 흔들림 위상. 같은 날짜는 언제나 같은 값이다 */
internal data class ClayWobble(
    val a: Float,
    val b: Float,
    val c: Float,
)

internal fun clayWobble(date: LocalDate): ClayWobble {
    val random = SeededRandom(date.toEpochDay())
    return ClayWobble(random.next() * 6, random.next() * 6, random.next() * 6)
}

/** 각도 [t]에서 반지름에 곱할 값. 시안 `blob`의 식이다. 1에서 5% 넘게 벗어나지 않아 블럭 크기는 거의 그대로다 */
internal fun ClayWobble.radiusAt(t: Float): Float = 1f + 0.022f * sin(2 * t + a) + 0.018f * sin(3 * t + b) + 0.01f * sin(5 * t + c)

private const val CLAY_OUTLINE_POINTS = 40

/** 반지름을 각도마다 조금씩 흔든 타원. 점 사이는 부드러운 곡선으로 잇는다 */
private fun clayOutline(
    center: Offset,
    rx: Float,
    ry: Float,
    wobble: ClayWobble,
): Path {
    val points =
        List(CLAY_OUTLINE_POINTS) { k ->
            val t = (2 * PI * k / CLAY_OUTLINE_POINTS).toFloat()
            val m = wobble.radiusAt(t)
            Offset(center.x + rx * m * cos(t), center.y + ry * m * sin(t))
        }
    return smoothPath(points, closed = true)
}

/**
 * 점들을 지나는 부드러운 곡선(Catmull-Rom을 3차 베지어로 옮긴 것). 시안의 `smooth`와 `blob`이 쓰는 식과 같다.
 * 정원의 흙길도 이 곡선으로 그리므로 블럭과 길이 같은 성질의 선을 쓴다.
 */
internal fun smoothPath(
    points: List<Offset>,
    closed: Boolean = false,
): Path {
    val path = Path()
    if (points.isEmpty()) return path
    val n = points.size

    fun at(i: Int): Offset = if (closed) points[Math.floorMod(i, n)] else points[i.coerceIn(0, n - 1)]
    path.moveTo(points[0].x, points[0].y)
    val segments = if (closed) n else n - 1
    for (i in 0 until segments) {
        val a = at(i - 1)
        val b = at(i)
        val c = at(i + 1)
        val e = at(i + 2)
        path.cubicTo(
            b.x + (c.x - a.x) / 6,
            b.y + (c.y - a.y) / 6,
            c.x - (e.x - b.x) / 6,
            c.y - (e.y - b.y) / 6,
            c.x,
            c.y,
        )
    }
    if (closed) path.close()
    return path
}

/** sRGB에서 두 색을 섞는다. 시안의 `mix`와 같은 방식이라 같은 비율이면 같은 색이 나온다 */
internal fun mixColor(
    from: Color,
    to: Color,
    fraction: Float,
): Color =
    Color(
        red = from.red + (to.red - from.red) * fraction,
        green = from.green + (to.green - from.green) * fraction,
        blue = from.blue + (to.blue - from.blue) * fraction,
        alpha = from.alpha + (to.alpha - from.alpha) * fraction,
    )

private fun DrawScope.drawTodayGlow(center: Offset) {
    val radius = 38.dp.toPx()
    // 원형 빛을 세로로 눌러 블럭과 같은 납작한 타원으로 만든다
    scale(scaleX = 1f, scaleY = 21f / 38f, pivot = center) {
        drawCircle(
            Brush.radialGradient(
                0f to TODAY_GLOW[0],
                0.72f to TODAY_GLOW[1].copy(alpha = 0.9f),
                1f to TODAY_GLOW[2].copy(alpha = 0f),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
}

/** 블럭이 길에 닿는 자리의 그림자. 옆면보다 먼저 그려 아래쪽 가장자리로만 비어져 나온다 */
private fun DrawScope.drawClayShadow(center: Offset) {
    val radius = 32.dp.toPx()
    scale(scaleX = 1f, scaleY = 12f / 32f, pivot = center) {
        drawCircle(
            Brush.radialGradient(
                0f to CLAY_SHADOW.copy(alpha = 0.30f),
                0.62f to CLAY_SHADOW.copy(alpha = 0.17f),
                1f to CLAY_SHADOW.copy(alpha = 0f),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
}

/** 결 무늬를 윗면에 얹는 세기 */
private const val CLAY_GRAIN_ALPHA = 0.55f

/** 결 무늬 한 장의 크기(dp). 이어 붙여도 끊기지 않게 만든 무늬라 반복해 깐다 */
private const val CLAY_GRAIN_SIZE = 48

/** 무광 결 무늬. 블럭마다 만들지 않고 처음 한 번만 만들어 모든 블럭이 함께 쓴다 */
private val clayGrain: ImageBitmap by lazy { clayGrainBitmap() }

private fun clayGrainBrush(density: Float): ShaderBrush {
    val shader = ImageShader(clayGrain, TileMode.Repeated, TileMode.Repeated)
    // 무늬는 픽셀로 만들었으므로 화면 밀도만큼 키워 기기마다 결의 굵기를 같게 한다
    shader.setLocalMatrix(Matrix().apply { setScale(density, density) })
    return ShaderBrush(shader)
}

/**
 * 시안 `noiseURL(48, 3, 4, 30, 26, .3)`을 옮긴 무늬. 4칸 간격 격자값을 부드럽게 이은 얼룩에 아주 약한 잔결을 더했다.
 * 밝은 쪽은 따뜻한 흰색, 어두운 쪽은 흙색이고 둘 다 거의 투명하다.
 */
private fun clayGrainBitmap(): ImageBitmap {
    val size = CLAY_GRAIN_SIZE
    val cell = 4
    val random = SeededRandom(3)
    val n = size / cell
    val grid = FloatArray(n * n) { random.next() * 2 - 1 }

    fun at(
        x: Int,
        y: Int,
    ): Float = grid[Math.floorMod(y, n) * n + Math.floorMod(x, n)]

    fun smooth(t: Float): Float = t * t * (3 - 2 * t)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        for (x in 0 until size) {
            val gx = x.toFloat() / cell
            val gy = y.toFloat() / cell
            val x0 = floor(gx).toInt()
            val y0 = floor(gy).toInt()
            val tx = smooth(gx - x0)
            val ty = smooth(gy - y0)
            val top = at(x0, y0) * (1 - tx) + at(x0 + 1, y0) * tx
            val bottom = at(x0, y0 + 1) * (1 - tx) + at(x0 + 1, y0 + 1) * tx
            val v = (top * (1 - ty) + bottom * ty) * 0.8f + (random.next() * 2 - 1) * 0.3f
            pixels[y * size + x] =
                if (v > 0) {
                    argb((v * 26).roundToInt().coerceAtMost(255), 255, 249, 236)
                } else {
                    argb((-v * 30).roundToInt().coerceAtMost(255), 96, 80, 58)
                }
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun argb(
    alpha: Int,
    red: Int,
    green: Int,
    blue: Int,
): Int = (alpha shl 24) or (red shl 16) or (green shl 8) or blue

/** 시안의 `rng`와 같은 수열. 같은 씨앗이면 언제나 같은 값이 나와 모양과 무늬가 그릴 때마다 바뀌지 않는다 */
internal class SeededRandom(
    seed: Long,
) {
    private var state = Math.floorMod(seed * 9301 + 49297, 233280L).let { if (it == 0L) 7L else it }

    fun next(): Float {
        state = state * 16807 % 2147483647
        return (state.toDouble() / 2147483647).toFloat()
    }
}
