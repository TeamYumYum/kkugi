package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.MealSummary
import com.nyamnyam.feature.meal.data.model.Nutrition
import kotlinx.coroutines.CompletableDeferred
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 * 날짜마다 돌려줄 식사나 던질 예외를 정하고, [gates]에 날짜를 넣으면 그 날짜의 응답을 테스트가 풀 때까지 늦춘다.
 */
class FakeMealRepository : MealRepository {
    val meals = mutableMapOf<LocalDate, List<MealSummary>>()
    val failures = mutableMapOf<LocalDate, Exception>()
    val gates = mutableMapOf<LocalDate, CompletableDeferred<Unit>>()
    val requests = mutableListOf<LocalDate>()

    override suspend fun loadDay(date: LocalDate): DailyMeals {
        requests += date
        gates[date]?.await()
        failures[date]?.let { throw it }
        val list = meals[date].orEmpty()
        return DailyMeals(date = date, meals = list, total = list.map { it.nutrition }.fold(ZERO) { sum, n -> sum + n })
    }

    companion object {
        val ZERO = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)

        fun meal(
            id: Long,
            mealType: String = "LUNCH",
            time: LocalTime = LocalTime.NOON,
            foods: List<String> = listOf("비빔밥"),
            kcal: Int = 500,
        ) = MealSummary(id, mealType, time, foods, ZERO.copy(kcal = BigDecimal(kcal), carbohydrateG = BigDecimal("10.5")))

        private operator fun Nutrition.plus(other: Nutrition) =
            Nutrition(kcal + other.kcal, carbohydrateG + other.carbohydrateG, proteinG + other.proteinG, fatG + other.fatG)
    }
}
