package com.nyamnyam.feature.growth.ui.sample

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GrowthPathPreviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun weeklyGoalChangesOnlyFridayBlock() {
        composeRule.setContent { KkugiTheme { GrowthPathPreview() } }
        composeRule.onNodeWithContentDescription("10/23 금, 식단 판정 전, 황금 운동 블럭, 주간 운동 목표 달성").assertExists()
        composeRule.onAllNodesWithContentDescription("황금 운동 블럭", substring = true).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("일반 운동 블럭", substring = true).assertCountEquals(2)
        composeRule.onNodeWithText("달성 전 (2/3)").performClick()
        composeRule.onAllNodesWithContentDescription("황금 운동 블럭", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("일반 운동 블럭", substring = true).assertCountEquals(2)
        composeRule.onNodeWithContentDescription("10/23 금, 식단 판정 전, 운동 표시 없음").assertExists()
    }

    @Test
    fun missedDayIsDifferentFromUnknownDays() {
        composeRule.setContent { KkugiTheme { GrowthPathPreview() } }
        composeRule.onAllNodesWithContentDescription("식단 미달성", substring = true).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("식단 판정 없음", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("블럭 사이 점 연결").assertCountEquals(6)
    }
}
