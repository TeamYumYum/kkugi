package com.nyamnyam.feature.meal.data

import java.math.BigDecimal

data class MealSaveInput(
    val clientUuid: String,
    val clientRevision: Int,
    val eatenAt: String,
    val mealType: String,
    val items: List<MealSaveItem>,
)

data class MealSaveItem(
    val foodId: Long? = null,
    val grams: Int? = null,
    val foodName: String? = null,
)

data class SavedMeal(
    val id: Long,
    val mealType: String,
    val foodNames: List<String>,
    val totalKcal: BigDecimal,
)

interface MealSaveRepository {
    suspend fun save(input: MealSaveInput): SavedMeal
}
