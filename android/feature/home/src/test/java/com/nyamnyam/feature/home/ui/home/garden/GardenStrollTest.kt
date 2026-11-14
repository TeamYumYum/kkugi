package com.nyamnyam.feature.home.ui.home.garden

import org.junit.Assert.assertEquals
import org.junit.Test

class GardenStrollTest {
    @Test
    fun walksRightForNineSecondsFirst() {
        val stroll = GardenStroll { .5f }
        assertEquals(0f, stroll.step(1_000, 0f, paused = false), 0f)
        assertEquals(GardenStroll.SPEED * .02f, stroll.step(1_020, .02f, paused = false), 1e-4f)
        stroll.step(10_000, .02f, paused = false)
        assertEquals(StrollMode.Walk, stroll.mode)
        assertEquals(1, stroll.direction)
        stroll.step(10_001, .02f, paused = false)
        assertEquals(StrollMode.Idle, stroll.mode)
    }

    @Test
    fun idleDoesNotMoveAndLastsBetweenTwoAndFourSeconds() {
        val stroll = GardenStroll { 1f }
        stroll.step(0, 0f, paused = false)
        stroll.step(9_001, .02f, paused = false)
        assertEquals(StrollMode.Idle, stroll.mode)
        assertEquals(0f, stroll.step(9_100, .02f, paused = false), 0f)
        // random()=1이면 2.2초 + 2.2초
        stroll.step(9_001 + 4_400, .02f, paused = false)
        assertEquals(StrollMode.Idle, stroll.mode)
        stroll.step(9_001 + 4_401, .02f, paused = false)
        assertEquals(StrollMode.Walk, stroll.mode)
    }

    @Test
    fun turnsAroundWithThirtyPercentChanceAfterResting() {
        val values = ArrayDeque(listOf(0f, .29f, 0f))
        val stroll = GardenStroll { values.removeFirst() }
        stroll.step(0, 0f, paused = false)
        stroll.step(9_001, .02f, paused = false) // 쉬기 2.2초(random 0)
        val moved = stroll.step(11_202, .02f, paused = false) // 0.29 < 0.3이면 돌아선다
        assertEquals(StrollMode.Walk, stroll.mode)
        assertEquals(-1, stroll.direction)
        assertEquals(-GardenStroll.SPEED * .02f, moved, 1e-4f)
    }

    @Test
    fun keepsDirectionAtThirtyPercentOrMore() {
        val values = ArrayDeque(listOf(0f, .3f, 0f))
        val stroll = GardenStroll { values.removeFirst() }
        stroll.step(0, 0f, paused = false)
        stroll.step(9_001, .02f, paused = false)
        stroll.step(11_202, .02f, paused = false)
        assertEquals(1, stroll.direction)
    }

    @Test
    fun walkLastsSevenToThirteenSeconds() {
        val values = ArrayDeque(listOf(0f, .9f, 1f))
        val stroll = GardenStroll { values.removeFirst() }
        stroll.step(0, 0f, paused = false)
        stroll.step(9_001, .02f, paused = false)
        stroll.step(11_202, .02f, paused = false) // 걷기 7초 + 6초
        stroll.step(11_202 + 13_000, .02f, paused = false)
        assertEquals(StrollMode.Walk, stroll.mode)
    }

    @Test
    fun pausedNeitherMovesNorAdvancesSchedule() {
        val stroll = GardenStroll { .5f }
        stroll.step(0, 0f, paused = false)
        assertEquals(0f, stroll.step(20_000, .02f, paused = true), 0f)
        assertEquals(StrollMode.Walk, stroll.mode)
    }

    @Test
    fun longFrameGapIsClamped() {
        val stroll = GardenStroll { .5f }
        stroll.step(0, 0f, paused = false)
        assertEquals(GardenStroll.SPEED * .05f, stroll.step(100, 2f, paused = false), 1e-4f)
    }

    @Test
    fun dragWalksTowardFingerAndWorldFollowsIt() {
        val stroll = GardenStroll { .5f }
        stroll.step(0, 0f, paused = false)
        stroll.step(9_001, .02f, paused = false)
        assertEquals(StrollMode.Idle, stroll.mode)
        // 손가락을 오른쪽으로 끌면 세상이 손가락을 따라 오른쪽으로 흐르고 꾸기는 왼쪽을 보고 걷는다
        assertEquals(-10f, stroll.drag(9_100, 10f), 0f)
        assertEquals(-1, stroll.direction)
        assertEquals(StrollMode.Walk, stroll.mode)
        assertEquals(8f, stroll.drag(9_120, -8f), 0f)
        assertEquals(1, stroll.direction)
        // 끌기를 멈추고 2.5초가 지나야 다시 쉰다
        stroll.step(9_120 + 2_500, .02f, paused = false)
        assertEquals(StrollMode.Walk, stroll.mode)
        stroll.step(9_120 + 2_501, .02f, paused = false)
        assertEquals(StrollMode.Idle, stroll.mode)
    }

    @Test
    fun tinyDragIsIgnored() {
        val stroll = GardenStroll { .5f }
        assertEquals(0f, stroll.drag(0, .4f), 0f)
        assertEquals(1, stroll.direction)
    }

    @Test
    fun wrapKeepsOffsetsInsideOnePeriod() {
        assertEquals(10f, GardenMotion.wrap(110f, 100f), 1e-4f)
        assertEquals(90f, GardenMotion.wrap(-10f, 100f), 1e-4f)
    }
}
