package com.nyamnyam.feature.workout.ui.exercisestats

import org.junit.Assert.assertEquals
import org.junit.Test

/** 그래프 눈금(화면 설계 2 W54·W55의 75·80·85kg, 1,000·2,000·3,000) */
class ExerciseChartScaleTest {
    @Test
    fun lineScaleMatchesMockup() {
        val (ticks, low, high) = lineScale(listOf(75.0, 77.5, 80.0, 82.5))
        assertEquals(listOf(75.0, 80.0, 85.0), ticks)
        assertEquals(72.5, low, 0.0)
        assertEquals(85.0, high, 0.0)
    }

    @Test
    fun lineScaleWidensSingleValue() {
        val (ticks, low, high) = lineScale(listOf(80.0))
        assertEquals(listOf(79.0, 80.0, 81.0), ticks)
        assertEquals(78.5, low, 0.0)
        assertEquals(81.0, high, 0.0)
    }

    @Test
    fun barScaleMatchesMockup() {
        val (ticks, high) = barScale(3260.0)
        assertEquals(listOf(1000.0, 2000.0, 3000.0), ticks)
        assertEquals(3500.0, high, 0.0)
    }
}
