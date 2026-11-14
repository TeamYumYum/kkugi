package com.nyamnyam.feature.home.ui.home.garden

import kotlin.math.abs
import kotlin.math.min

internal enum class StrollMode { Walk, Idle }

/**
 * 꾸기가 걷다가 멈추고 가끔 돌아서는 일정이다. 시안(`kit/home-e.js`의 `tick()`)을 옮겼다.
 *
 * 꾸기는 화면 가운데에서 제자리걸음하고 세상이 흐른다. 거리는 시안 기준 화면(폭 360)의 픽셀 단위다.
 * 시각과 난수는 밖에서 넣어 시험에서 정해진 값으로 돌린다.
 *
 * @param random 0 이상 1 미만의 값을 돌려준다
 */
internal class GardenStroll(
    private val random: () -> Float,
) {
    var mode: StrollMode = StrollMode.Walk
        private set

    /** 1이면 오른쪽, -1이면 왼쪽을 보고 걷는다. */
    var direction: Int = 1
        private set

    private var until = UNSET

    /**
     * 한 프레임을 진행한다. [paused]이면 일정을 진행하지 않는다(반응 중, 끄는 중, 잠든 동안).
     *
     * @return 이번 프레임에 세상이 흐른 거리(길 층 기준). 오른쪽으로 걸으면 양수다
     */
    fun step(
        nowMs: Long,
        dtSeconds: Float,
        paused: Boolean,
    ): Float {
        if (until == UNSET) until = nowMs + FIRST_WALK_MS
        if (paused) return 0f
        if (nowMs > until) {
            if (mode == StrollMode.Walk) {
                mode = StrollMode.Idle
                until = nowMs + IDLE_MIN_MS + (random() * IDLE_SPAN_MS).toLong()
            } else {
                if (random() < TURN_CHANCE) direction = -direction
                mode = StrollMode.Walk
                until = nowMs + WALK_MIN_MS + (random() * WALK_SPAN_MS).toLong()
            }
        }
        return if (mode == StrollMode.Walk) direction * SPEED * min(dtSeconds, MAX_DT) else 0f
    }

    /**
     * 손가락을 [fingerDx]만큼 옆으로 끌었다. 꾸기는 끄는 쪽으로 걷고 세상은 손가락을 따라 흐른다.
     *
     * @return 세상이 흐른 거리([step]과 같은 부호 규칙)
     */
    fun drag(
        nowMs: Long,
        fingerDx: Float,
    ): Float {
        if (abs(fingerDx) <= DRAG_DEAD_ZONE) return 0f
        direction = if (fingerDx < 0) 1 else -1
        mode = StrollMode.Walk
        until = nowMs + DRAG_WALK_MS
        return -fingerDx
    }

    companion object {
        /** 길 층이 흐르는 속도(px/초). 걷기 한 주기(0.59초)에 두 걸음이 길과 맞는다. */
        const val SPEED = 62f
        const val FIRST_WALK_MS = 9_000L
        const val WALK_MIN_MS = 7_000L
        const val WALK_SPAN_MS = 6_000L
        const val IDLE_MIN_MS = 2_200L
        const val IDLE_SPAN_MS = 2_200L
        const val TURN_CHANCE = .3f
        const val DRAG_WALK_MS = 2_500L
        private const val DRAG_DEAD_ZONE = .5f
        private const val MAX_DT = .05f
        private const val UNSET = Long.MIN_VALUE
    }
}
