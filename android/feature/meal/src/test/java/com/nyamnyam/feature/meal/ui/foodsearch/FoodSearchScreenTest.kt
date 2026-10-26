package com.nyamnyam.feature.meal.ui.foodsearch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository.Companion.food
import com.nyamnyam.feature.meal.data.model.Food
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** 플랜 S15P31E101-236의 인수 테스트 T10-T14. 무상태 [FoodSearchScreen]을 Robolectric으로 그려 누르고 상태를 확인한다. */
@RunWith(RobolectricTestRunner::class)
class FoodSearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val gimbap = food(1, "김밥")
    private val kimchi = food(2, "김치")

    @Test
    fun resultsShowCountAndSelectedState() {
        setScreen(results(listOf(gimbap, kimchi)).copy(selectedFoods = listOf(gimbap)))

        composeRule.onNodeWithText(text(R.string.food_search_result_count, 2L)).assertExists()
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        composeRule.onNode(hasText("김밥", substring = true) and checkbox).assertIsOn()
        composeRule.onNode(hasText("김치", substring = true) and checkbox).assertIsOff()
        composeRule.onNodeWithText(text(R.string.food_search_selected_count, 1)).assertExists()
    }

    @Test
    fun tappingRowTogglesFood() {
        val toggled = mutableListOf<Food>()
        setScreen(results(listOf(gimbap, kimchi)), FoodSearchActions(onFoodToggled = { toggled += it }))

        composeRule.onNodeWithText("김치").performClick()

        assertEquals(listOf(kimchi), toggled)
    }

    @Test
    fun emptyResultShowsGuide() {
        setScreen(results(emptyList()))

        composeRule.onNodeWithText(text(R.string.food_search_no_results, "김")).assertExists()
        composeRule.onAllNodesWithText(text(R.string.food_search_result_count, 0L)).assertCountEquals(0)
    }

    @Test
    fun networkErrorShowsRetry() {
        var retried = 0
        setScreen(
            FoodSearchUiState(keyword = "김", failure = FoodSearchFailure(FoodSearchFailureReason.NETWORK, page = 0)),
            FoodSearchActions(onRetry = { retried++ }),
        )

        composeRule.onNodeWithText(text(R.string.food_search_network_failed)).assertExists()
        composeRule.onNodeWithText(text(R.string.food_search_retry)).performClick()

        assertEquals(1, retried)
    }

    @Test
    fun loadMoreButtonOnlyWhenMore() {
        var loaded = 0
        var state by mutableStateOf(results(listOf(gimbap)).copy(totalCount = 21))
        val actions = FoodSearchActions(onLoadMore = { loaded++ })
        composeRule.setContent { KkugiTheme { FoodSearchScreen(uiState = state, actions = actions) } }

        composeRule.onNodeWithText(text(R.string.food_search_load_more)).performScrollTo().performClick()
        assertEquals(1, loaded)

        state = results(listOf(gimbap))
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(text(R.string.food_search_load_more)).assertCountEquals(0)
    }

    @Test
    fun continueToMealEntry() {
        var continued = 0
        var state by mutableStateOf(results(listOf(gimbap, kimchi)))
        val actions =
            FoodSearchActions(
                onFoodToggled = { food -> state = state.copy(selectedFoods = state.selectedFoods + food) },
                onContinue = { continued++ },
            )
        composeRule.setContent { KkugiTheme { FoodSearchScreen(uiState = state, actions = actions) } }

        composeRule.onNodeWithText(text(R.string.food_search_direct_entry)).assertExists()
        composeRule.onNodeWithText(gimbap.name).performClick()
        composeRule.onNodeWithText(kimchi.name).performClick()
        composeRule.onNodeWithText(text(R.string.food_search_continue)).performClick()

        assertEquals(listOf(gimbap, kimchi), state.selectedFoods)
        assertEquals(1, continued)
    }

    @Test
    fun directEntryIsSecondary() {
        var directEntries = 0
        var state by mutableStateOf(results(emptyList()))
        val actions = FoodSearchActions(onDirectEntry = { directEntries++ })
        composeRule.setContent { KkugiTheme { FoodSearchScreen(uiState = state, actions = actions) } }
        composeRule.onAllNodesWithText(text(R.string.food_search_continue)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.food_search_direct_entry)).performClick()
        assertEquals(1, directEntries)

        state = FoodSearchUiState(failure = FoodSearchFailure(FoodSearchFailureReason.NETWORK, page = 0))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.food_search_direct_entry)).performClick()
        assertEquals(2, directEntries)
    }

    private fun setScreen(
        state: FoodSearchUiState,
        actions: FoodSearchActions = FoodSearchActions(),
    ) {
        composeRule.setContent { KkugiTheme { FoodSearchScreen(uiState = state, actions = actions) } }
    }

    private fun results(foods: List<Food>) =
        FoodSearchUiState(keyword = "김", searchedKeyword = "김", foods = foods, totalCount = foods.size.toLong())

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *args)
}
