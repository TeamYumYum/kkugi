package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@OptIn(ExperimentalTestApi::class)
class MealTimeSheetTest {
    @get:Rule val composeRule = createComposeRule()
    private val now = LocalDateTime.of(2026, 11, 16, 9, 46)
    private val applied = mutableListOf<Pair<MealType, String>>()
    private lateinit var fieldDensity: Density
    private val field get() = composeRule.onNodeWithContentDescription("먹은 시각")

    private fun isTimeValid(input: String): Boolean {
        val time = parseMealTime(input) ?: return false
        return validMealDateTime(now.toLocalDate().atTime(time), now)
    }

    private fun setSheet(input: String = "") {
        composeRule.setContent {
            GTheme {
                fieldDensity = LocalDensity.current
                MealTimeSheet(MealType.BREAKFAST, input, ::isTimeValid, { type, time -> applied += type to time }, {})
            }
        }
    }

    @Test
    fun fieldKeepsCommonHeightAndPaddingWhenFocusedAndInvalid() {
        setSheet("09:41")
        val initial = field.getUnclippedBoundsInRoot()

        fun assertFieldGeometry() {
            field.assertHeightIsAtLeast(48.dp)
            val bounds = field.getUnclippedBoundsInRoot()
            assertEquals((initial.right - initial.left).value, (bounds.right - bounds.left).value, 0.5f)
            assertEquals((initial.bottom - initial.top).value, (bounds.bottom - bounds.top).value, 0.5f)
            val layouts = mutableListOf<TextLayoutResult>()
            field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val textHeight =
                with(fieldDensity) {
                    layouts
                        .single()
                        .size.height
                        .toDp()
                }
            // 글자와 칸의 픽셀 반올림 오차만 허용한다.
            assertEquals("입력 칸의 세로 여백이 12dp와 다르다", 24f, (bounds.bottom - bounds.top - textHeight).value, 1f)
        }
        assertFieldGeometry()
        field.performClick()
        assertFieldGeometry()
        field.performTextReplacement("25:59")
        assertFieldGeometry()
        val hint = composeRule.onNodeWithText("00:00~23:59 사이의 시각을 입력해 주세요").getUnclippedBoundsInRoot()
        assertTrue("오류 문구가 입력 칸 안에 들어갔다", hint.top >= field.getUnclippedBoundsInRoot().bottom)
    }

    @Test
    fun sequentialDigitsKeepOrderAndCursorAtEnd() {
        setSheet()
        listOf("2" to "2", "3" to "23", "5" to "23:5", "9" to "23:59").forEach { (digit, expected) ->
            field.performTextInput(digit)
            assertEquals(expected, field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            assertEquals(TextRange(expected.length), field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        }
    }

    @Test
    fun backspaceRemovesDigitAndColonWithoutMovingCursorInside() {
        setSheet("19:3")
        field.performClick()
        listOf("19", "1", "").forEach { expected ->
            field.performKeyInput { pressKey(Key.Backspace) }
            assertEquals(expected, field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            assertEquals(TextRange(expected.length), field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        }
    }

    @Test
    fun initialTimeHasCursorAtEnd() {
        setSheet("09:41")
        assertEquals("09:41", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertEquals(TextRange(5), field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    }

    @Test
    fun restorationKeepsFormattedTimeAndCursor() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            GTheme { MealTimeSheet(MealType.BREAKFAST, "", ::isTimeValid, { _, _ -> }, {}) }
        }
        "235".forEach { field.performTextInput(it.toString()) }
        restoration.emulateSavedInstanceStateRestore()
        field.performTextInput("9")
        assertEquals("23:59", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertEquals(TextRange(5), field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    }

    @Test
    fun futureTimeShowsAllowedRangeAndCannotApply() {
        setSheet("23:59")
        composeRule.onNodeWithText("오늘 00:00부터 지금까지의 시각을 입력해 주세요").assertIsDisplayed()
        composeRule.onNodeWithText("적용").assertIsNotEnabled()
    }

    @Test
    fun nonexistentHourAndMinuteShowClockRangeAndCannotApply() {
        setSheet("25:59")
        listOf("25:59", "12:75").forEach { input ->
            field.performTextReplacement(input)
            composeRule.onNodeWithText("00:00~23:59 사이의 시각을 입력해 주세요").assertIsDisplayed()
            composeRule.onNodeWithText("적용").assertIsNotEnabled()
        }
    }

    @Test
    fun incompleteTimeShowsCompletionHintAndCannotApply() {
        setSheet("19:3")
        composeRule.onNodeWithText("시각을 네 자리로 끝까지 입력해 주세요").assertIsDisplayed()
        composeRule.onNodeWithText("적용").assertIsNotEnabled()
    }

    @Test
    fun clearingTimeHidesErrorAndCannotApply() {
        setSheet("19:3")
        field.performTextReplacement("")
        composeRule.onNodeWithText("시각을 네 자리로 끝까지 입력해 주세요").assertDoesNotExist()
        composeRule.onNodeWithText("00:00~23:59 사이의 시각을 입력해 주세요").assertDoesNotExist()
        composeRule.onNodeWithText("오늘 00:00부터 지금까지의 시각을 입력해 주세요").assertDoesNotExist()
        composeRule.onNodeWithText("적용").assertIsNotEnabled()
    }

    @Test
    fun midnightAndCurrentMinuteAreAllowedAndCorrectionClearsError() {
        setSheet("23:59")
        listOf("00:00", "09:46").forEach { input ->
            field.performTextReplacement(input)
            composeRule.onNodeWithText("오늘 00:00부터 지금까지의 시각을 입력해 주세요").assertDoesNotExist()
            composeRule.onNodeWithText("적용").assertIsEnabled()
        }
        composeRule.onNodeWithText("점심").performClick()
        composeRule.onNodeWithText("적용").performClick()
        assertEquals(listOf(MealType.LUNCH to "09:46"), applied)
    }
}
