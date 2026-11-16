package com.nyamnyam.feature.home.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.feature.home.R
import com.nyamnyam.feature.home.ui.home.garden.GardenDaylight
import com.nyamnyam.feature.home.ui.home.garden.GardenGeometry
import com.nyamnyam.feature.home.ui.home.garden.GardenLight
import com.nyamnyam.feature.home.ui.home.garden.GardenMotion
import com.nyamnyam.feature.home.ui.home.garden.GardenSprite
import com.nyamnyam.feature.home.ui.home.garden.LocalGardenSpriteDecoder
import com.nyamnyam.feature.home.ui.home.garden.LocalGardenWalkSupported
import com.nyamnyam.feature.home.ui.home.garden.StrollMode
import com.nyamnyam.feature.home.ui.home.garden.rememberGardenMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import android.graphics.Canvas as AndroidCanvas

/**
 * 정원 안을 걷는 꾸기로 장면 전체를 채운다(S15P31E101-600, E05).
 *
 * 뒤 층(하늘, 나무, 뒤 덤불, 풀, 길) → 그림자 → 꾸기 → 앞 덤불 순서로 그린다. 앞 덤불은 길로 솟아 있어 지나갈 때
 * 꾸기의 발과 다리 아래를 가린다. 뒤 층은 0.5배, 앞 층은 1.45배로 흘러 깊이가 생긴다. 꾸기는 7~13초 걷고
 * 2.2~4.4초 쉬며, 쉰 뒤 30% 확률로 돌아선다. 옆으로 끌면 끄는 쪽으로 걷고, 꾸기를 누르면 뛰고, 길게 누르면
 * 하트를 안는다. 한국 시각에 맞춰 같은 빛을 정원과 꾸기에 함께 걸고, 22시부터 6시까지는 잠든다.
 * 애니메이션 자원을 바꿀 때는 이 파일과 `garden` 패키지만 고친다. 위쪽에는 기존 홈 글자가 겹쳐 놓인다.
 *
 * @param walking 오프라인이면 false다. 기기 애니메이션 배율이 0이어도 멈춘다
 * @param sleeping 기존 잠든 꾸기를 보일지
 * @param cheer 같은 날 섭취가 늘어난 횟수. 바뀔 때마다 꾸기가 한 번 뛴다
 * @param clock 시각별 빛과 잠드는 시각을 정한다. 한국 시각으로 읽는다
 * @param pathFraction 꾸기의 발(길 가운데)이 장면 높이의 어디에 오는지
 */
