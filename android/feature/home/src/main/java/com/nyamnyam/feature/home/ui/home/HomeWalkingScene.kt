package com.nyamnyam.feature.home.ui.home

import android.content.Context
import android.database.ContentObserver
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.feature.home.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt
import android.graphics.Canvas as AndroidCanvas

/**
 * 정원 배경과 걷는 꾸기로 장면 전체를 채운다(S15P31E101-600).
 * 애니메이션 자원을 바꿀 때는 이 파일 안만 고친다. 위쪽에는 기존 홈 글자가 겹쳐 놓인다.
 *
 * @param walking 오프라인이면 false다. 기기 애니메이션 배율이 0이어도 멈춘다
 * @param sleeping 기존 잠든 꾸기를 보일지
 * @param cheer 같은 날 섭취가 늘어난 횟수. 바뀔 때마다 꾸기가 한 번 뛴다
 */
@Composable
internal fun HomeWalkingScene(
    walking: Boolean,
    sleeping: Boolean,
    cheer: Int,
    modifier: Modifier = Modifier,
) {
    val animationsOff = rememberAnimationsOff()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val moving = walking && !animationsOff && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val motion = rememberGardenMotion(moving, sleeping, cheer)
    val garden = ImageBitmap.imageResource(R.drawable.kkugi_garden_bg)
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        // 배경 원본의 길 중심에 맞춰 화면 높이가 달라도 발과 그림자가 길 위에 놓이게 한다.
        val walkerBottom = maxHeight * GARDEN_HEIGHT * (1f - GARDEN_PATH_CENTER)
        Canvas(Modifier.fillMaxSize()) {
            val height = ceil(size.height * GARDEN_HEIGHT).toInt()
            // 한 벌이 장면보다 좁지 않게 해 두 벌만으로도 빈틈을 막는다.
            val width = maxOf(ceil(height * garden.width.toFloat() / garden.height).toInt(), ceil(size.width).toInt())
            val left = -(motion.phase.value * width).roundToInt()
            val top = size.height.roundToInt() - height
            clipRect {
                repeat(2) { tile ->
                    drawImage(garden, dstOffset = IntOffset(left + tile * width, top), dstSize = IntSize(width, height))
                }
            }
            drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = .78f), .65f to Color.Transparent))
        }
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = walkerBottom).size(WALKER_SIZE),
        ) {
            Canvas(Modifier.align(Alignment.BottomCenter).offset(y = 3.dp).size(WALKER_SIZE, 10.dp)) {
                val width = size.width * SHADOW_WIDTH
                drawOval(SHADOW, Offset((size.width - width) / 2, 0f), Size(width, size.height))
            }
            val character =
                Modifier.fillMaxSize().graphicsLayer {
                    translationY =
                        motion.jump.value.dp
                            .toPx()
                }
            if (sleeping) {
                GCharacter(pose = "sleep", contentDescription = HomeTexts.SLEEPING_KKUGI, modifier = character)
            } else {
                GardenWalker(moving, animationsOff, character)
            }
        }
    }
}

/** 프레임 값은 Canvas와 graphicsLayer에서만 읽어 장면 전체의 재구성을 피한다. */
internal class GardenMotion {
    val phase = mutableFloatStateOf(0f)
    val jump = Animatable(0f)
    var lastCheer = 0
}

@Composable
internal fun rememberGardenMotion(
    moving: Boolean,
    sleeping: Boolean,
    cheer: Int,
): GardenMotion {
    val motion = remember { GardenMotion() }
    LaunchedEffect(moving) {
        var previousFrame: Long? = null
        while (moving) {
            withInfiniteAnimationFrameNanos { frame ->
                previousFrame?.let { previous ->
                    motion.phase.floatValue = (motion.phase.floatValue + (frame - previous) / (GARDEN_MS * 1_000_000f)) % 1f
                }
                previousFrame = frame
            }
        }
    }
    LaunchedEffect(cheer, sleeping, moving) {
        val changed = cheer != motion.lastCheer
        motion.lastCheer = cheer
        motion.jump.snapTo(0f)
        if (changed && cheer > 0 && !sleeping && moving) {
            motion.jump.animateTo(-24f, tween(JUMP_UP_MS))
            motion.jump.animateTo(0f, tween(JUMP_DOWN_MS))
        }
    }
    return motion
}

/** 테스트에서는 해독 실패를 주입한다. 실제 해독은 IO 스레드에서만 실행한다. */
internal val LocalGardenWalkDecoder =
    staticCompositionLocalOf<(Context) -> Drawable?> {
        { context ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeGardenWalk(context) else null
        }
    }

internal val LocalGardenWalkSupported =
    staticCompositionLocalOf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P }

@RequiresApi(Build.VERSION_CODES.P)
private fun decodeGardenWalk(context: Context): AnimatedImageDrawable? =
    ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, R.raw.kkugi_garden_walk_loop)) as? AnimatedImageDrawable

@Composable
private fun GardenWalker(
    moving: Boolean,
    animationsOff: Boolean,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val decoder = LocalGardenWalkDecoder.current
    val supported = LocalGardenWalkSupported.current
    val drawable by produceState<Drawable?>(null, context, decoder, animationsOff, supported) {
        value = null
        if (!animationsOff && supported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            value =
                try {
                    withContext(Dispatchers.IO) { decoder(context) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
        }
    }
    Box(modifier.semantics { contentDescription = HomeTexts.WALKING_KKUGI }) {
        val animation = drawable
        if (!animationsOff && supported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animation is AnimatedImageDrawable) {
            AnimatedGardenWalker(animation, moving)
        } else {
            StillGardenWalker()
        }
    }
}

@Composable
private fun StillGardenWalker() {
    Image(
        painterResource(R.drawable.kkugi_garden_walk_loop_still),
        contentDescription = null,
        modifier = Modifier.fillMaxSize().testTag("home-garden-still"),
    )
}

@RequiresApi(Build.VERSION_CODES.P)
@Composable
private fun AnimatedGardenWalker(
    drawable: AnimatedImageDrawable,
    moving: Boolean,
) {
    var failed by remember(drawable) { mutableStateOf(false) }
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
                    setImageDrawable(drawable)
                }
            },
            modifier = Modifier.fillMaxSize().testTag("home-garden-animation"),
            update = {
                try {
                    if (it.drawable !== drawable) it.setImageDrawable(drawable)
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    if (moving) drawable.start() else drawable.stop()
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
        StillGardenWalker()
    }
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

private val WALKER_SIZE = 140.dp
private val SHADOW = Color(0x211F2328)
private const val SHADOW_WIDTH = .51f
private const val GARDEN_HEIGHT = 1.4f
private const val GARDEN_PATH_CENTER = .8f
private const val GARDEN_MS = 20_000
private const val JUMP_UP_MS = 180
private const val JUMP_DOWN_MS = 240
