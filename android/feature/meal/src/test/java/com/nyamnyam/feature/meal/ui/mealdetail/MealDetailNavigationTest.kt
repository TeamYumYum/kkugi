package com.nyamnyam.feature.meal.ui.mealdetail

import org.junit.Assert.assertEquals
import org.junit.Test

/** 플랜 S15P31E101-255의 인수 테스트 T18. :app과 수정·삭제 작업(S15P31E101-256)이 이 경로 모양에 기대어 연결한다 */
class MealDetailNavigationTest {
    @Test
    fun routeFillsMealId() {
        assertEquals("meal-detail/{mealId}", MealDetailNavigation.ROUTE)
        assertEquals("mealId", MealDetailNavigation.ARG_MEAL_ID)
        assertEquals("meal-detail/42", MealDetailNavigation.route(42))
    }
}
