package com.nyamnyam.feature.meal.ui.mealentry

import com.nyamnyam.feature.meal.data.SavedMeal
import java.time.LocalDate
import java.time.LocalDateTime

data class MealEntryFood(
    val key: String,
    val catalogId: Long?,
    val name: String,
    val nutritionPer100g: MealNutrition = MealNutrition.ZERO,
    val gramsInput: String? = if (catalogId == null) null else "100",
) {
    val nutrition: MealNutrition
        get() = validGrams(gramsInput.orEmpty())?.let(nutritionPer100g::forGrams) ?: MealNutrition.ZERO
}

data class MealEntryUiState(
    val foods: List<MealEntryFood>,
    val directNameInput: String,
    val mealType: MealType,
    val mealDate: LocalDate,
    val timeInput: String,
    val showErrors: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: String? = null,
    val savedMeal: SavedMeal? = null,
) {
    val totalNutrition: MealNutrition get() = foods.fold(MealNutrition.ZERO) { total, food -> total + food.nutrition }
    val hasInvalidGrams: Boolean get() = foods.any { it.catalogId != null && validGrams(it.gramsInput.orEmpty()) == null }
}

data class MealEntryDraft(
    val foods: List<MealEntryFood>,
    val mealType: MealType,
    val eatenAt: LocalDateTime,
)
