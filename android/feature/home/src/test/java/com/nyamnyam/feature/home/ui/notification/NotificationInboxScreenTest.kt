package com.nyamnyam.feature.home.ui.notification

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeNotification
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** 플랜 S15P31E101-615 T13. 묶음 제목, 항목의 제목과 "본문 · 시각", 안 읽음 낭독, 빈 상태와 오류 상태를 본다 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class NotificationInboxScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.parse("2026-11-11")
    private val todayItem = notification(2, "2026-11-11T17:05:00+09:00", read = false)
    private val weekItem = notification(1, "2026-11-09T09:00:00+09:00", type = HomeNotification.TYPE_WEEKLY_REPORT, read = true)

    private fun show(
        state: NotificationInboxUiState,
        onClick: (HomeNotification) -> Unit = {},
        onRetry: () -> Unit = {},
    ) {
        compose.setContent {
            GTheme {
                NotificationInboxScreen(
                    uiState = state,
                    today = today,
                    onBack = {},
                    onClick = onClick,
                    onRetry = onRetry,
                    onLoadMore = {},
                )
            }
        }
    }

    // T13
    @Test
    fun showsSectionsRowsAndUnread() {
        val clicked = mutableListOf<Long>()
        show(NotificationInboxUiState(items = listOf(todayItem, weekItem)), onClick = { clicked += it.id })

        compose.onNodeWithText(NotificationGrouping.TODAY).assertExists()
        compose.onNodeWithText(NotificationGrouping.THIS_WEEK).assertExists()
        compose.onNodeWithContentDescription(NotificationTexts.rowDescription("제목 2", "본문 2", "오후 5:05", unread = true)).assertExists()
        compose.onNodeWithContentDescription(NotificationTexts.rowDescription("제목 1", "본문 1", "월요일", unread = false)).performClick()
        compose.onAllNodesWithContentDescription("안 읽음", substring = true).assertCountEquals(1)
        assertEquals(listOf(1L), clicked)
    }

    @Test
    fun showsEmptyState() {
        show(NotificationInboxUiState())

        compose.onNodeWithText(NotificationTexts.EMPTY_TITLE).assertExists()
    }

    @Test
    fun showsOfflineErrorWithRetry() {
        var retried = 0
        show(NotificationInboxUiState(error = true, isOffline = true), onRetry = { retried++ })

        compose.onNodeWithText(NotificationTexts.OFFLINE).assertExists()
        compose.onNodeWithText("다시 시도").performClick()
        assertEquals(1, retried)
    }
}
