package com.nyamnyam.feature.workout.ui.routineeditor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** 플랜 S15P31E101-677 T5·T6. 루틴 편집 무게·시간 휠의 값 목록 */
class RoutineTargetWheelsTest {
    @Test
    fun weightWheelStopsAt500() {
        val values = weightWheelValues("")

        assertEquals(BigDecimal.ZERO, values.first())
        assertEquals(0, BigDecimal(500).compareTo(values.last()))
        assertEquals(201, values.size)
        assertEquals(0, BigDecimal("2.5").compareTo(values[1]))

        // 칸에 없는 값은 끼워 넣고, 이미 저장된 500kg 초과 값은 그 값 하나만 넘는다
        assertEquals(listOf(BigDecimal("61")), weightWheelValues("61") - values.toSet())
        assertEquals(listOf(BigDecimal("1000")), weightWheelValues("1000").filter { it > BigDecimal(500) })
        assertEquals(values, weightWheelValues("1000.01"))

        // 직접 입력은 500kg까지만 받는다
        assertEquals(0, BigDecimal("500").compareTo(parseWheelWeight("500")))
        assertNull(parseWheelWeight("500.5"))
        assertNull(parseWheelWeight("-1"))
        assertNull(parseWheelWeight("1.234"))
    }

    @Test
    fun durationSplitsMinutesAndSeconds() {
        assertEquals(10 to 0, splitDuration("600"))
        assertEquals(1 to 35, splitDuration("95"))
        assertEquals(0 to 0, splitDuration(""))
        assertEquals("10:00", clockText("600"))
        assertEquals("0:45", clockText("45"))
        assertNull(clockText(""))

        assertEquals((0..180).toList(), minuteWheelValues(10))
        assertEquals(listOf(200), minuteWheelValues(200).filter { it > 180 })
        assertEquals((0..55 step 5).toList(), secondWheelValues(30))
        assertEquals(true, 33 in secondWheelValues(33))
    }
}
