package com.nyamnyam.feature.home.ui.home

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GTheme

/**
 * 시안 G H1의 걷는 장면(`.scene`). 하늘과 모눈, 흐르는 구름·중경·길, 제자리에서 튀며 걷는 꾸기를 그린다(S15P31E101-601 D2~D4).
 *
 * 장면 전체를 이 함수 하나가 맡는다. 걷는 꾸기를 생성 영상이나 애니메이션 자원으로 바꿀 예정이 있으므로,
 * 바꿀 때는 이 함수 안만 고친다. 입력은 걷는지, 잠들었는지, 기록 축하 점프 횟수뿐이다.
 * 장면은 받은 영역을 모두 채우고, 꾸기는 영역 아래쪽 땅 위에 선다. 위쪽은 홈 글자가 겹쳐 놓인다.
 *
 * @param walking 흐르고 걷는 움직임을 보일지. 오프라인이면 false다. 기기 애니메이션 배율이 0이어도 멈춘다
 * @param sleeping 잠든 꾸기를 보일지(E1)
 * @param cheer 같은 날 섭취가 늘어난 횟수. 바뀔 때마다 꾸기가 한 번 뛴다(REQ-HOME-05)
 */
@Composable
internal fun HomeWalkingScene(
    walking: Boolean,
    sleeping: Boolean,
    cheer: Int,
    modifier: Modifier = Modifier,
) {
    val moving = walking && !rememberAnimationsOff()
    val motion = if (moving) rememberSceneMotion() else SceneMotion.STILL
    val jump = remember { Animatable(0f) }
    LaunchedEffect(cheer, sleeping) {
        if (cheer > 0 && !sleeping) {
            jump.animateTo(-24f, tween(JUMP_UP_MS))
            jump.animateTo(0f, tween(JUMP_DOWN_MS))
        } else {
            jump.snapTo(0f)
        }
    }
    val ground = GTheme.colors.background
    val grid = GTheme.colors.grid
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawSky(grid)
            drawClouds(motion.clouds)
            drawMidground(motion.midground)
            drawGround(ground, motion.path)
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = WALKER_BOTTOM)
                .size(WALKER_SIZE),
        ) {
            Canvas(Modifier.align(Alignment.BottomCenter).offset(y = 3.dp).size(WALKER_SIZE, 10.dp)) {
                val scale = 1f - motion.bob * (1f - SHADOW_MIN_SCALE)
                val width = size.width * SHADOW_WIDTH * scale
                drawOval(
                    SceneColors.SHADOW.copy(alpha = SceneColors.SHADOW.alpha * (1f - motion.bob * .3f)),
                    Offset((size.width - width) / 2, 0f),
                    Size(width, size.height),
                )
            }
            GCharacter(
                pose = if (sleeping) "sleep" else "front",
                contentDescription = if (sleeping) HomeTexts.SLEEPING_KKUGI else HomeTexts.WALKING_KKUGI,
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        transformOrigin = TransformOrigin(.5f, 1f)
                        // 시안은 정면 그림을 좌우로 뒤집어 오른쪽으로 걷게 한다. 잠든 꾸기는 뒤집지 않는다
                        scaleX = if (sleeping) 1f else -1f
                        translationY = jump.value.dp.toPx() - BOB_HEIGHT.toPx() * motion.bob
                        rotationZ = if (moving) (motion.bob * 2f - 1f) * BOB_DEGREES else 0f
                    },
            )
        }
    }
}

/**
 * 장면의 움직임 값. 각 값은 0~1이다. 값은 그리기 단계(Canvas, graphicsLayer)에서만 읽는다.
 * 구성 단계에서 읽으면 매 프레임 장면 전체가 다시 구성되기 때문이다(리뷰 F4)
 */
private class SceneMotion(
    private val cloudState: State<Float>,
    private val midgroundState: State<Float>,
    private val pathState: State<Float>,
    private val bobState: State<Float>,
) {
    val clouds: Float get() = cloudState.value
    val midground: Float get() = midgroundState.value
    val path: Float get() = pathState.value
    val bob: Float get() = bobState.value

    companion object {
        private val ZERO = mutableFloatStateOf(0f)
        val STILL = SceneMotion(ZERO, ZERO, ZERO, ZERO)
    }
}

