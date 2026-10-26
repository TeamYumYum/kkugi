package com.nyamnyam.feature.growth.ui.growthhome

import org.junit.Assert.assertEquals
import org.junit.Test

/** 플랜 S15P31E101-253 T1~T3. 꾸기를 움직일지 멈춘 그림으로 둘지 정하는 규칙(설계 결정 3). */
class KkugiPlaybackTest {
    @Test
    fun animatesOnApi28WithAnimationsOn() {
        assertEquals(KkugiPlayback.ANIMATED, kkugiPlayback(sdkInt = 28, animatorScale = 1f))
    }

    @Test
    fun stillBelowApi28() {
        // API 26·27은 OS가 움직이는 WebP를 재생하지 못한다
        assertEquals(KkugiPlayback.STILL, kkugiPlayback(sdkInt = 27, animatorScale = 1f))
    }

    @Test
    fun stillWhenAnimationsOff() {
        // 기기 설정에서 애니메이션을 끄면 배율이 0이다
        assertEquals(KkugiPlayback.STILL, kkugiPlayback(sdkInt = 34, animatorScale = 0f))
    }
}
