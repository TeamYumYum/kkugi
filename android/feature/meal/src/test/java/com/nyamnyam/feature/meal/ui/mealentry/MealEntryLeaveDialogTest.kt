package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository
import com.nyamnyam.feature.meal.data.model.FoodPage
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 사진 없는 기록에서 저장 응답이 끊긴 뒤 떠나려 할 때의 물음(S15P31E101-729) */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealEntryLeaveDialogTest {
    @get:Rule val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    // S15P31E101-729 T5. 저장 응답이 끊긴 뒤 뒤로 가기를 누르면 이미 저장됐을 수 있다고 묻고, `나가기`를 눌러야 떠난다
    @Test
    fun replyLostSaveShowsLeaveDialog() {
        val viewModel = MealEntryViewModel(ReplyLostSaveRepository(lostReplies = 1))
        val searchViewModel = FoodSearchViewModel(FakeFoodSearchRepository { _, page -> FoodPage(emptyList(), page, 0) })
        composeRule.setContent {
            PrefilledMealEntryRoute(
                food = MealEntryFood("catalog:1", 1, "김밥"),
                grams = 250,
                onBack = { calls += "back" },
                onDone = { calls += "done" },
                viewModel = viewModel,
                foodSearchViewModel = searchViewModel,
            )
        }

        composeRule.onNodeWithText("저장하기").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("뒤로").performClick()

        composeRule.onNodeWithText("저장됐는지 확인하지 못했어요").assertExists()
        assertEquals("묻는 동안은 떠나지 않는다", emptyList<String>(), calls)
        composeRule.onNodeWithText("나가기").performClick()
        assertEquals(listOf("back"), calls)
    }
}
