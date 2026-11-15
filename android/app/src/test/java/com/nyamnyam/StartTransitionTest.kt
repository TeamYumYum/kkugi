package com.nyamnyam

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 시작 경로에서 나갈 때만 전환을 건너뛴다. 건너뛰지 않으면 하단 탭만 보이는 빈 구간이 생긴다(S15P31E101-706). */
class StartTransitionTest {
    @Test
    fun leavingStartSkipsTheFade() {
        assertTrue(StartTransition.skips("start"))
    }

    @Test
    fun otherRoutesKeepTheFade() {
        assertFalse(StartTransition.skips("home"))
        assertFalse(StartTransition.skips("login"))
        assertFalse(StartTransition.skips(null))
    }

    @Test
    fun leavingStartUsesNoTransitionAtAll() {
        assertTrue(StartTransition.enter("start") == EnterTransition.None)
        assertTrue(StartTransition.exit("start") == ExitTransition.None)
    }

    @Test
    fun otherRoutesGetARealFade() {
        assertNotEquals(EnterTransition.None, StartTransition.enter("home"))
        assertNotEquals(ExitTransition.None, StartTransition.exit("home"))
    }
}
