package com.nyamnyam.feature.meal.ui.mealentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** E05 "이대로 기록"이 추천 조합 전체를 한 경로 인자로 넘기고 그대로 되돌리는지 본다 */
class PrefilledMealEntryNavigationTest {
    private fun food(
        id: Long,
        name: String,
        grams: Int = 250,
    ) = PrefilledMealFood(id, name, grams, MealNutrition(BigDecimal("140.5"), BigDecimal("20"), BigDecimal("5.25"), BigDecimal("0")))

    @Test
    fun roundTripsSeveralFoodsWithKoreanAndSeparatorCharacters() {
        val foods =
            listOf(
                food(1, "연어 포케"),
                food(22, "닭가슴살, 샐러드; 소스/추가 100% + 드레싱", 120),
                food(333, "a,b;c%2C=&?#~", 5000),
            )
        val encoded = PrefilledMealEntryNavigation.encode(foods)

        assertEquals(foods, PrefilledMealEntryNavigation.decode(encoded))
        // 경로 한 칸에 들어가야 하므로 슬래시·퍼센트·물음표가 없다
        assertFalse(encoded.any { it in "/%?#&+=" })
        assertTrue(encoded.all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test
    fun singleFoodRoundTrips() {
        val foods = listOf(food(42, "김밥"))
        assertEquals(foods, PrefilledMealEntryNavigation.decode(PrefilledMealEntryNavigation.encode(foods)))
    }

    @Test
    fun routeFillsTheRoutePattern() {
        val foods = listOf(food(1, "김밥"), food(2, "국"))
        val route = PrefilledMealEntryNavigation.route(foods)
        assertEquals("last-meal-entry/{foods}", PrefilledMealEntryNavigation.ROUTE)
        assertTrue(route.startsWith("last-meal-entry/"))
        assertEquals(foods, PrefilledMealEntryNavigation.decode(route.removePrefix("last-meal-entry/")))
    }

    @Test
    fun rejectsEmptyListAndBrokenArgument() {
        assertThrows(IllegalArgumentException::class.java) { PrefilledMealEntryNavigation.encode(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { PrefilledMealEntryNavigation.decode("bm90LWEtZm9vZA") }
    }
}
