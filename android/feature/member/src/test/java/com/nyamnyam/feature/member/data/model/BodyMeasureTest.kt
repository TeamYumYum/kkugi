package com.nyamnyam.feature.member.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

/** 키와 몸무게 규칙. 예시는 모델 문서 1.1과 같다. */
class BodyMeasureTest {
    @Test
    fun heightRangeAndRounding() {
        assertEquals(InputCheck.Invalid(MeasureError.OUT_OF_RANGE), HeightCm.check("99.9"))
        assertEquals(InputCheck.Valid(BigDecimal("175.56")), HeightCm.check("175.555"))
        assertEquals(InputCheck.Invalid(MeasureError.OUT_OF_RANGE), HeightCm.check("251"))
    }

    @Test
    fun weightComparesRangeBeforeRounding() {
        assertEquals(InputCheck.Invalid(MeasureError.OUT_OF_RANGE), WeightKg.check("19.995"))
        assertEquals(InputCheck.Valid(BigDecimal("65.50")), WeightKg.check("65.5"))
        assertEquals(InputCheck.Invalid(MeasureError.OUT_OF_RANGE), WeightKg.check("350"))
    }

    @Test
    fun blankAndMalformedInput() {
        assertEquals(InputCheck.Invalid(MeasureError.REQUIRED), HeightCm.check(""))
        assertEquals(InputCheck.Invalid(MeasureError.INVALID_FORMAT), WeightKg.check("."))
    }
}
