package com.nyamnyam.feature.meal.ui.mealdetail

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/** 식사 화면 공통 표기 규칙(시각, 날짜, 식사 이름, 칼로리, 양) */
class MealDisplayFormatTest {
    @Test
    fun clockIsTwelveHour() {
        assertEquals("오전 8:10", formatClock(LocalTime.of(8, 10)))
        assertEquals("오후 12:31", formatClock(LocalTime.of(12, 31)))
        assertEquals("오후 6:42", formatClock(LocalTime.of(18, 42)))
        assertEquals("오전 12:05", formatClock(LocalTime.of(0, 5)))
    }

    @Test
    fun dayIsTodayOrMonthDay() {
        val today = LocalDate.of(2026, 10, 27)
        assertEquals("오늘", formatDay(today, today))
        assertEquals("10월 25일", formatDay(LocalDate.of(2026, 10, 25), today))
    }

    @Test
    fun mealNameAndType() {
        assertEquals("제육덮밥", mealName(listOf("제육덮밥")))
        assertEquals("제육덮밥 외 2개", mealName(listOf("제육덮밥", "계란국", "김치")))
        assertEquals("저녁", mealTypeLabel("DINNER"))
    }

    @Test
    fun numbers() {
        assertEquals("1,240", formatKcal(BigDecimal("1240.4")))
        assertEquals("148", formatGrams(BigDecimal("148.00")))
        assertEquals("84.5", formatGrams(BigDecimal("84.5")))
    }

    /** 양은 인분 없이 그램만 쓴다(Q-MEAL-03) */
    @Test
    fun amountIsGramsOnly() {
        assertEquals("400g", amountLabel(400))
        assertEquals("88g", amountLabel(88))
    }
}
