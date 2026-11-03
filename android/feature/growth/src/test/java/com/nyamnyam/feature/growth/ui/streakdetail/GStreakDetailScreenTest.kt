package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class GStreakDetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val milestones =
        listOf(3, 7, 30, 100).mapIndexed { index, days ->
            BadgeItem(
                code = "DIET_$days",
                name = "식단 ${days}일",
                earnedOn = if (index < 2) LocalDate.of(2026, 10, 21) else null,
                remainingDays = if (index < 2) null else days - 7,
                top = index == 3,
                category = "DIET",
            )
        }
    private val content = GrowthSamples.ongoing.toDetailContent().copy(dietMilestones = milestones)

    @Test
    fun dietTabShowsAllMilestones() {
        showScreen()

        composeRule.onNodeWithText("식단 마일스톤").performScrollTo().assertIsDisplayed()
        milestones.forEach { badge ->
            composeRule
                .onNodeWithContentDescription(BadgeTexts.description(badge, withDate = true))
                .performScrollTo()
                .assertIsDisplayed()
        }
        composeRule.onAllNodesWithContentDescription("받았어요", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("일 남았어요", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithText("다음 뱃지", substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("최고 기록 ${content.dietBest}일").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("운동 스트릭 ${content.workoutCurrent}주").assertIsDisplayed()
    }

    @Test
    fun workoutTabHidesDietMilestones() {
        showScreen()
        composeRule.onNodeWithText(StreakType.WORKOUT.label).performClick()

        composeRule.onAllNodesWithText("식단 마일스톤").assertCountEquals(0)
        milestones.forEach { badge ->
            composeRule.onAllNodesWithContentDescription(BadgeTexts.description(badge, withDate = true)).assertCountEquals(0)
        }
        composeRule.onNodeWithText("최고 기록 ${content.workoutBest}주").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("식단 스트릭 ${content.dietCurrent}일").assertIsDisplayed()
    }

    @Test
    fun milestoneCellsKeepAccessibilityDescription() {
        showScreen()

        milestones.forEach { badge ->
            composeRule.onAllNodesWithContentDescription(BadgeTexts.description(badge, withDate = true)).assertCountEquals(1)
            composeRule.onAllNodesWithText(badge.name).assertCountEquals(0)
        }
        composeRule.onAllNodesWithContentDescription("10월 21일에 받았어요", substring = true).assertCountEquals(2)
    }

    private fun showScreen() {
        composeRule.setContent {
            var selected by remember { mutableStateOf(StreakType.DIET) }
            GTheme {
                GStreakDetailScreen(StreakDetailUiState(false, content), selected, { selected = it }, {}, {})
            }
        }
    }
}
