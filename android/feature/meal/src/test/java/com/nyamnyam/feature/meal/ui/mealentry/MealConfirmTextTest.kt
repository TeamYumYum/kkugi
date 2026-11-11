package com.nyamnyam.feature.meal.ui.mealentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalTime

/** M3 문구 규칙: 받침에 따른 조사, 제목, 인분 표기, 시각, 영양·목표 문장 */
class MealConfirmTextTest {
    /** 리뷰 F6: 홀수 기준 중량은 ½·1½인분 g을 반올림하고, 그 g을 다시 같은 인분으로 읽는다 */
    @Test
    fun oddBaseGramsRoundAndReadBackAsSamePortion() {
        assertEquals(88, MealPortion.HALF.grams(175))
        assertEquals(263, MealPortion.ONE_AND_HALF.grams(175))
        assertEquals(MealPortion.HALF, portionOf(88, 175))
        assertEquals("½인분 · 88g", foodAmountText(88, 175))
        assertNull(portionOf(87, 175))
    }

    /** 리뷰 F6: ±10g은 1~5000g 안에서 멈춘다 */
    @Test
    fun gramStepStopsAtBounds() {
        assertEquals(410, stepGrams(400, 10))
        assertEquals(1, stepGrams(5, -10))
        assertEquals(1, stepGrams(1, -10))
        assertEquals(5000, stepGrams(4995, 10))
        assertEquals(5000, stepGrams(5000, 10))
    }

    /** 리뷰 F3: 숫자 키보드로도 시각을 칠 수 있게 `:`를 넣는다 */
    @Test
    fun timeInputInsertsColonFromDigits() {
        assertEquals("19:30", formatTimeInput("1930"))
        assertEquals("19:30", formatTimeInput("19:30"))
        assertEquals("19:3", formatTimeInput("193"))
        assertEquals("19", formatTimeInput("19"))
        assertEquals("19:30", formatTimeInput("19305"))
        assertEquals("", formatTimeInput(":"))
    }

    @Test
    fun finalConsonantDecidesParticle() {
        assertTrue(hasFinalConsonant("공깃밥"))
        assertFalse(hasFinalConsonant("김치찌개"))
        assertFalse("한글이 아니면 받침이 없는 것으로 본다", hasFinalConsonant("BLT"))
        assertFalse(hasFinalConsonant(""))
        assertEquals("공깃밥이", withParticle("공깃밥", "이", "가"))
        assertEquals("김치찌개와", withParticle("김치찌개", "과", "와"))
    }

    @Test
    fun titleFollowsFoodCount() {
        assertNull(mealConfirmTitle(emptyList()))
        assertEquals("김치찌개가 맞나요?", mealConfirmTitle(listOf("김치찌개")))
        assertEquals("공깃밥이 맞나요?", mealConfirmTitle(listOf("공깃밥")))
        assertEquals("김치찌개와 공깃밥이 맞나요?", mealConfirmTitle(listOf("김치찌개", "공깃밥")))
        assertEquals("공깃밥과 김치찌개가 맞나요?", mealConfirmTitle(listOf("공깃밥", "김치찌개")))
        assertEquals("김치찌개 외 2개가 맞나요?", mealConfirmTitle(listOf("김치찌개", "공깃밥", "김")))
    }

    @Test
    fun portionOnlyForExactMultiplesOfBaseGrams() {
        assertEquals("½인분 · 200g", foodAmountText(200, 400))
        assertEquals("1인분 · 400g", foodAmountText(400, 400))
        assertEquals("1½인분 · 600g", foodAmountText(600, 400))
        assertEquals("2인분 · 800g", foodAmountText(800, 400))
        assertEquals("410g", foodAmountText(410, 400))
        assertEquals("기준 중량이 없으면 g만 쓴다", "400g", foodAmountText(400, null))
        assertNull(foodAmountText(null, 400))
        assertEquals(MealPortion.ONE_AND_HALF, portionOf(315, 210))
        assertEquals(105, MealPortion.HALF.grams(210))
    }

    @Test
    fun clockUsesTwelveHourKoreanFormat() {
        assertEquals("오전 8:10", formatClock(LocalTime.of(8, 10)))
        assertEquals("오후 6:42", formatClock(LocalTime.of(18, 42)))
        assertEquals("오후 12:31", formatClock(LocalTime.of(12, 31)))
        assertEquals("오전 12:05", formatClock(LocalTime.of(0, 5)))
        assertEquals("저녁 · 오후 6:42", mealTimeChipText(MealType.DINNER, "18:42"))
    }

    @Test
    fun nutritionSentenceAddsGoalWhenKnown() {
        val total = MealNutrition(BigDecimal("610"), BigDecimal("78.4"), BigDecimal("27.0"), BigDecimal("19.6"))
        assertEquals(
            "탄수화물 78g · 단백질 27g · 지방 20g. 저장하면 오늘 목표 1,850kcal를 채워요.",
            mealNutritionSentence(total, BigDecimal("1240"), BigDecimal("1850")),
        )
        assertEquals(
            "탄수화물 78g · 단백질 27g · 지방 20g. 저장하면 오늘 목표까지 240kcal 남아요.",
            mealNutritionSentence(total, BigDecimal("1000"), BigDecimal("1850")),
        )
        assertEquals("목표를 못 읽으면 영양 문장만", "탄수화물 78g · 단백질 27g · 지방 20g.", mealNutritionSentence(total, BigDecimal("1000"), null))
        assertEquals("1,240kcal", formatKcal(BigDecimal("1240")))
    }
}
