package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.feature.meal.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MealHomeScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun searchEntryCallsCallback() {
        var opened = 0
        composeRule.setContent {
            MealHomeScreen(
                uiState = MealHomeUiState(),
                onRefresh = {},
                onSearchFoods = { opened++ },
            )
        }

        val label = RuntimeEnvironment.getApplication().getString(R.string.meal_home_search_entry)
        composeRule.onNodeWithText(label).performClick()
        assertEquals(1, opened)
    }
}
