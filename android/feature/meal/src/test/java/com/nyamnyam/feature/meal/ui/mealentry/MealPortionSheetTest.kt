package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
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
    fun openingSheetShowsCursorAndSelectsInitialGrams() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}) }
        }

        assertGramSelection("210", TextRange(0, 3))
        composeRule.onNodeWithTag(MEAL_GRAM_CURSOR_TAG).assertExists()
        assertEquals(
            "양을 입력하고 있어요",
            composeRule.onNodeWithText("210").fetchSemanticsNode().config[SemanticsProperties.StateDescription],
        )
    }

    @Test
    fun firstDigitReplacesInitialGramsAndClearsSelectionButKeepsCursor() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}) }
        }

        composeRule.onNode(hasText("5") and hasClickAction()).performClick()

        assertEquals(
            TextRange(1),
            composeRule.onNode(hasText("5") and !hasClickAction()).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )
        composeRule.onNodeWithText("210").assertDoesNotExist()
        composeRule.onNodeWithTag(MEAL_GRAM_CURSOR_TAG).assertExists()
    }

    @Test
    fun deletingInitialGramsClearsSelectionButKeepsCursor() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}) }
        }

        composeRule.onNodeWithContentDescription("그램 지우기").performClick()

        assertGramSelection("21", TextRange(2))
        composeRule.onNodeWithTag(MEAL_GRAM_CURSOR_TAG).assertExists()
    }

    private fun assertGramSelection(
        text: String,
        expected: TextRange,
    ) {
        assertEquals(expected, composeRule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    }

    @Test
    fun rotationKeepsInputAndContinuesAppending() {
        val restoration = StateRestorationTester(composeRule)
        val applied = mutableListOf<Int>()
        restoration.setContent {
            GTheme { MealPortionSheet(food, { applied += it.grams!! }, {}, {}) }
        }
        composeRule.onNodeWithText("4").performClick()
        composeRule.onNodeWithText("2").performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("42").assertExists()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("420").assertExists()
        composeRule.onNodeWithText("확인").performClick()
        assertEquals(listOf(420), applied)
    }

    @Test
    fun deleteInitialValueThenDigitAppendsAndNutritionRecalculates() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}) }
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
            GTheme { MealPortionSheet(food.copy(gramsInput = ""), {}, {}, {}) }
        }
        composeRule.onNodeWithText("1~5000g 사이로 입력해 주세요").assertDoesNotExist()
        composeRule.onNodeWithText("확인").assertIsNotEnabled()
        composeRule.onNodeWithText("-").assertIsDisplayed()
        composeRule.onNodeWithText(" kcal").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun editButtonsShowFullLabelsAt360dp() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}) }
        }
        assertFullButtonLabels("빼기", "확인")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun addingButtonsShowFullLabelsAt360dp() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}, adding = true) }
        }
        assertFullButtonLabels("취소", "담기")
    }

    @Test
    fun zeroHidesCalculatedHeaderKcal() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}) }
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
            GTheme { MealPortionSheet(food, {}, {}, {}) }
        }
        "41000".forEach { composeRule.onNodeWithText(it.toString()).performClick() }
        composeRule.onNodeWithText("-").assertIsDisplayed()
        composeRule.onNodeWithText(" kcal").assertIsDisplayed()
        composeRule.onNodeWithText("53,300").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("그램 지우기").performClick()
        composeRule.onNodeWithText("5,330").assertIsDisplayed()
        composeRule.onNodeWithText("-").assertDoesNotExist()
    }

    private val salmon =
        MealEntryFood("photo-item:0", 1, "연어 초밥", per100g("160"), "400", candidateRegionNo = 1, candidateRank = 1, baseGrams = 400)
    private val sushiCandidates =
        listOf(
            MealCandidateOption(1, "연어 초밥", 1, per100g("160"), 400),
            MealCandidateOption(2, "모둠초밥", 2, per100g("150"), 420),
            MealCandidateOption(3, "광어 초밥", null, MealNutrition.ZERO, null),
        )
    private val confirmed = mutableListOf<MealFoodChoice>()
    private var searched = 0

    private fun setCandidateSheet(food: MealEntryFood = salmon) {
        composeRule.setContent {
            GTheme {
                MealPortionSheet(
                    food = food,
                    onConfirm = { confirmed += it },
                    onDelete = {},
                    onDismiss = {},
                    onSearch = { searched++ },
                    candidates = sushiCandidates,
                )
            }
        }
    }

    @Test
    fun candidatesShowPer100gAndCurrentOneIsSelected() {
        setCandidateSheet()

        composeRule.onNodeWithText("100g당 160kcal", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("100g당 150kcal", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("영양 정보 없음", useUnmergedTree = true).assertExists()
        composeRule.onNode(hasText("모둠초밥") and isSelectable()).assertIsNotSelected()
        composeRule.onNode(hasText("연어 초밥") and isSelectable()).assertIsSelected()
        composeRule.onNodeWithText("다른 음식 검색").assertExists()
    }

    @Test
    fun choosingCandidateChangesOnlySheetUntilConfirm() {
        setCandidateSheet()

        composeRule.onNode(hasText("모둠초밥") and isSelectable()).performClick()
        // 머리 행 이름, kcal, 그램이 그 후보의 값으로 바뀐다
        composeRule.onAllNodesWithText("모둠초밥").assertCountEquals(2)
        composeRule.onNodeWithText("420").assertExists()
        composeRule.onNodeWithText("630").assertExists()
        assertTrue("확인 전에는 목록에 반영하지 않는다", confirmed.isEmpty())

        composeRule.onNodeWithText("확인").performClick()
        assertEquals(listOf(MealFoodChoice(rank = 2, grams = 420)), confirmed)
    }

    @Test
    fun typedGramsStayWhenCandidateChanges() {
        setCandidateSheet()

        "250".forEach { composeRule.onNodeWithText(it.toString()).performClick() }
        composeRule.onNode(hasText("모둠초밥") and isSelectable()).performClick()
        composeRule.onNodeWithText("250").assertExists()
        composeRule.onNodeWithText("375").assertExists()

        composeRule.onNodeWithText("확인").performClick()
        assertEquals(listOf(MealFoodChoice(rank = 2, grams = 250)), confirmed)
    }

    @Test
    fun choosingCurrentCandidateAgainRestoresItsGrams() {
        setCandidateSheet(salmon.copy(gramsInput = "300"))

        composeRule.onNode(hasText("모둠초밥") and isSelectable()).performClick()
        composeRule.onNode(hasText("연어 초밥") and isSelectable()).performClick()
        composeRule.onNodeWithText("300").assertExists()
        composeRule.onNodeWithText("확인").performClick()
        assertEquals("지금 담은 후보를 다시 고르면 후보를 바꾸지 않은 것이다", listOf(MealFoodChoice(rank = null, grams = 300)), confirmed)
    }

    @Test
    fun candidateWithoutNutritionTurnsOffGramCardAndKeypad() {
        setCandidateSheet()

        composeRule.onNode(hasText("광어 초밥") and isSelectable()).performClick()
        composeRule.onNodeWithContentDescription("그램 지우기").assertIsNotEnabled()
        composeRule.onNode(hasText("4") and hasClickAction()).assertIsNotEnabled()
        composeRule.onNodeWithText("1~5000g 사이로 입력해 주세요").assertDoesNotExist()
        // 설명 문장 없이 꺼진 모양만 보인다
        composeRule.onNodeWithText("영양 정보가 없어", substring = true).assertDoesNotExist()

        composeRule.onNodeWithText("확인").assertIsEnabled().performClick()
        assertEquals(listOf(MealFoodChoice(rank = 3, grams = null)), confirmed)
    }

    @Test
    fun searchRowOpensSearchAfterSheetCloses() {
        setCandidateSheet()

        composeRule.onNodeWithText("다른 음식 검색").performClick()
        composeRule.waitForIdle()
        assertEquals(1, searched)
        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun foodWithoutCandidatesShowsOnlySearchRow() {
        composeRule.setContent {
            GTheme { MealPortionSheet(food, {}, {}, {}) }
        }
        composeRule.onNodeWithText("다른 음식 검색").assertExists()
        composeRule.onAllNodes(isSelectable()).assertCountEquals(0)
    }

    /** 상태 표시줄(24dp)과 3단추 내비게이션 막대(48dp)를 뺀 360×800dp 화면이다. 후보 셋이어도 스크롤 없이 단추까지 들어간다 */
    @Test
    @Config(qualifiers = "w360dp-h728dp")
    fun fullSheetFitsSmallPhoneWithoutScrolling() {
        setCandidateSheet()

        val range =
            composeRule
                .onNode(hasScrollAction())
                .fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals("시트 안이 스크롤되지 않아야 단추가 늘 보인다", 0f, range.maxValue(), 0.5f)
        composeRule.onNodeWithText("확인").assertIsDisplayed()
        composeRule.onNodeWithText("빼기").assertIsDisplayed()
    }

    private fun per100g(kcal: String) = MealNutrition(BigDecimal(kcal), BigDecimal("20"), BigDecimal("5"), BigDecimal("3"))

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
