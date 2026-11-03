package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GBadgeCollectionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun serverBadgesAndRetry() {
        val badges = GrowthSamples.ongoing.toBadges()
        var refreshed = 0
        composeRule.setContent {
            GTheme {
                GBadgeCollectionScreen(BadgeCollectionUiState(false, badges, true), {}, { refreshed++ })
            }
        }
        badges.forEach { composeRule.onAllNodesWithContentDescription(BadgeTexts.description(it, withDate = true)).assertCountEquals(1) }
        composeRule.onNodeWithText("다시 시도").performScrollTo().performClick()
        assertEquals(1, refreshed)
    }

    @Test
    fun emptyAndFailureStates() {
        var state by mutableStateOf(BadgeCollectionUiState(isLoading = false, badges = emptyList()))
        var refreshed = 0
        composeRule.setContent {
            GTheme { GBadgeCollectionScreen(state, {}, { refreshed++ }) }
        }
        composeRule.onNodeWithText(BadgeTexts.COLLECTION_EMPTY).assertIsDisplayed()
        composeRule.runOnIdle { state = BadgeCollectionUiState(isLoading = false, hasError = true) }
        composeRule.onNodeWithText("뱃지를 불러오지 못했어요.").assertIsDisplayed()
        composeRule.onNodeWithText("다시 시도").performClick()
        assertEquals(1, refreshed)
    }
}
