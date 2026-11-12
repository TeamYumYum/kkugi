package com.nyamnyam.feature.growth.ui.sample

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GrowthSampleScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun presetsAndBadgeCountsCanBeSelected() {
        showSample()
        composeRule.onNodeWithContentDescription("식단 스트릭 7일째, 자세히 보기").assertExists()
        choose("시작 직후")
        composeRule.onNodeWithContentDescription("식단 스트릭 0일째, 자세히 보기").assertExists()
        choose("4개")
        composeRule.onNodeWithText(BadgeTexts.sectionTitle(4)).assertExists()
    }

    @Test
    fun detailsAndBadgesStayInsideSample() {
        showSample()
        composeRule.onNodeWithContentDescription("식단 스트릭 7일째, 자세히 보기").performScrollTo().performClick()
        composeRule.onAllNodesWithText("최고 기록").assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("뒤로")[0].performClick()
        composeRule.onNodeWithText(BadgeTexts.SECTION_LINK).performScrollTo().performClick()
        composeRule.onNodeWithText(BadgeTexts.COLLECTION_TITLE).assertExists()
        composeRule.onNodeWithText(BadgeTexts.sectionTitle(2)).assertExists()
        composeRule.onAllNodesWithContentDescription("뒤로")[0].performClick()
        composeRule.onNodeWithText("상태").assertExists()
    }

    @Test
    fun errorCanBeRetriedLocally() {
        showSample()
        choose("오류")
        composeRule.onNodeWithText("다시 시도").performClick()
        composeRule.onNodeWithContentDescription("식단 스트릭 7일째, 자세히 보기").assertExists()
    }

    @Test
    fun selectionSurvivesRecreation() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { KkugiTheme { GrowthSampleScreen(onBack = {}) } }
        choose("시작 직후")
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("시작 직후").assertIsSelected()
        composeRule.onNodeWithContentDescription("식단 스트릭 0일째, 자세히 보기").assertExists()
    }

    private fun showSample() {
        composeRule.setContent { KkugiTheme { GrowthSampleScreen(onBack = {}) } }
    }

    private fun choose(text: String) {
        composeRule.onNodeWithText(text).performScrollTo().performClick()
    }
}
