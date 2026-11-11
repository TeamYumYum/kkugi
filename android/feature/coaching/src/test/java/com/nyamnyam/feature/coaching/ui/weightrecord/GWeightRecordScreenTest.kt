package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.WeightRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class GWeightRecordScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private companion object {
        /** 앱바 최소 높이(터치 영역 48dp). 테스트는 밀도 1로 그리므로 px와 같다 */
        const val APP_BAR_HEIGHT_PX = 48f
    }

    @Test
    fun inputAndSaveAtLargeFont() {
        var typed = ""
        var saved = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                GTheme {
                    GWeightRecordScreen(
                        WeightRecordUiState(
                            status = WeightRecordStatus.LOADED,
                            value = BigDecimal("70"),
                            editing = WeightEditing("301", WeightError.OUT_OF_RANGE),
                        ),
                        WeightRecordActions(onEditingChange = { typed = it }, onSave = { saved++ }),
                        SnackbarHostState(),
                        modifier = Modifier.width(360.dp),
                    )
                }
            }
        }
        composeRule.onNodeWithText("301").performTextReplacement("72")
        composeRule.onNodeWithText(WeightRecordTexts.inputError(WeightError.OUT_OF_RANGE)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("오늘 체중 기록").performScrollTo().performClick()
        assertEquals("72", typed)
        assertEquals(1, saved)
    }

    @Test
    fun loadFailureCanRetry() {
        var retried = 0
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(status = WeightRecordStatus.LOAD_FAILED),
                    WeightRecordActions(onRetryLoad = { retried++ }),
                    SnackbarHostState(),
                )
            }
        }
        composeRule.onNodeWithText(WeightRecordTexts.RETRY).performClick()
        assertEquals(1, retried)
    }

    /** 604 T7. 조절기의 숫자를 누르면 직접 입력으로 가고, −/+는 화면 읽기 이름으로 눌린다 */
    @Test
    fun stepperValueOpensEditing() {
        var editing = 0
        var decreased = 0
        var increased = 0
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(status = WeightRecordStatus.LOADED, value = BigDecimal("70")),
                    WeightRecordActions(
                        onStartEditing = { editing++ },
                        onDecrease = { decreased++ },
                        onIncrease = { increased++ },
                    ),
                    SnackbarHostState(),
                )
            }
        }

        composeRule.onNodeWithContentDescription("${WeightRecordTexts.TODAY_LABEL}, 70.0킬로그램").performClick()
        composeRule.onNodeWithContentDescription(WeightRecordTexts.DECREASE).performClick()
        composeRule.onNodeWithContentDescription(WeightRecordTexts.INCREASE).performClick()
        assertEquals(1, editing)
        assertEquals(1, decreased)
        assertEquals(1, increased)
        // 오늘 기록이 없으면 "아직 기록 전"과 "오늘 체중 기록" 버튼을 보인다
        composeRule.onNodeWithText(WeightRecordTexts.TAG_TODO).assertIsDisplayed()
        composeRule.onNodeWithText(WeightRecordTexts.SAVE).assertIsDisplayed()
    }

    /** 604 T8. 오늘 기록과 같은 값이면 바꿀 것이 없으므로 버튼이 꺼지고 바꾼다는 안내도 없다 */
    @Test
    fun sameAsTodayCannotSave() {
        val today = LocalDate.of(2026, 11, 10)
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(
                        status = WeightRecordStatus.LOADED,
                        today = today,
                        records = listOf(WeightRecord(today, BigDecimal("62.40"))),
                        value = BigDecimal("62.4"),
                    ),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }

        composeRule.onNodeWithText(WeightRecordTexts.SAVE_REPLACE).assertIsNotEnabled()
        composeRule.onAllNodesWithText(WeightRecordTexts.replaceNotice(BigDecimal("62.40"))).assertCountEquals(0)
    }

    /** 604 T8. 오늘 기록이 있으면 버튼이 "바꾸기"가 되고, 값이 다르면 바꾼다는 안내가 보인다. 지난 기록의 값은 목록으로 나열하지 않는다 */
    @Test
    fun todayRecordedShowsReplaceAndNoList() {
        val today = LocalDate.of(2026, 11, 10)
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(
                        status = WeightRecordStatus.LOADED,
                        today = today,
                        records =
                            listOf(
                                WeightRecord(today, BigDecimal("62.40")),
                                WeightRecord(today.minusDays(2), BigDecimal("62.70")),
                            ),
                        value = BigDecimal("62.5"),
                    ),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }

        composeRule.onNodeWithText(WeightRecordTexts.TAG_DONE).assertIsDisplayed()
        composeRule.onNodeWithText(WeightRecordTexts.SAVE_REPLACE).assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText(WeightRecordTexts.replaceNotice(BigDecimal("62.40"))).assertIsDisplayed()
        composeRule.onAllNodesWithText("62.7kg").assertCountEquals(0)
        composeRule.onNodeWithText(WeightRecordTexts.CHART_HINT).performScrollTo().assertIsDisplayed()
    }

    /** 604 T10. 그래프를 누르면 가장 가까운 기록의 날짜와 체중이 보인다. 누르기 전에는 값이 없다 */
    @Test
    fun tappingChartShowsNearestRecord() {
        val today = LocalDate.of(2026, 11, 10)
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(
                        status = WeightRecordStatus.LOADED,
                        today = today,
                        records =
                            listOf(
                                WeightRecord(today, BigDecimal("62.40")),
                                WeightRecord(today.minusDays(29), BigDecimal("63.60")),
                            ),
                        value = BigDecimal("62.4"),
                    ),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }
        val chart = composeRule.onNodeWithContentDescription(WeightRecordTexts.TREND, substring = true)

        chart.performScrollTo().performTouchInput { click(centerLeft + Offset(4f, 0f)) }
        composeRule.onNodeWithText("10월 12일 (월)").assertIsDisplayed()
        composeRule.onNodeWithText("63.6kg").assertIsDisplayed()

        chart.performTouchInput { click(centerRight - Offset(4f, 0f)) }
        composeRule.onNodeWithText("11월 10일 (화)").assertIsDisplayed()
        composeRule.onNodeWithText("62.4kg").assertIsDisplayed()
        composeRule.onAllNodesWithText("63.6kg").assertCountEquals(0)
    }

    /** 604 T11. 기간 칩을 누르면 고른 기간이 넘어오고, 그 기간에 기록이 없으면 안내를 보인다 */
    @Test
    fun periodChipsSelectAndEmptyPeriod() {
        val today = LocalDate.of(2026, 11, 10)
        val picked = mutableListOf<WeightPeriod>()
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(
                        status = WeightRecordStatus.LOADED,
                        today = today,
                        // 1개월 밖의 기록만 있다
                        records = listOf(WeightRecord(today.minusDays(60), BigDecimal("64.00"))),
                        value = BigDecimal("64.0"),
                    ),
                    WeightRecordActions(onSelectPeriod = { picked += it }),
                    SnackbarHostState(),
                )
            }
        }

        composeRule.onNodeWithText(WeightRecordTexts.CHART_EMPTY).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("3개월").performScrollTo().performClick()
        composeRule.onNodeWithText("1년").performClick()
        assertEquals(listOf(WeightPeriod.MONTH_3, WeightPeriod.YEAR_1), picked)
    }

    /** 626 T9. 앱바는 스크롤 영역 밖에 있다. 스크롤 영역을 끝까지 내려도 뒤로 버튼과 제목이 보인다 */
    @Test
    fun appBarStaysWhenScrolled() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                GTheme {
                    GWeightRecordScreen(
                        WeightRecordUiState(status = WeightRecordStatus.LOADED, value = BigDecimal("64.0")),
                        WeightRecordActions(),
                        SnackbarHostState(),
                        modifier = Modifier.width(360.dp),
                    )
                }
            }
        }

        val scroll = composeRule.onAllNodes(hasScrollAction()).onFirst()
        scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, Float.MAX_VALUE) }
        composeRule.waitForIdle()
        val range = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        // 앱바 높이보다 많이 내려갔다. 앱바가 스크롤 영역 안에 있었다면 화면 밖으로 나갔을 거리다
        assertTrue("scrolled ${range.value()}", range.value() > APP_BAR_HEIGHT_PX)
        composeRule.onNodeWithContentDescription("뒤로").assertIsDisplayed()
        composeRule.onNodeWithText(WeightRecordTexts.TITLE).assertIsDisplayed()
    }

    /** 604 T12. 숫자 자리에서 바로 고친다. 고치는 동안 −/+는 꺼지고, 키보드 완료가 확정을 부른다. 입력칸과 "입력 확인" 버튼으로 바뀌지 않는다 */
    @Test
    fun inlineEditingKeepsLayoutAndCommitsOnDone() {
        var typed = ""
        var committed = 0
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(status = WeightRecordStatus.LOADED, value = BigDecimal("70"), editing = WeightEditing("70.0")),
                    WeightRecordActions(onEditingChange = { typed = it }, onCommitEditing = { committed++ }),
                    SnackbarHostState(),
                )
            }
        }

        composeRule.onNodeWithText(WeightRecordTexts.EDITING_HINT).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(WeightRecordTexts.DECREASE).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(WeightRecordTexts.INCREASE).assertIsNotEnabled()
        composeRule.onAllNodesWithText("입력 확인").assertCountEquals(0)
        composeRule.onNodeWithText("70.0").performTextReplacement("69.5")
        assertEquals("69.5", typed)
        composeRule.onNodeWithText("70.0").performImeAction()
        assertEquals(1, committed)
    }

    /** 604 리뷰 F6. 기간 안 기록이 한 건이면 선 대신 점과 안내를 보이고, 기록이 아예 없으면 첫 기록을 권한다 */
    @Test
    fun singleRecordAndNoRecord() {
        val today = LocalDate.of(2026, 11, 10)
        var records by mutableStateOf(listOf(WeightRecord(today, BigDecimal("62.40"))))
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(status = WeightRecordStatus.LOADED, today = today, records = records, value = BigDecimal("62.4")),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }
        composeRule.onNodeWithText(WeightRecordTexts.CHART_SINGLE).performScrollTo().assertIsDisplayed()

        records = emptyList()
        composeRule.onNodeWithText(WeightRecordTexts.EMPTY).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(WeightRecordTexts.CHART_SINGLE).assertCountEquals(0)
    }

    /** 604 리뷰 F3. 기록 한 건의 값이 바뀌면 그래프의 좌표는 같아도 새 값을 보인다 */
    @Test
    fun tapShowsNewValueAfterSingleRecordChanges() {
        val today = LocalDate.of(2026, 11, 10)
        var records by mutableStateOf(listOf(WeightRecord(today, BigDecimal("62.40"))))
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(status = WeightRecordStatus.LOADED, today = today, records = records, value = BigDecimal("62.4")),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }
        val chart = composeRule.onNodeWithContentDescription(WeightRecordTexts.TREND, substring = true)
        chart.performScrollTo().performTouchInput { click(center) }
        composeRule.onNodeWithText("62.4kg").assertIsDisplayed()

        records = listOf(WeightRecord(today, BigDecimal("61.90")))
        composeRule.onNodeWithText(WeightRecordTexts.CHART_SINGLE).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(WeightRecordTexts.TREND, substring = true).performTouchInput { click(center) }
        composeRule.onNodeWithText("61.9kg").assertIsDisplayed()
    }

    /** 604 리뷰 F6. 그래프를 좌우로 끌면 손가락 아래의 기록으로 바뀐다 */
    @Test
    fun draggingChartMovesSelection() {
        val today = LocalDate.of(2026, 11, 10)
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(
                        status = WeightRecordStatus.LOADED,
                        today = today,
                        records = listOf(WeightRecord(today, BigDecimal("62.40")), WeightRecord(today.minusDays(29), BigDecimal("63.60"))),
                        value = BigDecimal("62.4"),
                    ),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(WeightRecordTexts.TREND, substring = true)
            .performScrollTo()
            .performTouchInput { swipeRight(startX = left + 4f, endX = right - 4f) }

        composeRule.onNodeWithText("11월 10일 (화)").assertIsDisplayed()
        composeRule.onNodeWithText("62.4kg").assertIsDisplayed()
    }

    /** 604 리뷰 F8. 화면 읽기는 그래프를 누를 수 없으므로 동작으로 기록을 하나씩 넘겨 듣는다. 가장 최근 기록부터 시작한다 */
    @Test
    fun accessibilityActionsStepThroughRecords() {
        val today = LocalDate.of(2026, 11, 10)
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(
                        status = WeightRecordStatus.LOADED,
                        today = today,
                        records = listOf(WeightRecord(today, BigDecimal("62.40")), WeightRecord(today.minusDays(29), BigDecimal("63.60"))),
                        value = BigDecimal("62.4"),
                    ),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }
        val chart = composeRule.onNodeWithContentDescription(WeightRecordTexts.TREND, substring = true)

        fun perform(label: String) {
            val actions = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            composeRule.runOnUiThread { actions.first { it.label == label }.action() }
        }

        perform(WeightRecordTexts.PREVIOUS_RECORD)
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "11월 10일 화요일, 62.4킬로그램"))
        perform(WeightRecordTexts.PREVIOUS_RECORD)
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "10월 12일 월요일, 63.6킬로그램"))
        perform(WeightRecordTexts.PREVIOUS_RECORD)
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "10월 12일 월요일, 63.6킬로그램"))
        perform(WeightRecordTexts.NEXT_RECORD)
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "11월 10일 화요일, 62.4킬로그램"))
    }

    /** 604 리뷰 F4. 고치는 중인 글자가 오늘 기록과 같은 값이면 저장할 수 없다. 다른 값이거나 규칙에 어긋난 글자면 누를 수 있다 */
    @Test
    fun editingSameAsTodayCannotSave() {
        val today = LocalDate.of(2026, 11, 10)
        var editing by mutableStateOf(WeightEditing("62.4"))
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(
                        status = WeightRecordStatus.LOADED,
                        today = today,
                        records = listOf(WeightRecord(today, BigDecimal("62.40"))),
                        value = BigDecimal("62.4"),
                        editing = editing,
                    ),
                    WeightRecordActions(),
                    SnackbarHostState(),
                )
            }
        }
        composeRule.onNodeWithText(WeightRecordTexts.SAVE_REPLACE).assertIsNotEnabled()

        editing = WeightEditing("62.1")
        composeRule.onNodeWithText(WeightRecordTexts.SAVE_REPLACE).assertIsEnabled()
        editing = WeightEditing("")
        composeRule.onNodeWithText(WeightRecordTexts.SAVE_REPLACE).assertIsEnabled()
    }

    /** 604 리뷰 F6. 고치는 숫자가 포커스를 잃으면 확정을 부른다(D10) */
    @Test
    fun losingFocusCommitsEditing() {
        var committed = 0
        lateinit var focusManager: FocusManager
        composeRule.setContent {
            focusManager = LocalFocusManager.current
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(status = WeightRecordStatus.LOADED, value = BigDecimal("70"), editing = WeightEditing("70.0")),
                    WeightRecordActions(onCommitEditing = { committed++ }),
                    SnackbarHostState(),
                )
            }
        }
        composeRule.onNodeWithText("70.0").assertIsFocused()
        assertEquals(0, committed)

        composeRule.runOnUiThread { focusManager.clearFocus() }
        composeRule.waitForIdle()
        assertEquals(1, committed)
    }
}
