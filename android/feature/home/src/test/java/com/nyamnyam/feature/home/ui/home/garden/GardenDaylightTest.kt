package com.nyamnyam.feature.home.ui.home.garden

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class GardenDaylightTest {
    @Test
    fun daytimeLeavesColoursUntouched() {
        listOf(7 * 60, 12 * 60, 16 * 60).forEach { minute ->
            val light = GardenDaylight.sample(minute)
            assertTrue("$minute", light.isNeutral)
            assertArrayEquals(IDENTITY, light.matrix, 1e-6f)
            assertEquals(0f, light.stars, 0f)
        }
    }

    @Test
    fun nightMatrixMatchesMockupFormula() {
        val light = GardenDaylight.sample(23 * 60)
        assertFalse(light.isNeutral)
        assertEquals(1f, light.stars, 0f)
        assertEquals(.85f, light.skyAlpha, 1e-6f)
        // 시안 matrix(.6, .45, .55, .66, 1): 행 r, 열 j = .45 × .6 × 휘도[j] × 빛[r] + (r == j ? .55 × .6 : 0)
        val expected =
            rows(
                listOf(.37455f, .087615f, .016335f, 0f, 0f),
                listOf(.05346f, .435138f, .019602f, 0f, 0f),
                listOf(.081f, .1593f, .3597f, 0f, 0f),
                listOf(0f, 0f, 0f, 1f, 0f),
            )
        assertArrayEquals(expected, light.matrix, 1e-5f)
    }

    @Test
    fun interpolatesBetweenKeysAndPicksNearerSky() {
        // 16:00(낮)과 17:40(노을) 사이 한가운데
        val light = GardenDaylight.sample(16 * 60 + 50)
        assertArrayEquals(floatArrayOf(1.01f, .07f, 1f, .93f, .84f), light.tint, 1e-5f)
        assertEquals(.4f, light.skyAlpha, 1e-5f)
        assertEquals(0xFFF6C8A4, light.sky.first().second)
        val earlier = GardenDaylight.sample(16 * 60 + 49)
        assertEquals(0xFFBFDDF3, earlier.sky.first().second)
    }

    @Test
    fun eveningBringsStarsBeforeSleep() {
        val dusk = GardenDaylight.sample(21 * 60 + 40)
        assertTrue(dusk.stars > .6f && dusk.stars < 1f)
        assertEquals(1f, GardenDaylight.sample(GardenDaylight.SLEEP_MINUTE).stars, 0f)
    }

    @Test
    fun sleepsFromTenAtNightUntilSixInTheMorning() {
        assertFalse(GardenDaylight.isSleepTime(22 * 60 - 1))
        assertTrue(GardenDaylight.isSleepTime(22 * 60))
        assertTrue(GardenDaylight.isSleepTime(0))
        assertTrue(GardenDaylight.isSleepTime(6 * 60 - 1))
        assertFalse(GardenDaylight.isSleepTime(6 * 60))
    }

    @Test
    fun readsKoreanLocalTime() {
        val clock = Clock.fixed(Instant.parse("2026-11-14T13:30:00Z"), ZoneOffset.UTC)
        assertEquals(22 * 60 + 30, GardenDaylight.minuteOfDay(clock))
    }

    private companion object {
        val IDENTITY =
            rows(
                listOf(1f, 0f, 0f, 0f, 0f),
                listOf(0f, 1f, 0f, 0f, 0f),
                listOf(0f, 0f, 1f, 0f, 0f),
                listOf(0f, 0f, 0f, 1f, 0f),
            )

        fun rows(vararg rows: List<Float>): FloatArray = rows.flatMap { it }.toFloatArray()
    }
}
