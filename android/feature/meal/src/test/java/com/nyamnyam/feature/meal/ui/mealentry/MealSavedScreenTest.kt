package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.data.SavedMeal
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class MealSavedScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun serverResultIsShown() {
        var done = 0
        composeRule.setContent {
            KkugiTheme {
                MealSavedScreen(
                    savedMeal = SavedMeal(42, "LUNCH", listOf("김밥", "집 반찬"), BigDecimal("210")),
                    onDone = { done++ },
                )
            }
        }

        composeRule.onNodeWithText("점심 기록 완료!").assertExists()
        composeRule.onNodeWithText("김밥, 집 반찬").assertExists()
        composeRule.onNodeWithText("210kcal").assertExists()
        composeRule.onNodeWithText("확인").performClick()
        assertEquals(1, done)
    }
}
