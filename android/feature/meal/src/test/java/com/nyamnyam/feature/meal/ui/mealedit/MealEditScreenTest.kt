package com.nyamnyam.feature.meal.ui.mealedit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class MealEditScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val saved =
        MealEditItem(
            key = "item:0",
            foodId = 7,
            name = "비빔밥",
            candidateRank = 1,
            gramsInput = "300",
            savedGrams = 300,
            savedNutrition = MealNutrition(BigDecimal("560"), BigDecimal("80.1"), BigDecimal("18"), BigDecimal("15")),
        )
    private val direct = MealEditItem(key = "item:1", foodId = null, name = "집 반찬")

    private fun editing(items: List<MealEditItem>) =
        MealEditUiState(
            status = MealEditStatus.EDITING,
            items = items,
            mealType = MealType.LUNCH,
            mealDate = TEST_NOW.toLocalDate(),
            timeInput = "12:30",
        )

    private fun setScreen(
        state: MealEditUiState,
        actions: MealEditActions = MealEditActions(),
    ) = composeRule.setContent { KkugiTheme { MealEditScreen(uiState = state, actions = actions, now = TEST_NOW) } }

    @Test
    fun savedNutritionShowsUntilGramsChange() {
        setScreen(editing(listOf(saved)))

        composeRule.onNodeWithText("560kcal · 탄수화물 80.1g").assertExists()
        composeRule.onNodeWithText("단백질 18g · 지방 15g").assertExists()
    }

    @Test
    fun showsHelperForChangedGramsAndNoNutritionForDirect() {
        setScreen(editing(listOf(saved.copy(gramsInput = "350"), direct)))

        composeRule.onNodeWithText("양을 바꿨어요. 저장하면 바뀐 양으로 영양을 다시 계산해요.").assertExists()
        composeRule.onNodeWithText("560kcal · 탄수화물 80.1g").assertDoesNotExist()
        composeRule.onNodeWithText("영양 정보 없음").assertExists()
        // 불러온 직후와 같은 초안이 없으므로(미리보기 상태) 저장 버튼은 꺼져 있다
        composeRule.onNodeWithText("저장하기").assertIsNotEnabled()
    }

    @Test
    fun readOnlyAndGoneStates() {
        var backs = 0
        var gone = 0
        var state by mutableStateOf(MealEditUiState(status = MealEditStatus.LOCKED))
        composeRule.setContent {
            KkugiTheme {
                MealEditScreen(uiState = state, actions = MealEditActions(onBack = { backs++ }, onGone = { gone++ }), now = TEST_NOW)
            }
        }

        composeRule.onNodeWithText("지난 날짜의 식사는 고칠 수 없어요").assertExists()
        composeRule.onNodeWithText("저장하기").assertDoesNotExist()
        composeRule.onNodeWithText("돌아가기").performClick()
        assertEquals(1, backs)

        state = MealEditUiState(status = MealEditStatus.GONE)
        composeRule.onNodeWithText("이미 지웠거나 찾을 수 없는 기록이에요").assertExists()
        composeRule.onNodeWithText("식사 목록으로").performClick()
        assertEquals(1, gone)
    }

    @Test
    fun saveErrorIsShownWithDraft() {
        setScreen(editing(listOf(saved)).copy(saveError = "다른 변경과 겹쳐 저장하지 못했어요. 바뀐 것은 없으니 다시 시도해 주세요."))

        composeRule.onNodeWithText("다른 변경과 겹쳐 저장하지 못했어요. 바뀐 것은 없으니 다시 시도해 주세요.").assertExists()
        composeRule.onNodeWithText("비빔밥").assertExists()
    }
}
