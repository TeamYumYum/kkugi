package com.nyamnyam.feature.meal.ui.mealentry

import com.nyamnyam.feature.meal.data.model.Food

object MealEntryNavigation {
    const val ROUTE = "meal-entry"
}

fun Food.toMealEntryFood() =
    MealEntryFood(
        key = "catalog:$id",
        catalogId = id,
        name = name,
        nutritionPer100g =
            MealNutrition(
                kcal = kcalPer100g,
                carbohydrateG = carbohydrateGPer100g,
                proteinG = proteinGPer100g,
                fatG = fatGPer100g,
            ),
    )