@Composable
internal fun HomeWalkingScene(
    walking: Boolean,
    sleeping: Boolean,
    cheer: Int,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemUTC(),
    pathFraction: Float = GARDEN_PATH_FRACTION,
) {
    val animationsOff = rememberAnimationsOff()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val minute = rememberGardenMinute(clock, resumed)
    val light = remember(minute) { GardenDaylight.sample(minute) }
    val filter = remember(light) { if (light.isNeutral) null else ColorFilter.colorMatrix(ColorMatrix(light.matrix)) }
    val asleep = sleeping || GardenDaylight.isSleepTime(minute)
    val moving = walking && !animationsOff && resumed
    val motion = rememberGardenMotion(moving, asleep, cheer)
    val back = ImageBitmap.imageResource(R.drawable.kkugi_garden_back)
    val front = ImageBitmap.imageResource(R.drawable.kkugi_garden_front)
    val stars = remember { gardenStars() }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toFloat()
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else width * 2
        val geometry =
            remember(width, height, density.density, pathFraction) { GardenGeometry(width, height, density.density, pathFraction) }
        val interactive = moving && !asleep
        val edge = with(density) { DRAG_EDGE.toPx() }
        Box(Modifier.fillMaxSize().gardenDrag(interactive, geometry.unit, edge, motion))
        Canvas(Modifier.fillMaxSize()) {
            drawRect(GARDEN_SKY, size = Size(size.width, geometry.backTop + 2f), colorFilter = filter)
            drawTiles(back, geometry.backTop, geometry.backScale, motion.back.floatValue * geometry.unit, filter)
            drawSky(light, geometry)
            if (light.stars > 0f) drawStars(stars, light.stars, geometry, if (moving) motion.seconds.floatValue else 0f)
            val walkingNow = moving && !asleep && motion.mode.value == StrollMode.Walk && !motion.reacting.value
            drawShadow(geometry, if (walkingNow) motion.seconds.floatValue else null)
        }
        val (walkerWidth, walkerHeight) =
            with(density) {
                if (asleep) {
                    (geometry.kkugiWidth * SLEEP_WIDTH).toDp() to (geometry.kkugiWidth * SLEEP_WIDTH * SLEEP_ASPECT).toDp()
                } else {
                    geometry.kkugiWidth.toDp() to geometry.kkugiHeight.toDp()
                }
            }
        Box(
            Modifier
                .offset {
                    IntOffset(
                        ((width - walkerWidth.toPx()) / 2).roundToInt(),
                        (geometry.feetY - walkerHeight.toPx() + walkerHeight.toPx() * FEET_PADDING).roundToInt(),
                    )
                }.size(walkerWidth, walkerHeight)
                .graphicsLayer {
                    translationY =
                        motion.jump.value.dp
                            .toPx()
                }.pointerInput(interactive) {
                    if (interactive) {
                        detectTapGestures(
                            onTap = { scope.launch { motion.hop() } },
                            onLongPress = { motion.react(scope) },
                        )
                    }
                },
        ) {
            if (asleep) {
                GCharacter(
                    pose = "sleep",
                    contentDescription = HomeTexts.SLEEPING_KKUGI,
                    modifier = Modifier.fillMaxSize().gardenTint(filter),
                )
            } else {
                val sprite =
                    when {
                        motion.reacting.value -> GardenSprite.Heart
                        motion.mode.value == StrollMode.Idle -> GardenSprite.Idle
                        else -> GardenSprite.Walk
                    }
                GardenWalker(
                    sprite = sprite,
                    playing = moving && !motion.jumping.value,
                    animationsOff = animationsOff,
                    light = light,
                    filter = filter,
                    walkerWidth = walkerWidth,
                    walkerHeight = walkerHeight,
                    mirrored = { motion.direction.intValue < 0 },
                )
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                GARDEN_GROUND,
                topLeft = Offset(0f, geometry.frontBottom - 2f),
                size = Size(size.width, size.height - geometry.frontBottom + 2f),
                colorFilter = filter,
            )
            drawTiles(front, geometry.frontTop, geometry.frontScale, motion.front.floatValue * geometry.unit, filter)
        }
    }
}

/** 좌우가 이어지는 그림을 [shift]만큼 밀어 장면 폭을 덮을 만큼 되풀이한다. */
private fun DrawScope.drawTiles(
    image: ImageBitmap,
    top: Float,
    scale: Float,
    shift: Float,
    filter: ColorFilter?,
) {
    val tileWidth = ceil(image.width * scale).toInt().coerceAtLeast(1)
    val tileHeight = ceil(image.height * scale).toInt()
    var x = -GardenMotion.wrap(shift, tileWidth.toFloat())
    while (x < size.width) {
        translate(left = x, top = top) {
            drawImage(image, dstSize = IntSize(tileWidth, tileHeight), colorFilter = filter)
        }
        x += tileWidth
    }
}

/** 시안처럼 위쪽만 하늘색으로 곱해 덧칠한다. 아래로 갈수록 흰색이라 원래 색이 남는다. */
private fun DrawScope.drawSky(
    light: GardenLight,
    geometry: GardenGeometry,
) {
    val stops = light.sky.map { (at, argb) -> at to Color(argb) }.toTypedArray()
    drawRect(
        Brush.verticalGradient(*stops, startY = 0f, endY = geometry.skyBottom),
        size = Size(size.width, geometry.skyBottom),
        alpha = light.skyAlpha,
        blendMode = BlendMode.Multiply,
    )
}

private class GardenStar(
    val x: Float,
    val y: Float,
    val radius: Float,
    val delay: Float,
)

private fun gardenStars(): List<GardenStar> {
    val random = Random(STAR_SEED)
    return List(STAR_COUNT) { GardenStar(random.nextFloat(), random.nextFloat(), .5f + random.nextFloat(), random.nextFloat()) }
}

