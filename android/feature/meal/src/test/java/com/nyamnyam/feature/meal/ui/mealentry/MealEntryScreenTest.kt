package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
class MealEntryScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val now = LocalDateTime.parse("2026-10-26T12:34:00")
    private val food =
        MealEntryFood("catalog:1", 1, "김밥", MealNutrition(BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4")))

    @Test
    fun inputErrorsShowRangeAndTimeGuidance() {
        setScreen(state(foods = listOf(food.copy(gramsInput = "5001")), showErrors = true).copy(timeInput = "12:35"))

        composeRule.onNodeWithText("1~5000g의 정수를 입력해 주세요.", useUnmergedTree = true).assertExists()
        composeRule
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
            ).performScrollToNode(hasText("식사한 시각"))
        composeRule.onNodeWithText("오늘의 현재 시각 이전으로 입력해 주세요.", useUnmergedTree = true).assertExists()
    }

    @Test
    fun catalogAndDirectFoodAppearTogether() {
        setScreen(
            state(foods = listOf(food, food.copy(key = "catalog:2", catalogId = 2, name = "국"), MealEntryFood("direct:1", null, "집 반찬"))),
        )

        composeRule.onNodeWithText("김밥").assertExists()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("국"))
        composeRule.onNodeWithText("국").assertExists()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("집 반찬"))
        composeRule.onNodeWithText("집 반찬").assertExists()
        composeRule.onNodeWithText("영양 정보 없음").assertExists()
        composeRule.onNodeWithText("영양 미리보기").assertDoesNotExist()
        composeRule
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
            ).performScrollToNode(hasText("140kcal · 탄수화물 20.0g"))
        composeRule.onNodeWithText("140kcal · 탄수화물 20.0g").assertExists()
    }

    @Test
    fun emptyFoodListExplainsHowToAddFood() {
        setScreen(state(foods = emptyList()))

        composeRule.onNodeWithText("아직 담은 음식이 없어요").assertExists()
        composeRule.onNodeWithText("목록에 없는 음식 추가").assertExists()
        composeRule.onNodeWithText("먹은 음식에 담기").assertExists()
        composeRule.onNodeWithText("이름으로 추가").assertDoesNotExist()
    }

    @Test
    fun nextActionCallsParent() {
        var calls = 0
        setScreen(state(foods = listOf(food)), MealEntryActions(onNext = { calls++ }))

        composeRule.onNodeWithText("저장하기").performClick()

        assertEquals(1, calls)
    }

    private fun state(
        foods: List<MealEntryFood>,
        showErrors: Boolean = false,
    ) = MealEntryUiState(
        foods = foods,
        directNameInput = "",
        mealType = MealType.LUNCH,
        mealDate = now.toLocalDate(),
        timeInput = "12:30",
        showErrors = showErrors,
    )

    private fun setScreen(
        uiState: MealEntryUiState,
        actions: MealEntryActions = MealEntryActions(),
    ) {
        composeRule.setContent { KkugiTheme { MealEntryScreen(uiState, actions, now = now) } }
    }
}
