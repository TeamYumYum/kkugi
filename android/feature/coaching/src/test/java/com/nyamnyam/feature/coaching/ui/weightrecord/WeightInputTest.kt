package com.nyamnyam.feature.coaching.ui.weightrecord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

// 플랜 T1~T3. 범위는 입력값 그대로 비교하고(Q-COACH-15), 조절기는 20~300 안에서만 움직인다.
class WeightInputTest {
    @Test
    fun rejectsOutOfRange() {
        assertEquals(WeightParse.Error(WeightError.OUT_OF_RANGE), WeightInput.parse("19.99"))
        assertEquals(WeightParse.Error(WeightError.OUT_OF_RANGE), WeightInput.parse("300.01"))
        assertEquals(WeightParse.Error(WeightError.REQUIRED), WeightInput.parse(""))
        assertEquals(WeightParse.Error(WeightError.REQUIRED), WeightInput.parse("   "))
        assertEquals(WeightParse.Error(WeightError.INVALID_FORMAT), WeightInput.parse("."))
    }

    @Test
    fun acceptsRangeEdges() {
        assertEquals(WeightParse.Valid(BigDecimal("20")), WeightInput.parse("20"))
        assertEquals(WeightParse.Valid(BigDecimal("300")), WeightInput.parse("300"))
        assertEquals(WeightParse.Valid(BigDecimal("65.5")), WeightInput.parse("65.5"))
        assertEquals(WeightParse.Error(WeightError.TOO_MANY_DECIMALS), WeightInput.parse("65.555"))
    }

    @Test
    fun rejectsMoreThanOneDecimalWithoutRounding() {
        listOf("70.55", "70.50", "20.00", "299.99").forEach {
            assertEquals(WeightParse.Error(WeightError.TOO_MANY_DECIMALS), WeightInput.parse(it))
        }
        assertEquals(WeightParse.Valid(BigDecimal("70.5")), WeightInput.parse("70.5"))
        assertEquals(WeightParse.Valid(BigDecimal("300.0")), WeightInput.parse("300.0"))
        assertEquals("소수 첫째 자리까지 입력해 주세요", WeightRecordTexts.inputError(WeightError.TOO_MANY_DECIMALS))
    }

    /** 걸러진 이유를 하나씩 알린다(S15P31E101-741) */
    @Test
    fun limitErrorTellsWhatWasWrong() {
        assertEquals(WeightError.TOO_MANY_DIGITS, WeightInput.limitError("6505"))
        assertEquals(WeightError.TOO_MANY_DECIMALS, WeightInput.limitError("65.55"))
        assertEquals(WeightError.INVALID_FORMAT, WeightInput.limitError("65..5"))
        assertEquals(null, WeightInput.limitError("65.5"))
        assertEquals("300kg까지 적을 수 있어요", WeightRecordTexts.inputError(WeightError.TOO_MANY_DIGITS))
    }

    @Test
    fun filterKeepsDigitsAndOneDot() {
        assertEquals("65.5", WeightInput.filter("6a5.5"))
        // 정수 세 자리와 소수 첫째 자리를 넘는 글자는 치는 순간 버린다(S15P31E101-741)
        assertEquals("65.5", WeightInput.filter("65.5.5"))
        assertEquals("250.5", WeightInput.filter("250.5555"))
        assertEquals("123", WeightInput.filter("1234"))
    }

    @Test
    fun stepStaysInRange() {
        assertEquals(BigDecimal("20.0"), WeightInput.step(BigDecimal("20.0"), up = false))
        assertEquals(BigDecimal("300.0"), WeightInput.step(BigDecimal("300.0"), up = true))
        assertFalse(WeightInput.canDecrease(BigDecimal("20")))
        assertFalse(WeightInput.canIncrease(BigDecimal("300")))
        assertTrue(WeightInput.canDecrease(BigDecimal("20.1")))
    }

    @Test
    fun stepMovesByOneTenth() {
        assertEquals(BigDecimal("67.7"), WeightInput.step(BigDecimal("67.6"), up = true))
        assertEquals(BigDecimal("67.5"), WeightInput.step(BigDecimal("67.6"), up = false))
        // 직접 입력한 소수 셋째 자리 값에서 움직이면 첫째 자리로 맞춘다
        assertEquals(BigDecimal("65.7"), WeightInput.step(BigDecimal("65.555"), up = true))
    }

    @Test
    fun displayKeepsOneDecimal() {
        assertEquals("68.0", WeightInput.display(BigDecimal("68.00")))
        assertEquals("67.6", WeightInput.display(BigDecimal("67.60")))
        assertEquals("67.65", WeightInput.display(BigDecimal("67.65")))
    }
}
