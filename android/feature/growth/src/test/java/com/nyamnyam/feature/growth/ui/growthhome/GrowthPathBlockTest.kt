package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GColors
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
            assertEquals(StreakMark.WORKOUT, normal.icon)
            assertEquals(StreakMark.WORKOUT, goal.icon)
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
        val node = composeRule.onNodeWithContentDescription("10/21 수, 식단 미달성, 덤벨 운동 기록")
        node.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected)).performClick()
        node.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
        composeRule.runOnIdle { assertEquals(1, clicks) }
    }

    // 점토 블럭 색 규칙(S15P31E101 정원 길). 색 번호가 아니라 "같다·다르다"를 지킨다(리뷰 F2)
    @Test
    fun unmarkedDaysLookDifferentFromMarkedDays() =
        checkStyles { styles, _ ->
            val plain = listOf(BlockKind.MISSED, BlockKind.UNKNOWN).map { styles.getValue(it to WorkoutBlockMark.NONE) }
            val marked =
                listOf(
                    BlockKind.DONE to WorkoutBlockMark.NONE,
                    BlockKind.DONE to WorkoutBlockMark.RECORDED,
                    BlockKind.MISSED to WorkoutBlockMark.RECORDED,
                    BlockKind.UNKNOWN to WorkoutBlockMark.RECORDED,
                ).map { styles.getValue(it) }
            // 미달과 판정 없음은 모양이 같고 날짜 설명으로만 구분한다
            plain.forEach {
                assertEquals(ClayLook.PLAIN, it.look)
                assertEquals(plain.first().face, it.face)
            }
            marked.forEach {
                assertEquals(ClayLook.BLUE, it.look)
                assertEquals(marked.first().face, it.face)
                assertNotEquals(plain.first().face, it.face)
                assertNotEquals(plain.first().side, it.side)
            }
        }

    @Test
    fun todayLooksDifferentFromEveryOtherDay() =
        checkStyles { styles, _ ->
            val others = styles.filterKeys { (kind, workout) -> kind != BlockKind.TODAY || workout == WorkoutBlockMark.WEEKLY_GOAL }.values
            listOf(WorkoutBlockMark.NONE, WorkoutBlockMark.RECORDED).forEach { workout ->
                val today = styles.getValue(BlockKind.TODAY to workout)
                assertEquals(ClayLook.TODAY, today.look)
                others.forEach { assertNotEquals(it.face, today.face) }
            }
        }

    @Test
    fun dietAndWorkoutChooseForkDumbbellOrCrossedMark() =
        checkStyles { styles, _ ->
            assertEquals(StreakMark.DIET, styles.getValue(BlockKind.DONE to WorkoutBlockMark.NONE).icon)
            assertEquals(StreakMark.BOTH, styles.getValue(BlockKind.DONE to WorkoutBlockMark.RECORDED).icon)
            listOf(BlockKind.MISSED, BlockKind.UNKNOWN, BlockKind.TODAY).forEach { kind ->
                assertEquals(StreakMark.NONE, styles.getValue(kind to WorkoutBlockMark.NONE).icon)
                assertEquals(StreakMark.WORKOUT, styles.getValue(kind to WorkoutBlockMark.RECORDED).icon)
            }
        }

    @Test
    fun weeklyGoalIsGoldForEveryDietResultAndCombinesDietMark() =
        checkStyles { styles, _ ->
            val gold = BlockKind.entries.map { styles.getValue(it to WorkoutBlockMark.WEEKLY_GOAL) }
            val others = styles.filterKeys { it.second != WorkoutBlockMark.WEEKLY_GOAL }.values
            BlockKind.entries.zip(gold).forEach { (kind, style) ->
                // 오늘이라도 주간 목표를 채웠으면 금색이다
                assertEquals(ClayLook.GOLD, style.look)
                assertEquals(gold.first().face, style.face)
                assertEquals(if (kind == BlockKind.DONE) StreakMark.BOTH else StreakMark.WORKOUT, style.icon)
                others.forEach {
                    assertNotEquals(it.face, style.face)
                    assertNotEquals(it.side, style.side)
                    assertNotEquals(it.iconTint, style.iconTint)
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
                WorkoutBlockMark.RECORDED to "덤벨 운동 기록",
                WorkoutBlockMark.WEEKLY_GOAL to "황금 블럭, 주간 운동 목표 달성",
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