private fun DrawScope.drawStars(
    stars: List<GardenStar>,
    strength: Float,
    geometry: GardenGeometry,
    seconds: Float,
) {
    stars.forEach { star ->
        val wave = .5f - .5f * cos(2f * PI.toFloat() * (seconds / STAR_PERIOD_S + star.delay))
        drawCircle(
            Color.White,
            radius = star.radius * geometry.unit,
            center = Offset(star.x * size.width, star.y * geometry.starsBottom),
            alpha = strength * (.3f + .7f * wave),
        )
    }
}

/** 걷는 동안([seconds]가 있으면) 그림자가 걸음에 맞춰 살짝 늘었다 줄었다 한다. */
private fun DrawScope.drawShadow(
    geometry: GardenGeometry,
    seconds: Float?,
) {
    val width = SHADOW_WIDTH * geometry.unit
    val height = SHADOW_HEIGHT * geometry.unit
    val center = Offset(size.width / 2, geometry.feetY - SHADOW_LIFT * geometry.unit)
    val stretch = seconds?.let { 1f + sin(it * 1_000f / SHADOW_STEP_MS) * .05f } ?: 1f
    scale(scaleX = stretch, scaleY = height / width, pivot = center) {
        drawCircle(
            Brush.radialGradient(
                0f to SHADOW,
                .6f to SHADOW.copy(alpha = .18f),
                1f to Color.Transparent,
                center = center,
                radius =
                    width / 2,
            ),
            radius = width / 2,
            center = center,
        )
    }
}

/**
 * 옆으로 끌면 세상이 손가락을 따라 흐르고 꾸기는 그쪽으로 걷는다. 세로로 먼저 움직이면 손을 떼
 * 당겨서 새로고침과 세로 스크롤이 그대로 동작한다. 화면 가장자리에서 시작한 끌기는 뒤로 가기 몸짓이라 무시한다.
 */
private fun Modifier.gardenDrag(
    enabled: Boolean,
    unit: Float,
    edge: Float,
    motion: GardenMotion,
): Modifier {
    if (!enabled) return this
    return pointerInput(unit, edge) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.position.x < edge || down.position.x > size.width - edge) return@awaitEachGesture
            var overSlop = 0f
            val start =
                awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                    change.consume()
                    overSlop = over
                } ?: return@awaitEachGesture
            motion.dragging = true
            try {
                motion.drag(overSlop / unit)
                horizontalDrag(start.id) { change ->
                    motion.drag(change.positionChange().x / unit)
                    change.consume()
                }
            } finally {
                motion.dragging = false
            }
        }
    }
}

/** 그리는 내용 전체에 빛 필터를 건다. 디자인 시스템 그림처럼 필터를 받지 않는 그림에 쓴다. */
private fun Modifier.gardenTint(filter: ColorFilter?): Modifier =
    if (filter == null) {
        this
    } else {
        drawWithContent {
            val paint = Paint().apply { colorFilter = filter }
            drawIntoCanvas { canvas ->
                canvas.saveLayer(Rect(Offset.Zero, size), paint)
                drawContent()
                canvas.restore()
            }
        }
    }

/**
 * 지금 그림을 해독해 두고 바꿔 끼운다. 새 그림을 해독하는 동안에는 걷기 그림을 그대로 보인다.
 * 해독이나 재생이 실패하면 정지 그림으로 떨어진다.
 */
