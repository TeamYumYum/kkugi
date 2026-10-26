package com.nyamnyam.feature.meal.ui.mealentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class MealEntryRulesTest {
    @Test
    fun defaultMealTypeMatchesKoreanTimeWindows() {
        val examples =
            mapOf(
                "05:59" to MealType.SNACK,
                "06:00" to MealType.BREAKFAST,
                "08:59" to MealType.BREAKFAST,
                "09:00" to MealType.SNACK,
                "11:00" to MealType.LUNCH,
                "13:59" to MealType.LUNCH,
                "14:00" to MealType.SNACK,
                "17:00" to MealType.DINNER,
                "18:59" to MealType.DINNER,
                "19:00" to MealType.SNACK,
            )
        examples.forEach { (time, expected) -> assertEquals(time, expected, defaultMealType(LocalTime.parse(time))) }
    }

    @Test
    fun gramsAcceptOnlyIntegersFromOneToFiveThousand() {
        assertNull(validGrams("0"))
        assertEquals(1, validGrams("1"))
        assertEquals(5000, validGrams("5000"))
        assertNull(validGrams("5001"))
        assertNull(validGrams("1.5"))
        assertNull(validGrams("abc"))
        assertNull(validGrams(""))
    }

    @Test
    fun nutritionIsRoundedPerItemAfterScaling() {
        val per100g = MealNutrition(BigDecimal("1.00"), BigDecimal("0.05"), BigDecimal("2.05"), BigDecimal("1.00"))
        val oneGram = per100g.forGrams(1)
        assertEquals(BigDecimal("0"), oneGram.kcal)
        val full = per100g.forGrams(100)
        assertEquals(BigDecimal("1"), full.kcal)
        assertEquals(BigDecimal("0.1"), full.carbohydrateG)
        assertEquals(BigDecimal("2.1"), full.proteinG)
        val oneFifty = per100g.forGrams(150)
        assertEquals(BigDecimal("2"), oneFifty.kcal)
        assertEquals(BigDecimal("0.1"), oneFifty.carbohydrateG)
    }

    @Test
    fun onlyTodayThroughNowIsValidInKorea() {
        val clock = Clock.fixed(Instant.parse("2026-10-26T03:34:00Z"), ZoneOffset.UTC)
        assertTrue(validMealDateTime(LocalDateTime.parse("2026-10-26T00:00:00"), clock))
        assertTrue(validMealDateTime(LocalDateTime.parse("2026-10-26T12:34:00"), clock))
        assertFalse(validMealDateTime(LocalDateTime.parse("2026-10-26T12:35:00"), clock))
        assertFalse(validMealDateTime(LocalDateTime.parse("2026-10-25T23:59:00"), clock))
        assertNull(parseMealTime("24:00"))
    }
}
