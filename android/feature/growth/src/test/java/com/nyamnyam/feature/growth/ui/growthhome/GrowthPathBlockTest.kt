package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class GrowthPathBlockTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun workoutBlocksUseDumbbellsAndOnlyGoalIsGold() {
        val block = PathBlock(LocalDate.of(2026, 10, 21), BlockKind.MISSED, WorkoutBlockMark.RECORDED)
        lateinit var normal: PathBlockStyle
        lateinit var goal: PathBlockStyle
        composeRule.setContent {
            KkugiTheme {
                normal = pathBlockStyle(block)
                goal = pathBlockStyle(block.copy(workout = WorkoutBlockMark.WEEKLY_GOAL))
                GrowthPathBlock(block, onClick = {})
            }
        }
        composeRule.runOnIdle {
            assertEquals(KkugiIcons.dumbbellFill, normal.icon)
            assertEquals(KkugiIcons.dumbbellFill, goal.icon)
            assertEquals(Color(0xFFFF812C), normal.face)
            assertEquals(Color(0xFFF6D745), goal.face)
            assertEquals(Color(0xFFD3A225), goal.side)
        }
    }

    @Test
    fun selectionKeepsMealDescriptionWithoutSelectionDecoration() {
        val block = PathBlock(LocalDate.of(2026, 10, 21), BlockKind.MISSED, WorkoutBlockMark.RECORDED)
        var clicks = 0
        composeRule.setContent { KkugiTheme { GrowthPathBlock(block, onClick = { clicks++ }) } }
        val node = composeRule.onNodeWithContentDescription("10/21 수, 식단 미달성, 일반 운동 블럭, 덤벨 운동 기록")
        node.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected)).performClick()
        node.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
        composeRule.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun missedAndUnknownHaveDifferentFaces() {
        val block = PathBlock(LocalDate.of(2026, 10, 21), BlockKind.MISSED)
        lateinit var missed: PathBlockStyle
        lateinit var unknown: PathBlockStyle
        composeRule.setContent {
            KkugiTheme {
                missed = pathBlockStyle(block)
                unknown = pathBlockStyle(block.copy(kind = BlockKind.UNKNOWN))
                GrowthPathBlock(block, onClick = {})
            }
        }
        composeRule.runOnIdle {
            assertEquals(KkugiIcons.xmark, missed.icon)
            assertEquals(0.4f, missed.iconTint.alpha, 0.01f)
            assertNull(missed.outline)
            assertNull(unknown.icon)
            assertNotNull(unknown.outline)
        }
        composeRule.onNodeWithContentDescription("10/21 수, 식단 미달성, 운동 표시 없음").assertExists()
    }
}
