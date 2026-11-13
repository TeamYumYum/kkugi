package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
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

/** M3 배치와 음식 시트, 끼니·시각 시트. 상태 없는 [MealConfirmScreen]을 그려 누르고 부른 동작을 확인한다 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealConfirmScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val rice =
        MealEntryFood(
            key = "photo-item:0",
            catalogId = 1203,
            name = "쌀밥",
            nutritionPer100g = MealNutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
            gramsInput = "210",
            candidateRank = 1,
            baseGrams = 210,
        )
    private val stew = MealEntryFood(key = "photo-item:1", catalogId = null, name = "돼지고기김치찌개", candidateRank = 2)
    private val calls = mutableListOf<String>()
    private var saving by mutableStateOf(false)
    private var saveError by mutableStateOf<String?>(null)
    private var foods by mutableStateOf(listOf(rice, stew))

    private fun setScreen(validTime: Boolean = true) {
        composeRule.setContent {
            GTheme {
                MealConfirmScreen(
                    label = "사진에서 찾은 음식",
                    foods = foods,
                    mealType = MealType.LUNCH,
                    timeInput = "12:30",
                    isSaving = saving,
                    saveError = saveError,
                    actions =
                        MealConfirmActions(
                            onBack = { calls += "back" },
                            onMealTimeApplied = { type, time -> calls += "time:$type:$time" },
                            isTimeValid = { validTime },
                            onFoodConfirmed = { key, choice -> calls += "confirm:$key:${choice.rank}:${choice.grams}" },
                            onFoodRemoved = { calls += "remove:$it" },
                            onFoodReplace = { calls += "replace:$it" },
                            onFindFood = { calls += "find" },
                            onSave = { calls += "save" },
                        ),
                )
            }
        }
    }

    @Test
    fun showsFoodsTotalAndGoal() {
        setScreen()

        composeRule.onNodeWithText("사진에서 찾은 음식").assertExists()
        composeRule.onNodeWithText("쌀밥과 돼지고기김치찌개가 맞나요?").assertExists()
        composeRule.onNodeWithText("점심 · 오후 12:30").assertExists()
        composeRule.onNodeWithText("210g").assertExists()
        // 범례 대신 음식마다 숫자 줄과 탄단지 막대가 있다.
        composeRule.onNodeWithText("탄수화물").assertDoesNotExist()
        composeRule.onNodeWithText("단백질").assertDoesNotExist()
        composeRule.onNodeWithText("지방").assertDoesNotExist()
        composeRule.onNodeWithText("탄").assertExists()
        composeRule.onNodeWithText("단").assertExists()
        composeRule.onNodeWithText("지").assertExists()
        composeRule.onNodeWithText("59g").assertExists()
        composeRule.onNodeWithContentDescription("탄수화물 59g, 단백질 5g, 지방 1g", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithTag(MEAL_MACRO_BAR_TAG, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithText("1인분", substring = true).assertDoesNotExist()
        // 음식 kcal은 숫자와 단위를 한 글자로 쓴다. 단위만 따로 남은 글자가 없다
        composeRule.onNodeWithText("kcal", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onAllNodesWithText("273kcal").assertCountEquals(2)
        composeRule.onNodeWithText("영양 정보 없음").assertExists()
        composeRule.onNodeWithText("합계").assertExists()
        // 카드 아래 영양·목표 설명 문장은 쓰지 않는다
        composeRule.onNodeWithText("저장하면", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("탄수화물 59g ·", substring = true).assertDoesNotExist()
        composeRule.onAllNodesWithText("일치", substring = true).assertCountEquals(0)

        composeRule.onNodeWithText("다른 음식 찾기").performClick()
        composeRule.onNodeWithText("저장하기").performClick()
        composeRule.onNodeWithContentDescription("뒤로").performClick()
        assertEquals(listOf("find", "save", "back"), calls)
    }

    @Test
    fun totalIsFirstRowAboveFoodsAndFindLink() {
        setScreen()

        fun top(text: String) =
            composeRule
                .onNodeWithText(text, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
                .top
        val total = top("합계")
        val firstFood = top("쌀밥")
        val secondFood = top("돼지고기김치찌개")
        val findLink = top("다른 음식 찾기")
        assertTrue("합계가 첫 음식보다 위에 있어야 한다", total < firstFood)
        assertTrue("음식 행은 담은 순서대로다", firstFood < secondFood)
        assertTrue("다른 음식 찾기는 음식 행 아래에 있다", secondFood < findLink)
    }

    @Test
    fun mealTimeChipIsSurfaceButtonAndStillOpensSheet() {
        setScreen()

        composeRule
            .onNodeWithText("점심 · 오후 12:30")
            .assertHasClickAction()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithText("언제 먹었나요?").assertExists()
    }

    @Test
    fun portionSheetFirstDigitReplacesAndDeleteEdits() {
        setScreen()
        composeRule.onNodeWithText("210g").performClick()
        composeRule.onNodeWithText("210").assertExists()
        composeRule.onNodeWithText("4").performClick()
        composeRule.onNodeWithText("2").performClick()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("420").assertExists()
        composeRule.onNodeWithText("546").assertExists()
        composeRule.onNodeWithContentDescription("그램 지우기").performClick()
        composeRule.onNodeWithText("42").assertExists()
        composeRule.onNodeWithText("확인").performClick()
        assertEquals(listOf("confirm:photo-item:0:null:42"), calls)
    }

    @Test
    fun zeroAndOverLimitDisableApplyAndEmptyHasNoError() {
        setScreen()
        composeRule.onNodeWithText("210g").performClick()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("1~5000g 사이로 입력해 주세요").assertExists()
        composeRule.onNodeWithText("확인").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("그램 지우기").performClick()
        composeRule.onNodeWithText("1~5000g 사이로 입력해 주세요").assertDoesNotExist()
        composeRule.onNodeWithText("확인").assertIsNotEnabled()
        "5001".forEach { composeRule.onNodeWithText(it.toString()).performClick() }
        composeRule.onNodeWithText("5001").assertExists()
        composeRule.onNodeWithText("1~5000g 사이로 입력해 주세요").assertExists()
        composeRule.onNodeWithText("확인").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("그램 지우기").performClick()
        composeRule.onNodeWithText("확인").assertIsEnabled()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun longNameKeepsGramsAndKcalVisible() {
        foods = listOf(rice.copy(name = "돼지고기 김치찌개와 계란말이 정식 이름이 아주 긴 음식"))
        setScreen()
        composeRule.onNodeWithText("210g", useUnmergedTree = true).assertIsDisplayed()
        val kcal = composeRule.onAllNodesWithText("273kcal", useUnmergedTree = true)[0]
        kcal.assertIsDisplayed()
        listOf(composeRule.onNodeWithText("210g", useUnmergedTree = true), kcal).forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(1, layout.lineCount)
            assertTrue("그램과 kcal의 글자 끝이 칸 안에 있어야 한다", layout.getLineRight(0) <= layout.size.width)
            assertFalse(layouts.single().isLineEllipsized(0))
        }
        val nameLayouts = mutableListOf<TextLayoutResult>()
        composeRule
            .onNodeWithText(foods.single().name, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(nameLayouts) }
        assertTrue(nameLayouts.single().isLineEllipsized(0))
    }

    @Test
    fun knownFoodCanBeRemovedAfterClosing() {
        setScreen()
        composeRule.onNodeWithText("210g").performClick()
        composeRule.onNodeWithText("빼기").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("remove:photo-item:0"), calls)
    }

    @Test
    fun portionSheetSearchesAndDeletes() {
        setScreen()

        composeRule.onNodeWithText("210g").performClick()
        // 사진 후보를 주지 않은 화면은 후보 없이 `다른 음식 검색` 줄만 있다
        composeRule.onNodeWithText("다른 음식 검색").performClick()
        composeRule.waitForIdle()
        // 영양 정보가 없는 음식도 같은 시트가 열리고, 그램 카드와 키패드만 꺼진다
        composeRule.onNodeWithText("영양 정보 없음", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("빼기").assertExists()
        composeRule.onNodeWithText("영양 정보가 없어", substring = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("그램 지우기").assertIsNotEnabled()
        composeRule.onNodeWithText("확인").assertIsEnabled()
        composeRule.onNodeWithText("빼기").performClick()
        // 삭제는 시트가 내려가는 전환(0.35초)을 마친 뒤에 반영된다
        composeRule.waitForIdle()

        assertEquals(listOf("replace:photo-item:0", "remove:photo-item:1"), calls)
    }

    @Test
    fun wholeRowOpensSameSheetWithOneClickLabel() {
        setScreen()

        composeRule.onNode(hasText("쌀밥") and hasClickAction()).assert(clickLabel("음식 고치기"))
        composeRule.onAllNodes(clickLabel("음식 바꾸기")).assertCountEquals(0)
        composeRule.onAllNodes(clickLabel("양 고치기")).assertCountEquals(0)
        // 연필 아이콘과 그램 칸 모양은 없다. 이름, kcal, 막대 어디를 눌러도 같은 시트가 열린다
        val targets =
            listOf(
                { composeRule.onNodeWithText("쌀밥", useUnmergedTree = true) },
                { composeRule.onAllNodesWithText("273kcal", useUnmergedTree = true)[1] },
                { composeRule.onNodeWithTag(MEAL_MACRO_BAR_TAG, useUnmergedTree = true) },
            )
        targets.forEach { target ->
            target().performClick()
            composeRule.onNodeWithText("다른 음식 검색").assertExists()
            composeRule.onNodeWithText("확인").performClick()
            composeRule.waitForIdle()
        }
        assertEquals(List(3) { "confirm:photo-item:0:null:210" }, calls)
    }

    @Test
    fun restOfRowOpensSheet() {
        setScreen()

        // 첫째는 합계 행이고, 둘째가 쌀밥 행의 kcal이다
        composeRule.onAllNodesWithText("273kcal", useUnmergedTree = true)[1].performClick()
        composeRule.onNodeWithText("확인").assertExists()
        assertTrue(calls.isEmpty())
    }

    @Test
    fun foodWithoutNutritionOpensSameSheetByName() {
        setScreen()

        composeRule.onNodeWithText("돼지고기김치찌개").performClick()
        composeRule.onNodeWithText("빼기").assertExists()
        assertTrue(calls.isEmpty())
    }

    @Test
    fun reviewMarkSitsRightOfNameAndHasDescription() {
        foods = listOf(rice.copy(review = MealFoodReview.UNREAD), stew)
        setScreen()

        composeRule.onAllNodesWithContentDescription("확인 전", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("확인함", useUnmergedTree = true).assertDoesNotExist()
        val name = composeRule.onNodeWithText("쌀밥", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val dot = composeRule.onNodeWithTag(MEAL_UNREAD_MARK_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("빨간 점은 이름 오른쪽에 붙는다", name.right <= dot.left)

        foods = listOf(rice.copy(review = MealFoodReview.CHECKED), stew)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("확인 전", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag(MEAL_CHECKED_MARK_TAG, useUnmergedTree = true).assertContentDescriptionEquals("확인함")
    }

    private fun clickLabel(label: String) =
        SemanticsMatcher("누름 설명 $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    @Test
    fun mealTimeSheetAppliesTypeAndTime() {
        setScreen()

        composeRule.onNodeWithText("점심 · 오후 12:30").performClick()
        composeRule.onNodeWithText("언제 먹었나요?").assertExists()
        composeRule.onNodeWithText("저녁").performClick()
        composeRule.onNodeWithContentDescription("먹은 시각").performTextReplacement("11:05")
        composeRule.onNodeWithText("적용").performClick()

        assertEquals(listOf("time:DINNER:11:05"), calls)
    }

    @Test
    fun invalidTimeDisablesApply() {
        setScreen(validTime = false)

        composeRule.onNodeWithText("점심 · 오후 12:30").performClick()
        composeRule.onNodeWithText("적용").assertIsNotEnabled()
    }

    @Test
    fun savingDisablesSaveAndErrorShowsBanner() {
        setScreen()
        composeRule.onNodeWithText("저장하기").assertIsEnabled()

        saving = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("저장하기").assertIsNotEnabled()
        // 저장 중에는 음식 행이 눌리지 않고, 누를 수 있는 행으로 읽히지도 않는다
        composeRule.onAllNodes(clickLabel("음식 고치기")).assertCountEquals(0)

        saving = false
        saveError = "식사를 저장하지 못했어요. 잠시 뒤 다시 저장해 주세요."
        composeRule.waitForIdle()
        composeRule.onNodeWithText("식사를 저장하지 못했어요. 잠시 뒤 다시 저장해 주세요.").assertExists()

        foods = emptyList()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("저장하기").assertIsNotEnabled()
    }
}