@Composable
private fun rememberSceneMotion(): SceneMotion {
    val transition = rememberInfiniteTransition(label = "home-scene")

    @Composable
    fun loop(
        millis: Int,
        mode: RepeatMode = RepeatMode.Restart,
    ) = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing), mode), label = "loop$millis")
    val clouds = loop(CLOUD_MS)
    val midground = loop(MIDGROUND_MS)
    val path = loop(PATH_MS)
    val bob = loop(BOB_MS, RepeatMode.Reverse)
    return SceneMotion(clouds, midground, path, bob)
}

/** 기기의 애니메이션 배율이 0이면(움직임 줄이기) 장면을 멈춘다. 시안의 `prefers-reduced-motion`과 같은 뜻이다 */
@Composable
private fun rememberAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

private fun DrawScope.drawSky(grid: Color) {
    drawRect(Brush.verticalGradient(0f to SceneColors.SKY_TOP, .78f to SceneColors.SKY_BOTTOM, 1f to SceneColors.SKY_BOTTOM))
    val step = 14.dp.toPx()
    var x = 0f
    while (x < size.width) {
        drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        y += step
    }
}

/** 300dp 폭 구름 띠를 26초에 한 번 왼쪽으로 흘린다(`.clouds`) */
private fun DrawScope.drawClouds(phase: Float) {
    val tile = 300.dp.toPx()
    val top = size.height * CLOUD_TOP
    var start = -phase * tile
    while (start < size.width) {
        translate(start, top) {
            cloud(60f, 22f, 46f, 13f, SceneColors.CLOUD)
            cloud(92f, 14f, 26f, 10f, SceneColors.CLOUD)
            cloud(220f, 30f, 34f, 10f, SceneColors.CLOUD_FAINT)
        }
        start += tile
    }
}

private fun DrawScope.cloud(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    color: Color,
) {
    drawOval(color, Offset((cx - rx).dp.toPx(), (cy - ry).dp.toPx()), Size((rx * 2).dp.toPx(), (ry * 2).dp.toPx()))
}

/** 꽃나무·벤치·파란 나무·가로등이 이어진 600dp 띠를 16초에 한 번 흘린다(`.midl`의 SVG) */
private fun DrawScope.drawMidground(phase: Float) {
    val tile = 600.dp.toPx()
    val top = size.height - (MIDGROUND_BOTTOM + MIDGROUND_HEIGHT).dp.toPx()
    clipRect {
        var start = -phase * tile
        while (start < size.width) {
            translate(start, top) { midgroundTile() }
            start += tile
        }
    }
}

private fun DrawScope.midgroundTile() {
    fun rect(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        color: Color,
        r: Float = 0f,
    ) = drawRoundRect(color, Offset(x.dp.toPx(), y.dp.toPx()), Size(w.dp.toPx(), h.dp.toPx()), CornerRadius(r.dp.toPx()))

    fun circle(
        x: Float,
        y: Float,
        r: Float,
        color: Color,
    ) = drawCircle(color, r.dp.toPx(), Offset(x.dp.toPx(), y.dp.toPx()))

    fun oval(
        x: Float,
        y: Float,
        rx: Float,
        ry: Float,
        color: Color,
    ) = drawOval(color, Offset((x - rx).dp.toPx(), (y - ry).dp.toPx()), Size((rx * 2).dp.toPx(), (ry * 2).dp.toPx()))
    // 꽃나무
    rect(60f, 60f, 8f, 46f, SceneColors.TRUNK, 3f)
    circle(64f, 46f, 26f, SceneColors.BLOSSOM)
    circle(44f, 60f, 16f, SceneColors.BLOSSOM_DEEP)
    circle(84f, 58f, 18f, SceneColors.BLOSSOM_LIGHT)
    // 벤치
    rect(170f, 60f, 74f, 8f, SceneColors.BENCH_TOP, 3f)
    rect(170f, 73f, 74f, 8f, SceneColors.BENCH_BACK, 3f)
    rect(177f, 81f, 6f, 24f, SceneColors.BENCH_LEG)
    rect(231f, 81f, 6f, 24f, SceneColors.BENCH_LEG)
    // 파란 나무
    rect(354f, 52f, 8f, 54f, SceneColors.TRUNK_DARK, 3f)
    oval(358f, 40f, 28f, 34f, SceneColors.TREE_BLUE)
    oval(350f, 34f, 12f, 14f, SceneColors.TREE_BLUE_LIGHT)
    // 가로등과 덤불
    rect(460f, 30f, 4f, 76f, SceneColors.LAMP_POST, 2f)
    circle(462f, 28f, 8f, SceneColors.LAMP_LIGHT)
    oval(520f, 98f, 34f, 14f, SceneColors.BUSH_BLUE)
    oval(544f, 100f, 20f, 10f, SceneColors.BLOSSOM_LIGHT)
}

