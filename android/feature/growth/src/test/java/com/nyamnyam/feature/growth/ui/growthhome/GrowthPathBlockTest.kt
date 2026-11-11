package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GColors
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
            // 색 번호가 아니라 "둘이 다르다"를 지킨다. 값을 적어 두면 색을 바꿀 때마다 의도와 무관하게 깨진다(리뷰 F2)
            assertNotEquals(normal.face, goal.face)
            assertNotEquals(normal.side, goal.side)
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

    // 판정 없는 날은 미달성인 날과 면 색으로 구별한다.
    @Test
    fun missedAndUnknownFacesDiffer() {
        val missed = PathBlock(LocalDate.of(2026, 10, 21), BlockKind.MISSED)
        lateinit var missedStyle: PathBlockStyle
        lateinit var unknownStyle: PathBlockStyle
        composeRule.setContent {
            KkugiTheme {
                missedStyle = pathBlockStyle(missed)
                unknownStyle = pathBlockStyle(missed.copy(kind = BlockKind.UNKNOWN))
            }
        }
        composeRule.runOnIdle { assertNotEquals(missedStyle.face, unknownStyle.face) }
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
            assertNull(missed.icon)
            assertNull(missed.outline)
            assertNull(unknown.icon)
            assertNull(unknown.outline)
            assertNotEquals(missed.face, unknown.face)
        }
        composeRule.onNodeWithContentDescription("10/21 수, 식단 미달성, 운동 표시 없음").assertExists()
    }

    @Test
    fun `운동을_기록해도_식단_미달성이면_면이_회색이다`() =
        checkStyles { styles, colors ->
            val style = styles.getValue(BlockKind.MISSED to WorkoutBlockMark.RECORDED)
            assertEquals(colors.neutral, style.face)
            assertEquals(colors.line, style.side)
            assertEquals(KkugiIcons.dumbbellFill, style.icon)
        }

    @Test
    fun `운동을_기록해도_오늘이면_면이_연파랑이다`() =
        checkStyles { styles, colors ->
            val style = styles.getValue(BlockKind.TODAY to WorkoutBlockMark.RECORDED)
            assertEquals(colors.primarySoft, style.face)
            assertEquals(colors.primary, style.side)
            assertEquals(KkugiIcons.dumbbellFill, style.icon)
        }

    @Test
    fun `판정_없는_날과_미달성인_날의_색이_다르다`() =
        checkStyles { styles, colors ->
            listOf(WorkoutBlockMark.NONE, WorkoutBlockMark.RECORDED).forEach { workout ->
                val unknown = styles.getValue(BlockKind.UNKNOWN to workout)
                assertEquals(colors.primarySoft, unknown.face)
                assertEquals(colors.primary, unknown.side)
                assertNotEquals(styles.getValue(BlockKind.MISSED to workout).face, unknown.face)
            }
        }

    @Test
    fun `식단_달성이면_면이_진파랑이다`() =
        checkStyles { styles, colors ->
            listOf(WorkoutBlockMark.NONE, WorkoutBlockMark.RECORDED).forEach { workout ->
                val style = styles.getValue(BlockKind.DONE to workout)
                assertEquals(colors.primary, style.face)
                assertEquals(colors.primaryInk, style.side)
            }
            assertNull(styles.getValue(BlockKind.DONE to WorkoutBlockMark.NONE).icon)
            assertEquals(colors.surface, styles.getValue(BlockKind.DONE to WorkoutBlockMark.RECORDED).iconTint)
        }

    @Test
    fun `주간_목표를_채운_날은_황금_블럭과_덤벨을_유지한다`() =
        checkStyles { styles, _ ->
            BlockKind.entries.forEach { kind ->
                val style = styles.getValue(kind to WorkoutBlockMark.WEEKLY_GOAL)
                assertEquals(Color(0xFFF6D745), style.face)
                assertEquals(Color(0xFFD3A225), style.side)
                assertEquals(Color(0xFFE9C333), style.outline)
                assertEquals(Color(0xFFAC7711), style.iconTint)
                assertEquals(KkugiIcons.dumbbellFill, style.icon)
            }
        }

    @Test
    fun `블럭에_체크와_X_아이콘이_없다`() =
        checkStyles { styles, _ ->
            styles.forEach { (combination, style) ->
                assertNotEquals(KkugiIcons.checkmarkFat, style.icon)
                assertNotEquals(KkugiIcons.xmark, style.icon)
                if (combination.second != WorkoutBlockMark.NONE) {
                    assertEquals(KkugiIcons.dumbbellFill, style.icon)
                }
            }
        }

    @Test
    fun `운동을_기록하지_않으면_아이콘이_없다`() =
        checkStyles { styles, _ ->
            BlockKind.entries.forEach { kind -> assertNull(styles.getValue(kind to WorkoutBlockMark.NONE).icon) }
        }

    @Test
    fun `면이_연하면_덤벨이_진한_색이다`() =
        checkStyles { styles, colors ->
            listOf(BlockKind.MISSED, BlockKind.UNKNOWN, BlockKind.TODAY).forEach { kind ->
                val tint = styles.getValue(kind to WorkoutBlockMark.RECORDED).iconTint
                assertEquals(colors.primaryInk, tint)
                assertNotEquals(colors.surface, tint)
            }
        }

    @Test
    fun `사선_하이라이트는_황금_블럭에만_있다`() =
        checkStyles { styles, _ ->
            styles.forEach { (combination, style) ->
                assertEquals(combination.second == WorkoutBlockMark.WEEKLY_GOAL, style.hasHighlight)
                if (combination.second != WorkoutBlockMark.WEEKLY_GOAL) {
                    assertNull(style.outline)
                }
            }
        }

    @Test
    fun `블럭_설명은_식단_판정과_운동_표시를_함께_읽는다`() {
        val meals =
            mapOf(
                BlockKind.DONE to "식단 달성",
                BlockKind.MISSED to "식단 미달성",
                BlockKind.UNKNOWN to "식단 판정 없음",
                BlockKind.TODAY to "식단 판정 전",
            )
        val workouts =
            mapOf(
                WorkoutBlockMark.NONE to "운동 표시 없음",
                WorkoutBlockMark.RECORDED to "일반 운동 블럭, 덤벨 운동 기록",
                WorkoutBlockMark.WEEKLY_GOAL to "황금 운동 블럭, 주간 운동 목표 달성",
            )
        composeRule.setContent {
            KkugiTheme {
                Column {
                    meals.keys.forEach { kind ->
                        workouts.keys.forEach { workout ->
                            GrowthPathBlock(PathBlock(LocalDate.of(2026, 10, 21), kind, workout), onClick = {})
                        }
                    }
                }
            }
        }
        meals.forEach { (kind, meal) ->
            workouts.forEach { (workout, description) ->
                val block = PathBlock(LocalDate.of(2026, 10, 21), kind, workout)
                val expected = "10/21 수, $meal, $description"
                assertEquals(expected, GrowthHomeTexts.blockDescription(block))
                composeRule.onNodeWithContentDescription(expected).assertExists()
            }
        }
    }

    private fun checkStyles(assertions: (Map<Pair<BlockKind, WorkoutBlockMark>, PathBlockStyle>, GColors) -> Unit) {
        val styles = mutableMapOf<Pair<BlockKind, WorkoutBlockMark>, PathBlockStyle>()
        lateinit var colors: GColors
        composeRule.setContent {
            KkugiTheme {
                colors = GTheme.colors
                BlockKind.entries.forEach { kind ->
                    WorkoutBlockMark.entries.forEach { workout ->
                        styles[kind to workout] = pathBlockStyle(PathBlock(LocalDate.of(2026, 10, 21), kind, workout))
                    }
                }
            }
        }
        composeRule.runOnIdle { assertions(styles, colors) }
    }
}
