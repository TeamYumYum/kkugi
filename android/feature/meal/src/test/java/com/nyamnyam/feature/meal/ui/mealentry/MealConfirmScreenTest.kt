package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/** M3 배치와 M4 시트, 끼니·시각 시트. 상태 없는 [MealConfirmScreen]을 그려 누르고 부른 동작을 확인한다 */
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
                    todayKcal = BigDecimal("1000"),
                    targetKcal = BigDecimal("1850"),
                    isSaving = saving,
                    saveError = saveError,
                    actions =
                        MealConfirmActions(
                            onBack = { calls += "back" },
                            onMealTimeApplied = { type, time -> calls += "time:$type:$time" },
                            isTimeValid = { validTime },
                            onGramsApplied = { key, grams -> calls += "grams:$key:$grams" },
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
        // 목록 위 범례와 음식마다 탄단지 막대가 있고, 인분은 쓰지 않는다(T13)
        composeRule.onNodeWithText("탄수화물").assertExists()
        composeRule.onNodeWithText("단백질").assertExists()
        composeRule.onNodeWithText("지방").assertExists()
        composeRule.onAllNodesWithTag(MEAL_MACRO_BAR_TAG, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithText("1인분", substring = true).assertDoesNotExist()
        // 음식 kcal은 숫자와 단위를 한 글자로 쓴다. 단위만 따로 남은 글자가 없다
        composeRule.onNodeWithText("kcal", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onAllNodesWithText("273kcal").assertCountEquals(2)
        composeRule.onNodeWithText("영양 정보 없음").assertExists()
        composeRule.onNodeWithText("합계").assertExists()
        composeRule.onNodeWithText("탄수화물 59g · 단백질 5g · 지방 1g. 저장하면 오늘 목표까지 577kcal 남아요.").assertExists()
        composeRule.onAllNodesWithText("일치", substring = true).assertCountEquals(0)

        composeRule.onNodeWithText("다른 음식 찾기").performClick()
        composeRule.onNodeWithText("저장하기").performClick()
        composeRule.onNodeWithContentDescription("뒤로").performClick()
        assertEquals(listOf("find", "save", "back"), calls)
    }

    @Test
    fun portionSheetChangesGramsByChipAndStep() {
        setScreen()

        composeRule.onNodeWithText("쌀밥").performClick()
        composeRule.onNodeWithText("얼마나 먹었나요?").assertExists()
        composeRule.onNodeWithText("1인분").assertIsSelected()
        composeRule.onNodeWithContentDescription("10g 늘리기").performClick()
        composeRule.onNodeWithText("220g").assertExists()
        composeRule.onNodeWithText("286kcal").assertExists()
        composeRule.onNodeWithText("273").assertExists()
        composeRule.onNodeWithText("1인분").assertIsNotSelected()
        composeRule.onNodeWithText("2인분").performClick()
        composeRule.onNodeWithText("420g").assertExists()
        composeRule.onNodeWithText("적용").performClick()

        assertEquals(listOf("grams:photo-item:0:420"), calls)
    }

    @Test
    fun portionSheetReplacesAndDeletes() {
        setScreen()

        composeRule.onNodeWithText("쌀밥").performClick()
        composeRule.onNodeWithText("다른 음식으로").performClick()
        composeRule.onNodeWithText("돼지고기김치찌개").performClick()
        // 목록에 없는 음식은 양을 받지 않아 무게 카드가 없고 인분 칩은 눌러도 고르지 않는다
        composeRule.onAllNodesWithText("무게").assertCountEquals(0)
        composeRule.onNodeWithText("1인분").performClick()
        composeRule.onNodeWithText("1인분").assertIsNotSelected()
        composeRule.onNodeWithText("삭제").performClick()
        // 삭제는 시트가 내려가는 전환(0.35초)을 마친 뒤에 반영된다
        composeRule.waitForIdle()

        assertEquals(listOf("replace:photo-item:0", "remove:photo-item:1"), calls)
    }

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

        saving = false
        saveError = "식사를 저장하지 못했어요. 잠시 뒤 다시 저장해 주세요."
        composeRule.waitForIdle()
        composeRule.onNodeWithText("식사를 저장하지 못했어요. 잠시 뒤 다시 저장해 주세요.").assertExists()

        foods = emptyList()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("저장하기").assertIsNotEnabled()
    }
}