/** 화면 배경색 언덕과 그 위를 흐르는 점선 길(`.ground`, `.path`) */
private fun DrawScope.drawGround(
    ground: Color,
    phase: Float,
) {
    val height = GROUND_HEIGHT.dp.toPx()
    val top = size.height - height
    drawRoundRect(
        ground,
        Offset(-size.width * .1f, top),
        Size(size.width * 1.2f, height + 40.dp.toPx()),
        CornerRadius(size.width * .6f, 16.dp.toPx()),
    )
    val dash = 14.dp.toPx()
    val gap = 12.dp.toPx()
    val pathY = top + 16.dp.toPx()
    val left = size.width * .02f
    val right = size.width * .98f
    clipRect(left, pathY, right, pathY + 3.dp.toPx()) {
        var x = left - phase * (dash + gap)
        while (x < right) {
            drawRoundRect(SceneColors.PATH, Offset(x, pathY), Size(dash, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
            x += dash + gap
        }
    }
}

/** 장면 그림 고유 색. 시안 `.scene`·`.midl` SVG의 값이며 장면에서만 쓰므로 공통 토큰에 올리지 않는다(D3) */
private object SceneColors {
    val SKY_TOP = Color(0xFFCFE6FB)
    val SKY_BOTTOM = Color(0xFFEAF4FD)
    val CLOUD = Color(0xFFFFFFFF)
    val CLOUD_FAINT = Color(0xD9FFFFFF)
    val TRUNK = Color(0xFFC9A27E)
    val TRUNK_DARK = Color(0xFFB9946F)
    val BLOSSOM = Color(0xFFFFC4D3)
    val BLOSSOM_DEEP = Color(0xFFFFB3C6)
    val BLOSSOM_LIGHT = Color(0xFFFFD6E1)
    val BENCH_TOP = Color(0xFFF0DFC8)
    val BENCH_BACK = Color(0xFFE8D3B8)
    val BENCH_LEG = Color(0xFFD9BE9C)
    val TREE_BLUE = Color(0xFFA9D3FB)
    val TREE_BLUE_LIGHT = Color(0xFFC6E2FC)
    val LAMP_POST = Color(0xFFB8C4D0)
    val LAMP_LIGHT = Color(0xFFFFE9A8)
    val BUSH_BLUE = Color(0xFFCFE3F7)
    val PATH = Color(0xFFD3E1EE)
    val SHADOW = Color(0x211F2328)
}

private val WALKER_SIZE = 140.dp
private val WALKER_BOTTOM = 30.dp
private val BOB_HEIGHT = 6.dp
private const val BOB_DEGREES = 3f
private const val SHADOW_WIDTH = .51f
private const val SHADOW_MIN_SCALE = .82f
private const val CLOUD_TOP = .33f
private const val MIDGROUND_BOTTOM = 46f
private const val MIDGROUND_HEIGHT = 110f
private const val GROUND_HEIGHT = 60f
private const val CLOUD_MS = 26_000
private const val MIDGROUND_MS = 16_000
private const val PATH_MS = 600
private const val BOB_MS = 420
private const val JUMP_UP_MS = 180
private const val JUMP_DOWN_MS = 240
