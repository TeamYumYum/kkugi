package com.nyamnyam.feature.workout.ui.routineeditor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** 플랜 S15P31E101-677 T5·T6. 루틴 편집 무게·시간 휠의 값 목록 */
class RoutineTargetWheelsTest {
    @Test
    fun weightWheelStopsAt1000() {
        val values = weightWheelValues("")

        assertEquals(BigDecimal.ZERO, values.first())
        assertEquals(0, BigDecimal(1000).compareTo(values.last()))
        assertEquals(401, values.size)
        assertEquals(0, BigDecimal("2.5").compareTo(values[1]))

        // 간격 밖의 유효값은 끼워 넣고, 상한을 넘는 값은 제외한다
        assertEquals(listOf(BigDecimal("61")), weightWheelValues("61") - values.toSet())
        assertEquals(values, weightWheelValues("1000"))
        assertEquals(values, weightWheelValues("1000.01"))

        // 직접 입력도 1,000kg까지 받는다
        assertEquals(0, BigDecimal("500").compareTo(parseWheelWeight("500")))
        assertEquals(0, BigDecimal("500.5").compareTo(parseWheelWeight("500.5")))
        assertEquals(0, BigDecimal("999.99").compareTo(parseWheelWeight("999.99")))
        assertEquals(0, BigDecimal("1000").compareTo(parseWheelWeight("1000")))
        assertNull(parseWheelWeight("1000.01"))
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
