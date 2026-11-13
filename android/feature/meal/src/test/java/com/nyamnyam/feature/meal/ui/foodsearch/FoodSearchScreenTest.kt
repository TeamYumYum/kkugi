package com.nyamnyam.feature.meal.ui.foodsearch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository.Companion.food
import com.nyamnyam.feature.meal.data.model.Food
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** M5 다른 음식 찾기. 상태 없는 [FoodSearchScreen]을 그려 누르고 부른 동작을 확인한다 */
@RunWith(RobolectricTestRunner::class)
class FoodSearchScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val stew = food(1, "김치찌개")
    private val pork = food(2, "돼지고기 김치찌개")
    private val added = mutableListOf<Pair<Food, Int>>()
    private val picked = mutableListOf<Food>()
    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(FoodSearchUiState())

    private fun setScreen(
        initial: FoodSearchUiState,
        title: String = "음식 바꾸기",
        currentFoodId: Long? = null,
    ) {
        state = initial
        composeRule.setContent {
            GTheme {
                FoodSearchScreen(
                    title = title,
                    uiState = state,
                    currentFoodId = currentFoodId,
                    replacing = title == "음식 바꾸기",
                    onFoodAdded = { food, grams -> added += food to grams },
                    onBack = { calls += "back" },
                    onKeywordChanged = { calls += "keyword:$it" },
                    onFoodPicked = { picked += it },
                    onLoadMore = { calls += "more" },
                    onRetry = { calls += "retry" },
                )
            }
        }
    }

    @Test
    fun resultsShowCountAmountAndCurrentFood() {
        setScreen(results(listOf(stew, pork), total = 34), currentFoodId = 1)

        composeRule.onNodeWithText("음식 바꾸기").assertExists()
        composeRule.onNodeWithText("검색 결과 34개").assertExists()
        composeRule.onAllNodesWithText("100g").assertCountEquals(2)
        composeRule.onAllNodesWithText("140kcal").assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("지금 음식").assertCountEquals(1)

        composeRule.onNodeWithText("돼지고기 김치찌개").performClick()
        composeRule.onNodeWithText("결과 더 보기").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("지우기").performClick()
        composeRule.onNodeWithContentDescription("뒤로").performClick()

        assertEquals(listOf(pork), picked)
        assertEquals(listOf("more", "keyword:", "back"), calls)
    }

    @Test
    fun addingResultOpensSheetAndConfirmsChosenGrams() {
        setScreen(results(listOf(stew), 1), title = "다른 음식 찾기")
        composeRule.onNodeWithText("김치찌개").performClick()
        composeRule.onNodeWithText("100").assertExists()
        assertEquals(emptyList<Pair<Food, Int>>(), added)
        "250".forEach { composeRule.onNodeWithText(it.toString()).performClick() }
        composeRule.onNodeWithText("250").assertExists()
        composeRule.onNodeWithText("담기").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(stew to 250), added)
        assertEquals(emptyList<Food>(), picked)
    }

    @Test
    fun dismissingOutsideSheetKeepsSearchWithoutAdding() {
        setScreen(results(listOf(stew), 1), title = "다른 음식 찾기")
        composeRule.onNodeWithText("김치찌개").performClick()
        composeRule
            .onNode(
                SemanticsMatcher("시트 덮개") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == "닫기"
                },
            ).performTouchInput { click(Offset(5f, 5f)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("검색 결과 1개").assertExists()
        composeRule.onNodeWithText("담기").assertDoesNotExist()
        assertEquals(emptyList<Pair<Food, Int>>(), added)
        assertEquals(emptyList<Food>(), picked)
    }

    @Test
    fun cancelSheetKeepsSearchWithoutAdding() {
        setScreen(results(listOf(stew), 1), title = "다른 음식 찾기")
        composeRule.onNodeWithText("김치찌개").performClick()
        composeRule.onNodeWithText("취소").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("검색 결과 1개").assertExists()
        composeRule.onNodeWithText("담기").assertDoesNotExist()
        assertEquals(emptyList<Pair<Food, Int>>(), added)
        assertEquals(emptyList<Food>(), picked)
    }

    @Test
    fun loadMoreOnlyWhenMore() {
        setScreen(results(listOf(stew), total = 1), title = "다른 음식 찾기")

        composeRule.onNodeWithText("다른 음식 찾기").assertExists()
        composeRule.onAllNodesWithText("결과 더 보기").assertCountEquals(0)
    }

    @Test
    fun emptyInputShowsOnlyField() {
        setScreen(FoodSearchUiState())

        composeRule.onAllNodesWithText("검색 결과", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("지우기").assertCountEquals(0)
    }

    @Test
    fun noResultShowsOnlyCount() {
        setScreen(results(emptyList(), total = 0))

        composeRule.onNodeWithText("검색 결과 0개").assertExists()
        composeRule.onAllNodesWithText("100g").assertCountEquals(0)
    }

    @Test
    fun failureShowsErrorWithRetry() {
        setScreen(FoodSearchUiState(keyword = "김", failure = FoodSearchFailure(FoodSearchFailureReason.NETWORK, page = 0)))

        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
        composeRule.onNodeWithText("인터넷 연결을 확인한 뒤 다시 시도해 주세요.").assertExists()
        composeRule.onNodeWithText("다시 시도").performClick()

        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun keywordPartIsHighlighted() {
        val blue = Color(0xFF2E6DB4)
        val text = highlighted("돼지고기 김치찌개", "김치", blue)

        assertEquals("돼지고기 김치찌개", text.text)
        val span = text.spanStyles.single()
        assertEquals(5, span.start)
        assertEquals(7, span.end)
        assertEquals(blue, span.item.color)
        assertEquals("검색어가 없으면 칠하지 않는다", 0, highlighted("김치전", "", blue).spanStyles.size)
    }

    private fun results(
        foods: List<Food>,
        total: Long,
    ) = FoodSearchUiState(keyword = "김치", searchedKeyword = "김치", foods = foods, totalCount = total)
}
