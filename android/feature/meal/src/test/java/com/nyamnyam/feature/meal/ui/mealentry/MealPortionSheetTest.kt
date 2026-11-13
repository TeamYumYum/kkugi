package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
        composeRule.onNodeWithText("-").assertIsDisplayed()
        composeRule.onNodeWithText(" kcal").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun editButtonsShowFullLabelsAt360dp() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}, {}) }
        }
        assertFullButtonLabels("이 음식 빼기", "적용")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun addingButtonsShowFullLabelsAt360dp() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}, {}, adding = true) }
        }
        assertFullButtonLabels("취소", "담기")
    }

    @Test
    fun zeroHidesCalculatedHeaderKcal() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}, {}) }
        }
        composeRule.onNodeWithText("273").assertExists()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("-").assertIsDisplayed()
        composeRule.onNodeWithText(" kcal").assertIsDisplayed()
        composeRule.onNodeWithText("273").assertDoesNotExist()
    }

    @Test
    fun overLimitHidesHeaderKcalAndValidInputRestoresIt() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}, {}) }
        }
        "41000".forEach { composeRule.onNodeWithText(it.toString()).performClick() }
        composeRule.onNodeWithText("-").assertIsDisplayed()
        composeRule.onNodeWithText(" kcal").assertIsDisplayed()
        composeRule.onNodeWithText("53,300").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("그램 지우기").performClick()
        composeRule.onNodeWithText("5,330").assertIsDisplayed()
        composeRule.onNodeWithText("-").assertDoesNotExist()
    }

    private fun assertFullButtonLabels(vararg labels: String) {
        labels.forEach { label ->
            val node = composeRule.onNodeWithText(label, useUnmergedTree = true)
            node.assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(1, layout.lineCount)
            assertFalse(layout.isLineEllipsized(0))
            assertTrue("버튼 글자 전체가 칸 안에 있어야 한다", layout.getLineRight(0) <= layout.size.width)
        }
    }
}