@Composable
private fun GardenWalker(
    sprite: GardenSprite,
    playing: Boolean,
    animationsOff: Boolean,
    light: GardenLight,
    filter: ColorFilter?,
    walkerWidth: Dp,
    walkerHeight: Dp,
    mirrored: () -> Boolean,
) {
    val context = LocalContext.current
    val decoder = LocalGardenSpriteDecoder.current
    val supported = LocalGardenWalkSupported.current
    val animate = !animationsOff && supported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    val decoded = remember(context, decoder, animate) { mutableStateMapOf<GardenSprite, Drawable?>() }
    LaunchedEffect(decoded, sprite, animate) {
        if (animate && sprite !in decoded) {
            decoded[sprite] =
                try {
                    withContext(Dispatchers.IO) { decoder(context, sprite) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
        }
    }
    Box(Modifier.fillMaxSize().semantics { contentDescription = HomeTexts.WALKING_KKUGI }, contentAlignment = Alignment.Center) {
        val shownSprite = if (sprite in decoded) sprite else GardenSprite.Walk
        val animation = decoded[shownSprite]
        if (animate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animation is AnimatedImageDrawable) {
            AnimatedGardenWalker(animation, shownSprite, playing, light, walkerWidth, walkerHeight, mirrored, filter)
        } else {
            StillGardenWalker(filter, mirrored)
        }
    }
}

@Composable
private fun StillGardenWalker(
    filter: ColorFilter?,
    mirrored: () -> Boolean,
) {
    Image(
        painterResource(R.drawable.kkugi_garden_walk_loop_still),
        contentDescription = null,
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = if (mirrored()) -1f else 1f }
                .testTag("home-garden-still"),
        colorFilter = filter,
    )
}

@RequiresApi(Build.VERSION_CODES.P)
@Composable
private fun AnimatedGardenWalker(
    drawable: AnimatedImageDrawable,
    sprite: GardenSprite,
    playing: Boolean,
    light: GardenLight,
    walkerWidth: Dp,
    walkerHeight: Dp,
    mirrored: () -> Boolean,
    filter: ColorFilter?,
) {
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(drawable) {
        onDispose { runCatching { drawable.stop() } }
    }
    if (!failed) {
        AndroidView(
            factory = { context ->
                object : ImageView(context) {
                    override fun onDraw(canvas: AndroidCanvas) {
                        try {
                            super.onDraw(canvas)
                        } catch (_: Exception) {
                            failed = true
                        }
                    }
                }.apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            },
            modifier =
                Modifier
                    .offset(y = walkerHeight * sprite.offsetYRatio)
                    .requiredSize(walkerWidth * sprite.widthRatio, walkerHeight * sprite.heightRatio)
                    .graphicsLayer { scaleX = if (sprite.mirrors && mirrored()) -1f else 1f }
                    .testTag("home-garden-animation"),
            update = {
                try {
                    if (it.drawable !== drawable) {
                        (it.drawable as? AnimatedImageDrawable)?.stop()
                        it.setImageDrawable(drawable)
                    }
                    it.colorFilter = if (light.isNeutral) null else ColorMatrixColorFilter(light.matrix)
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    if (playing) drawable.start() else drawable.stop()
                } catch (_: Exception) {
                    failed = true
                }
            },
            onRelease = { view ->
                runCatching { drawable.stop() }
                view.setImageDrawable(null)
            },
        )
    } else {
        StillGardenWalker(filter, mirrored)
    }
}

/**
 * 한국 시각의 하루 중 분을 돌려준다. 시스템의 분 알림(`ACTION_TIME_TICK`)과 시각·시간대 변경, 화면 복귀 때 다시 읽는다.
 */
@Composable
private fun rememberGardenMinute(
    clock: Clock,
    resumed: Boolean,
): Int {
    val context = LocalContext.current
    var minute by remember(clock) { mutableIntStateOf(GardenDaylight.minuteOfDay(clock)) }
    LaunchedEffect(clock, resumed) {
        if (resumed) minute = GardenDaylight.minuteOfDay(clock)
    }
    DisposableEffect(context, clock) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context?,
                    intent: Intent?,
                ) {
                    minute = GardenDaylight.minuteOfDay(clock)
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return minute
}

/** 배율 변경도 관찰하여 장면이 열린 상태에서 움직임을 끌 수 있다. */
@Composable
private fun rememberAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver

    fun animationsOff() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var off by remember(resolver) { mutableStateOf(animationsOff()) }
    DisposableEffect(resolver) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    off = animationsOff()
                }
            }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        off = animationsOff()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return off
}

internal const val GARDEN_PATH_FRACTION = .8f

/** 뒤 층 그림 맨 윗줄과 같은 하늘색, 앞 층 그림 맨 아랫줄과 같은 풀색이다. 층 바깥을 이 색으로 채운다. */
private val GARDEN_SKY = Color(0xFFF5E8D7)
private val GARDEN_GROUND = Color(0xFFD0D07E)
private val SHADOW = Color(0x6B463C1E)
private val DRAG_EDGE = 24.dp
private const val SHADOW_WIDTH = 124f
private const val SHADOW_HEIGHT = 26f
private const val SHADOW_LIFT = 3f
private const val SHADOW_STEP_MS = 94f
private const val FEET_PADDING = .01f
private const val SLEEP_WIDTH = .95f
private const val SLEEP_ASPECT = 256f / 300f
private const val STAR_COUNT = 40
private const val STAR_SEED = 7
private const val STAR_PERIOD_S = 3f
