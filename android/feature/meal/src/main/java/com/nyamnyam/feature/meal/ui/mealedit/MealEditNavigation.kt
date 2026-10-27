package com.nyamnyam.feature.meal.ui.mealedit

/** 저장한 오늘 식사의 수정 화면 경로(S15P31E101-256). 식사 상세의 "수정하기"에서 들어온다. */
object MealEditNavigation {
    const val ARG_MEAL_ID = "mealId"
    const val ROUTE = "meal-edit/{$ARG_MEAL_ID}"

    fun route(mealId: Long) = "meal-edit/$mealId"
}
