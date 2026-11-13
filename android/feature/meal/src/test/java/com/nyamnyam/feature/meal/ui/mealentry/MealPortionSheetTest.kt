package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealPortionSheetTest {
    @get:Rule val composeRule = createComposeRule()
    private val food =
        MealEntryFood("rice", 1, "쌀밥", MealNutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")), "210")

    @Test
    fun rotationKeepsInputAndContinuesAppending() {
        val restoration = StateRestorationTester(composeRule)
        val applied = mutableListOf<Int>()
        restoration.setContent {
            GTheme { MealPortionSheet(food, {}, { applied += it }, {}, {}) }
        }
        composeRule.onNodeWithText("4").performClick()
        composeRule.onNodeWithText("2").performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("42").assertExists()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("420").assertExists()
        composeRule.onNodeWithText("적용").performClick()
        assertEquals(listOf(420), applied)
    }

    @Test
    fun deleteInitialValueThenDigitAppendsAndNutritionRecalculates() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}, {}) }
        }
        composeRule.onNodeWithContentDescription("그램 지우기").performClick()
        composeRule.onNodeWithText("21").assertExists()
        composeRule.onNodeWithText("5").performClick()
        composeRule.onNodeWithText("215").assertExists()
        composeRule.onNodeWithText("280").assertExists()
        composeRule.onNodeWithText("60.4g").assertExists()
        composeRule.onNodeWithText("5.4g").assertExists()
        composeRule.onNodeWithText("0.6g").assertExists()
    }

    @Test
    fun emptyInitialValueHasNoErrorAndCannotApply() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food.copy(gramsInput = ""), {}, {}, {}, {}) }
        }
        composeRule.onNodeWithText("1~5000g 사이로 입력해 주세요").assertDoesNotExist()
        composeRule.onNodeWithText("적용").assertIsNotEnabled()
    }
}
