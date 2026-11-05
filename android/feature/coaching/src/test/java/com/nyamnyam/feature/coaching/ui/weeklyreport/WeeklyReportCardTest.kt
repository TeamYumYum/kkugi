package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** 플랜 S15P31E101-461 T9. 카드를 누르면 그 주를 넘기고, 숨김 상태면 그리지 않는다 */
@RunWith(RobolectricTestRunner::class)
class WeeklyReportCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** T9 */
    @Test
    fun click_opensWeek() {
        val opened = mutableListOf<String>()
        composeRule.setContent {
            GTheme {
                WeeklyReportCard(state = WeeklyReportCardState.Visible(LocalDate.of(2026, 11, 9)), onOpen = { opened += it })
            }
        }

        composeRule.onNodeWithText(WeeklyReportTexts.CARD_TITLE).performClick()

        assertEquals(listOf("2026-11-09"), opened)
    }

    /** 525 T3. 작은 진입 줄을 누르면 최신 리포트의 주를 넘긴다 */
    @Test
    fun entry_opensLatest() {
        val opened = mutableListOf<String>()
        composeRule.setContent {
            GTheme {
                WeeklyReportCard(state = WeeklyReportCardState.Entry(LocalDate.of(2026, 11, 9)), onOpen = { opened += it })
            }
        }

        composeRule.onNodeWithText(WeeklyReportTexts.ENTRY_TITLE).performClick()

        assertEquals(listOf("2026-11-09"), opened)
        composeRule.onAllNodesWithText(WeeklyReportTexts.CARD_TITLE).assertCountEquals(0)
    }

    @Test
    fun hidden_drawsNothing() {
        composeRule.setContent {
            GTheme {
                WeeklyReportCard(state = WeeklyReportCardState.Hidden, onOpen = {})
            }
        }

        composeRule.onAllNodesWithText(WeeklyReportTexts.CARD_TITLE).assertCountEquals(0)
    }
}
