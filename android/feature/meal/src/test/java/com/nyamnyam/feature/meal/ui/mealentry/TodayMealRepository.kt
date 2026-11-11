package com.nyamnyam.feature.meal.ui.mealentry

import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.Nutrition
import java.math.BigDecimal
import java.time.LocalDate

/** 오늘 먹은 칼로리와 목표만 돌려주는 대역. [failure]가 있으면 던진다 */
class TodayMealRepository(
    private val todayKcal: BigDecimal = BigDecimal("1240"),
    private val targetKcal: BigDecimal? = BigDecimal("1850"),
    private val failure: Exception? = null,
) : MealRepository {
    val requests = mutableListOf<LocalDate>()

    override suspend fun loadDay(date: LocalDate): DailyMeals {
        requests += date
        failure?.let { throw it }
        val zero = BigDecimal.ZERO
        return DailyMeals(date, emptyList(), Nutrition(todayKcal, zero, zero, zero), targetKcal)
    }
}
