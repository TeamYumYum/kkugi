package com.nyamnyam.feature.home.ui.home.garden

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInQuad
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * 정원 장면의 움직임 상태다. 프레임마다 바뀌는 값([back], [front], [seconds], [jump])은 Canvas와 graphicsLayer에서만
 * 읽어 장면 전체의 재구성을 피한다. [mode], [direction], [reacting]은 몇 초에 한 번 바뀌어 구성에서 읽는다.
 */
internal class GardenMotion(
    random: () -> Float,
) {
    private val stroll = GardenStroll(random)

    /** 뒤 층과 앞 층이 흐른 거리(시안 픽셀). 한 벌 길이로 감는다. */
    val back = mutableFloatStateOf(0f)
    val front = mutableFloatStateOf(0f)

    /** 그림자 흔들림과 별 반짝임에 쓰는 시각(초). 움직임이 멈추면 함께 멈춘다. */
    val seconds = mutableFloatStateOf(0f)
    val mode = mutableStateOf(StrollMode.Walk)
    val direction = mutableIntStateOf(1)
    val reacting = mutableStateOf(false)
    val jumping = mutableStateOf(false)
    val jump = Animatable(0f)
    var lastCheer = 0
    var dragging = false
    private var nowMs = 0L
    private var reaction: Job? = null

    fun frame(
        frameMs: Long,
        dtSeconds: Float,
        paused: Boolean,
    ) {
        nowMs = frameMs
        scroll(stroll.step(frameMs, dtSeconds, paused || dragging || reacting.value))
        seconds.floatValue = (frameMs % SECONDS_WRAP_MS) / 1_000f
        sync()
    }

    /** [fingerDx]는 시안 픽셀로 바꾼 손가락 이동이다. */
    fun drag(fingerDx: Float) {
        scroll(stroll.drag(nowMs, fingerDx))
        sync()
    }

    suspend fun hop() {
        if (jumping.value) return
        jumping.value = true
        try {
            jump.animateTo(-JUMP_HEIGHT, tween(JUMP_UP_MS, easing = EaseOutQuad))
            jump.animateTo(0f, tween(JUMP_DOWN_MS, easing = EaseInQuad))
        } finally {
            jumping.value = false
        }
    }

    /** 길게 누르면 충성하며 잠시 멈춘다. */
    fun react(scope: CoroutineScope) {
        reaction?.cancel()
        reaction =
            scope.launch {
                reacting.value = true
                delay(REACT_MS)
                reacting.value = false
            }
    }

    private fun scroll(distance: Float) {
        if (distance == 0f) return
        back.floatValue = wrap(back.floatValue + distance * GardenGeometry.BACK_PARALLAX, GardenGeometry.BACK_PERIOD)
        front.floatValue = wrap(front.floatValue + distance * GardenGeometry.FRONT_PARALLAX, GardenGeometry.FRONT_PERIOD)
    }

    private fun sync() {
        mode.value = stroll.mode
        direction.intValue = stroll.direction
    }

    companion object {
        const val JUMP_HEIGHT = 24f
        const val JUMP_UP_MS = 180
        const val JUMP_DOWN_MS = 240

        // 충성 그림 16프레임을 프레임당 65ms로 한 번 재생한다.
        const val REACT_MS = 1_040L
        private const val SECONDS_WRAP_MS = 3_000_000L

        fun wrap(
            value: Float,
            period: Float,
        ): Float = ((value % period) + period) % period
    }
}

/**
 * @param moving 프레임을 돌릴지. 오프라인, 화면이 멈춤, 기기 애니메이션 꺼짐이면 false다
 * @param sleeping 잠든 동안은 세상이 멈춘다. 밤의 별은 [moving]이면 계속 반짝인다
 */
@Composable
internal fun rememberGardenMotion(
    moving: Boolean,
    sleeping: Boolean,
    cheer: Int,
    random: () -> Float = { Random.nextFloat() },
): GardenMotion {
    val motion = remember { GardenMotion(random) }
    val asleep by rememberUpdatedState(sleeping)
    LaunchedEffect(moving) {
        var previousFrame: Long? = null
        while (moving) {
            withInfiniteAnimationFrameNanos { frame ->
                val dt = previousFrame?.let { (frame - it) / 1_000_000_000f } ?: 0f
                previousFrame = frame
                motion.frame(frame / 1_000_000, dt, paused = asleep)
            }
        }
    }
    LaunchedEffect(cheer, sleeping, moving) {
        val changed = cheer != motion.lastCheer
        motion.lastCheer = cheer
        motion.jump.snapTo(0f)
        if (changed && cheer > 0 && !sleeping && moving) motion.hop()
    }
    return motion
}
