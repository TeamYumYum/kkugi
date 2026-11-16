package com.nyamnyam.feature.workout.ui.g

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GConfirmSheet
import com.nyamnyam.designsystem.g.GHalfGauge
import com.nyamnyam.designsystem.g.GNumberedHeading
import com.nyamnyam.designsystem.g.GProgressCells
import com.nyamnyam.designsystem.g.GSegmented
import com.nyamnyam.designsystem.g.GSwipeRow
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GToastHost
import com.nyamnyam.designsystem.g.GToastState
import com.nyamnyam.designsystem.g.GWeekMark
import com.nyamnyam.designsystem.g.GWeekMarkState
import com.nyamnyam.designsystem.g.GWeekMarks
import com.nyamnyam.designsystem.g.GWheelPicker
import com.nyamnyam.designsystem.g.G_DESIGN_SCALE
import com.nyamnyam.designsystem.g.G_TOAST_DURATION_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * 운동 화면 개편용 G 공통 부품(S15P31E101-640). `:designsystem`에는 테스트 의존성이 없어 사용처인 이 모듈에서 검증한다.
 * 크기 비교는 GTheme이 dp를 [G_DESIGN_SCALE]배로 키우므로 바깥 dp로 환산한다.
 */
@RunWith(RobolectricTestRunner::class)
class GWorkoutDesignSystemTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val weights = listOf("80", "82.5", "85")

    private fun SemanticsNodeInteraction.customAction(label: String): (() -> Boolean)? =
        fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            ?.firstOrNull { it.label == label }
            ?.action

    @Test
    fun wheelExposesValueAndAdjustsWithActions() {
        val changes = mutableListOf<Int>()
        composeRule.setContent {
            GTheme { GWheelPicker(weights, 1, { changes += it }, "무게", Modifier.width(72.dp), unit = "kg") }
        }
        val wheel = composeRule.onNodeWithContentDescription("무게")
        wheel.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "82.5kg"))
        wheel.assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(1f, 0f..2f, 1)))
        // 직접 입력이 없어도 휠 전체가 보조기술 초점 하나다(F1)
        assertTrue(wheel.fetchSemanticsNode().config.isMergingSemanticsOfDescendants)
        composeRule.runOnIdle {
            assertTrue(wheel.customAction("올리기")!!.invoke())
            assertTrue(wheel.customAction("내리기")!!.invoke())
        }
        assertEquals(listOf(2, 0), changes)
    }

    @Test
    fun wheelClampsAtEnds() {
        val changes = mutableListOf<Int>()
        composeRule.setContent {
            GTheme { GWheelPicker(weights, 2, { changes += it }, "무게", Modifier.width(72.dp), unit = "kg") }
        }
        val wheel = composeRule.onNodeWithContentDescription("무게")
        composeRule.runOnIdle {
            assertEquals(null, wheel.customAction("올리기"))
            val setProgress = wheel.fetchSemanticsNode().config[SemanticsActions.SetProgress].action!!
            assertFalse(setProgress(99f))
            assertTrue(setProgress(0f))
        }
        // 범위 조절은 목표와 상관없이 방향으로 한 칸만 옮긴다(F2)
        assertEquals(listOf(1), changes)
    }

    @Test
    fun wheelWithTwoValuesMovesBySmallProgressSteps() {
        val changes = mutableListOf<Int>()
        composeRule.setContent {
            GTheme { GWheelPicker(listOf("오전", "오후"), 0, { changes += it }, "시간대", Modifier.width(72.dp)) }
        }
        val wheel = composeRule.onNodeWithContentDescription("시간대")
        composeRule.runOnIdle {
            // 단계가 0이면 보조기술은 범위의 1/20(0.05)만 올린다
            val setProgress = wheel.fetchSemanticsNode().config[SemanticsActions.SetProgress].action!!
            assertTrue(setProgress(0.05f))
        }
        assertEquals(listOf(1), changes)
    }

    @Test
    fun wheelSwipeSelectsNextValue() {
        val values = (1..30).map { it.toString() }
        var selected by mutableIntStateOf(0)
        composeRule.setContent {
            GTheme { GWheelPicker(values, selected, { selected = it }, "횟수", Modifier.width(72.dp).testTag("wheel"), unit = "회") }
        }
        val reports = mutableListOf<Int>()
        composeRule.onNodeWithTag("wheel").performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue("휠을 위로 밀면 더 큰 값을 고른다: $selected", selected > 0)
        reports += selected
        // 멈춘 자리가 항목 경계에 맞았으면 다시 굴러가거나 다른 값을 알리지 않는다(F8)
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertEquals(reports.single(), selected)
        composeRule
            .onNodeWithContentDescription("횟수")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, values[selected] + "회"))
    }

    @Test
    fun wheelTapOpensDirectInput() {
        val inputs = mutableListOf<String>()
        composeRule.setContent {
            GTheme {
                GWheelPicker(weights, 1, {}, "무게", Modifier.width(72.dp).testTag("wheel"), unit = "kg", onDirectInput = { inputs += it })
            }
        }
        composeRule.onNodeWithTag("wheel").performClick()
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed().performTextReplacement("90")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        assertEquals(listOf("90"), inputs)
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun wheelFollowsExternalSelection() {
        val values = (0..20).map { it.toString() }
        var selected by mutableIntStateOf(0)
        val reports = mutableListOf<Int>()
        composeRule.setContent {
            GTheme {
                GWheelPicker(values, selected, {
                    reports += it
                    selected = it
                }, "횟수", Modifier.width(72.dp), unit = "회")
            }
        }
        composeRule.runOnIdle { selected = 5 }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription("횟수")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "5회"))
        // 휠이 5에 정확히 멈췄으면 멈춘 뒤 다른 값을 알리지 않는다
        assertEquals(emptyList<Int>(), reports)
    }

    @Test
    fun wheelMovesToValueAfterDirectInput() {
        var selected by mutableIntStateOf(1)
        val reports = mutableListOf<Int>()
        composeRule.setContent {
            GTheme {
                GWheelPicker(
                    weights,
                    selected,
                    {
                        reports += it
                        selected = it
                    },
                    "무게",
                    Modifier.width(72.dp).testTag("wheel"),
                    unit = "kg",
                    onDirectInput = { text -> selected = weights.indexOf(text) },
                )
            }
        }
        composeRule.onNodeWithTag("wheel").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("85")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription("무게")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "85kg"))
        assertEquals(2, selected)
        assertEquals(emptyList<Int>(), reports)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun wheelBackCancelsDirectInput() {
        val inputs = mutableListOf<String>()
        composeRule.setContent {
            GTheme {
                GWheelPicker(weights, 1, {}, "무게", Modifier.width(72.dp).testTag("wheel"), unit = "kg", onDirectInput = { inputs += it })
            }
        }
        composeRule.onNodeWithTag("wheel").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("90")
        composeRule.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Back) }
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(emptyList<String>(), inputs)
        composeRule
            .onNodeWithContentDescription("무게")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "82.5kg"))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun wheelGrowsWithLargeFont() {
        val values = listOf("80", "182.5", "185")
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                GTheme {
                    Column {
                        GWheelPicker(values, 1, {}, "큰 글씨", Modifier.width(72.dp).testTag("large"), unit = "kg")
                    }
                }
            }
        }
        val large = composeRule.onNodeWithTag("large").fetchSemanticsNode().size
        // 시안 폭 72·높이 104로는 1.3배 글자 "182.5"가 잘린다. 부품이 가장 긴 값과 줄 높이만큼 넓히고 키운다(F6)
        assertTrue("폭 ${large.width}", large.width > (72 * G_DESIGN_SCALE).toInt())
        assertTrue("높이 ${large.height}", large.height > (104 * G_DESIGN_SCALE).toInt())
    }

    @Test
    fun halfGaugeReportsProgressAndSize() {
        composeRule.setContent { GTheme { GHalfGauge(2f / 3f, Modifier.testTag("gauge")) } }
        composeRule
            .onNodeWithTag("gauge")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(2f / 3f, 0f..1f)))
            .assertWidthIsEqualTo(124.dp)
            .assertHeightIsEqualTo(68.5.dp)
    }

    @Test
    fun segmentedSelectsOption() {
        val picks = mutableListOf<Float>()
        composeRule.setContent {
            GTheme { GSegmented(listOf(1.25f, 2.5f, 5f, 10f), 2.5f, { picks += it }) { "${it.toString().removeSuffix(".0")}kg" } }
        }
        composeRule.onNodeWithText("2.5kg").assertIsSelected()
        composeRule.onNodeWithText("5kg").performClick()
        composeRule.onNodeWithText("2.5kg").performClick()
        assertEquals(listOf(5f), picks)
    }

    @Test
    fun swipeRowRevealsDeleteAndAccessibilityAction() {
        var deleted = 0
        composeRule.setContent {
            GTheme {
                GSwipeRow(onDelete = { deleted++ }, Modifier.fillMaxWidth().testTag("row")) {
                    Box(Modifier.fillMaxWidth().height(36.dp)) { GText("3세트 82.5kg × 8회") }
                }
            }
        }
        composeRule.onNodeWithContentDescription("삭제").assertDoesNotExist()
        composeRule.onNodeWithTag("row").performTouchInput { swipeLeft() }
        composeRule.onNodeWithContentDescription("삭제").assertIsDisplayed().performClick()
        assertEquals(1, deleted)
        // TalkBack이 초점을 두는 병합 노드(줄 글자를 담은 노드)에 삭제 작업이 있어야 한다(F1)
        val row = composeRule.onNodeWithText("3세트 82.5kg × 8회")
        composeRule.runOnIdle { assertTrue(row.customAction("삭제")!!.invoke()) }
        assertEquals(2, deleted)
    }

    /** S15P31E101-740: 밀다가 손을 떼면 반쯤 밀린 채 멈추지 않고 닫히거나 휴지통이 다 드러난다 */
    @Test
    fun swipeRowSettlesClosedOrOpenAfterRelease() {
        composeRule.setContent {
            GTheme {
                GSwipeRow(onDelete = {}, Modifier.fillMaxWidth().testTag("row")) {
                    Box(Modifier.fillMaxWidth().height(36.dp).testTag("content"))
                }
            }
        }
        val closed = composeRule.onNodeWithTag("content", useUnmergedTree = true).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag("row").performTouchInput { swipeLeft(centerX, centerX - 20.dp.toPx()) }
        composeRule.waitForIdle()
        assertEquals(closed, composeRule.onNodeWithTag("content", useUnmergedTree = true).getUnclippedBoundsInRoot())
        composeRule.onNodeWithContentDescription("삭제").assertDoesNotExist()

        composeRule.onNodeWithTag("row").performTouchInput { swipeLeft(centerX, left) }
        composeRule.waitForIdle()
        val trash = composeRule.onNodeWithContentDescription("삭제").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(trash.left, composeRule.onNodeWithTag("content", useUnmergedTree = true).getUnclippedBoundsInRoot().right)
    }

    @Test
    fun toastShowsThenHides() {
        val state = GToastState()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { GTheme { GToastHost(state) } }
        composeRule.runOnIdle { state.show("벤치프레스 5세트를 마쳤어요") }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule
            .onNodeWithText("벤치프레스 5세트를 마쳤어요", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
            .assertExists()
        composeRule.mainClock.advanceTimeBy(G_TOAST_DURATION_MS + 1_000)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("벤치프레스 5세트를 마쳤어요", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(null, state.current)
    }

    @Test
    fun confirmDialogButtonsCallBack() {
        var confirmed = 0
        var dismissed = 0
        composeRule.setContent {
            GTheme {
                GConfirmDialog(
                    title = "운동을 끝낼까요?",
                    message = "끝낸 2세트까지만 기록해요.",
                    confirmLabel = "끝내기",
                    onConfirm = { confirmed++ },
                    dismissLabel = "계속하기",
                    onDismiss = { dismissed++ },
                )
            }
        }
        composeRule.onNodeWithText("운동을 끝낼까요?").assertIsDisplayed().assert(isHeading())
        composeRule.onNodeWithText("끝낸 2세트까지만 기록해요.").assertIsDisplayed()
        composeRule.onNodeWithText("끝내기").performClick()
        composeRule.onNodeWithText("계속하기").performClick()
        assertEquals(1, confirmed)
        assertEquals(1, dismissed)
    }

    /** 플랜 S15P31E101-667 T1. 확인 창 제목과 본문은 어절 단위로 줄을 바꾼다(한국어 고정) */
    @Test
    fun confirmDialogTextWrapsByWord() {
        val message = "끝낸 2세트를 포함해 이 운동의 기록이 모두 사라지고 되돌릴 수 없어요."
        composeRule.setContent {
            GTheme {
                GConfirmDialog(
                    title = "운동을 취소할까요?",
                    message = message,
                    confirmLabel = "기록 버리기",
                    onConfirm = {},
                    dismissLabel = "계속하기",
                    onDismiss = {},
                )
            }
        }
        listOf("운동을 취소할까요?", message).forEach { text ->
            val style = textLayoutOf(text).layoutInput.style
            assertEquals(text, LineBreak.WordBreak.Phrase, style.lineBreak.wordBreak)
            assertEquals(text, LocaleList("ko-KR"), style.localeList)
        }
    }

    private fun textLayoutOf(text: String): TextLayoutResult {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }

    @Test
    fun confirmSheetButtonsCallBack() {
        var confirmed = 0
        var dismissed = 0
        var open by mutableStateOf(true)
        composeRule.setContent {
            GTheme {
                if (open) {
                    GConfirmSheet(
                        title = "운동을 끝낼까요?",
                        message = "끝낸 2세트까지만 기록해요.",
                        confirmLabel = "끝내기",
                        onConfirm = { confirmed++ },
                        dismissLabel = "계속하기",
                        onDismiss = {
                            dismissed++
                            open = false
                        },
                    )
                }
            }
        }
        composeRule.onNodeWithText("운동을 끝낼까요?").assert(isHeading())
        composeRule.onNodeWithText("끝내기").performClick()
        assertEquals(1, confirmed)
        composeRule.onNodeWithText("계속하기").performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
        assertFalse(open)
    }

    @Test
    fun numberedHeadingIsHeading() {
        composeRule.setContent { GTheme { GNumberedHeading("01", "오늘", trailing = "오후 7:00 예정") } }
        composeRule.onNode(isHeading()).assertIsDisplayed()
        listOf("01", "오늘", "오후 7:00 예정").forEach {
            composeRule.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun progressCellsDescribeCount() {
        composeRule.setContent {
            GTheme {
                androidx.compose.foundation.layout.Column {
                    GProgressCells(4, 1, contentDescription = "4종목 중 1종목")
                    GProgressCells(4, 0, Modifier.testTag("hidden"))
                }
            }
        }
        composeRule.onNodeWithContentDescription("4종목 중 1종목").assertIsDisplayed()
        composeRule
            .onNodeWithTag("hidden")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    @Test
    fun weekMarksDescribeStates() {
        composeRule.setContent {
            GTheme {
                GWeekMarks(
                    listOf(
                        GWeekMark("9/29", GWeekMarkState.Empty),
                        GWeekMark("10/6", GWeekMarkState.Done),
                        GWeekMark("10/27", GWeekMarkState.Current),
                    ),
                )
            }
        }
        listOf("9/29 미완료", "10/6 완료", "10/27 완료, 이번 주").forEach {
            composeRule.onNodeWithContentDescription(it).assertIsDisplayed()
        }
    }
}
