package com.nyamnyam.feature.home.data.model

import java.math.BigDecimal

data class HomeLastMeal(
    val status: LastMealStatus,
    val hidden: Boolean,
    val food: HomeLastMealFood?,
    val reason: String?,
)

enum class LastMealStatus { NOT_READY, RECOMMENDED, GOAL_MET, UNAVAILABLE }

data class HomeLastMealFood(
    val id: Long,
    val name: String,
    val grams: Int,
    val nutrition: HomeMealNutrition,
    val nutritionPer100g: HomeMealNutrition,
)

data class HomeMealNutrition(
    val kcal: BigDecimal,
    val carbohydrateG: BigDecimal,
    val proteinG: BigDecimal,
    val fatG: BigDecimal,
)
