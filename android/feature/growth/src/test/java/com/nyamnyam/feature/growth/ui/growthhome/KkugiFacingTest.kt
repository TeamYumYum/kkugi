package com.nyamnyam.feature.growth.ui.growthhome

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 걷는 방향에 맞춘 좌우 반전(S15P31E101-539).
 *
 * 꾸기 그림은 오른쪽을 보고 걷는다. 왼쪽으로 갈 때 뒤집지 않으면 뒷걸음질로 보인다.
 */
class KkugiFacingTest {
    @Test
    fun walkingRightKeepsFacing() {
        assertEquals(1f, facingScaleX(from = 0, to = 3), 0f)
    }

    @Test
    fun walkingLeftFlipsFacing() {
        assertEquals(-1f, facingScaleX(from = 3, to = 0), 0f)
    }

    @Test
    fun standingStillKeepsFacing() {
        assertEquals(1f, facingScaleX(from = 2, to = 2), 0f)
    }
}
