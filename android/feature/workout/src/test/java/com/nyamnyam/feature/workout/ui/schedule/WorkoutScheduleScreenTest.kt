package com.nyamnyam.feature.workout.ui.schedule

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.scheduleWindow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** 플랜 S15P31E101-119 T15. 상태별 버튼 문구와 미수행 배지(시안 1판 1-2·1-3) */
@RunWith(RobolectricTestRunner::class)
class WorkoutScheduleScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buttonsFollowStatus() {
        val today = LocalDate.of(2026, 10, 28)
        val started = mutableListOf<Long>()
        var resumed = 0
        composeRule.setContent {
            KkugiTheme {
                WorkoutScheduleScreen(
                    uiState =
                        WorkoutScheduleUiState(
                            today = today,
                            weekStart = LocalDate.of(2026, 10, 26),
                            selectedDate = today,
                            window = scheduleWindow(today),
                            items =
                                listOf(
                                    ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.MISSED, null),
                                    ScheduleItem(2, "하체", 2, 6, ScheduleStatus.IN_PROGRESS, null),
                                    ScheduleItem(3, "코어", 2, 4, ScheduleStatus.COMPLETED, LocalDate.of(2026, 10, 27)),
                                    ScheduleItem(4, "등", 3, 9, ScheduleStatus.PLANNED, null),
                                ),
                            itemsDate = today,
                        ),
                    onBack = {},
                    onRefresh = {},
                    onPreviousWeek = {},
                    onNextWeek = {},
                    onDateSelected = {},
                    onStartSchedule = { started += it },
                    onResumeSession = { resumed++ },
                )
            }
        }

        composeRule.onNodeWithText("미수행").assertIsDisplayed()
        composeRule.onNodeWithText("10월 27일에 수행").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("가슴 늦게 시작").performClick()
        composeRule.onNodeWithContentDescription("하체 이어 하기").performClick()
        // 목록 아래쪽 줄은 화면 밖이라 그려지지 않으므로 스크롤해서 연다
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("등 시작"))
        composeRule.onNodeWithContentDescription("등 시작").performClick()

        // 완료 일정(코어)에는 버튼이 없으므로 시작 요청은 늦게 시작·시작 두 번뿐이다
        assertEquals(listOf(1L, 4L), started)
        assertEquals(1, resumed)
    }
}
