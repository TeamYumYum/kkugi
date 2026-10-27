package com.nyamnyam.feature.meal.ui.mealdetail

/** 식사 상세 경로(S15P31E101-255). :app이 이 경로를 등록하고 [ARG_MEAL_ID]를 Long 인자로 넘긴다 */
object MealDetailNavigation {
    const val ARG_MEAL_ID = "mealId"
    const val ROUTE = "meal-detail/{$ARG_MEAL_ID}"

    fun route(mealId: Long) = "meal-detail/$mealId"
}
