package com.nyamnyam.feature.workout.ui.schedule

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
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
                    onResumeSession = {},
                )
            }
        }

        composeRule.onNodeWithText("미수행").assertIsDisplayed()
        composeRule.onNodeWithText("10월 27일에 수행").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("가슴 늦게 시작").performClick()
        // 목록 아래쪽 줄은 화면 밖이라 그려지지 않으므로 스크롤해서 연다
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("등 시작"))
        composeRule.onNodeWithContentDescription("등 시작").performClick()

        // 완료 일정(코어)에는 버튼이 없으므로 시작 요청은 늦게 시작·시작 두 번뿐이다
        assertEquals(listOf(1L, 4L), started)
    }

    /** 플랜 S15P31E101-365 T3. 진행 중 줄의 이어 하기는 선택 시트를 열고, 세 선택지가 각 경로를 부른다(시안 2-1·2-2) */
    @Test
    fun inProgressRow_opensChoiceSheet() {
        val today = LocalDate.of(2026, 10, 28)
        val calls = mutableListOf<String>()
        composeRule.setContent {
            KkugiTheme {
                WorkoutScheduleScreen(
                    uiState =
                        WorkoutScheduleUiState(
                            today = today,
                            weekStart = LocalDate.of(2026, 10, 26),
                            selectedDate = today,
                            window = scheduleWindow(today),
                            items = listOf(ScheduleItem(2, "하체", 2, 6, ScheduleStatus.IN_PROGRESS, null, sessionClientId = "s2")),
                            itemsDate = today,
                        ),
                    onBack = {},
                    onRefresh = {},
                    onPreviousWeek = {},
                    onNextWeek = {},
                    onDateSelected = {},
                    onStartSchedule = {},
                    onResumeSession = { calls += "resume" },
                    onFinishSession = { calls += "finish:$it" },
                    onCancelSession = { calls += "cancel:$it" },
                )
            }
        }

        listOf("운동 이어 하기", "운동 끝내기", "운동 취소").forEach { choice ->
            composeRule.onNodeWithContentDescription("하체 이어 하기").performClick()
            composeRule.onNodeWithText("진행 중인 운동이 있어요").assertIsDisplayed()
            composeRule.onNodeWithText(choice).performClick()
            composeRule.waitForIdle()
        }

        assertEquals(listOf("resume", "finish:s2", "cancel:s2"), calls)
    }

    /** 플랜 S15P31E101-332 T18. 예정 줄은 옮기기·지우기 시트를 열고, 완료 줄은 누를 수 없고, 빈 미래 날짜에는 일정 추가가 있다 */
    @Test
    fun editSheetAndAddEntry() {
        val today = LocalDate.of(2026, 10, 28)
        var state by mutableStateOf(
            WorkoutScheduleUiState(
                today = today,
                weekStart = LocalDate.of(2026, 10, 26),
                selectedDate = today,
                window = scheduleWindow(today),
                items =
                    listOf(
                        ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.PLANNED, null),
                        ScheduleItem(2, "코어", 2, 4, ScheduleStatus.COMPLETED, null),
                    ),
                itemsDate = today,
            ),
        )
        val clicked = mutableListOf<Long>()
        var added = 0
        composeRule.setContent {
            KkugiTheme {
                WorkoutScheduleScreen(
                    uiState = state,
                    onBack = {},
                    onRefresh = {},
                    onPreviousWeek = {},
                    onNextWeek = {},
                    onDateSelected = {},
                    onStartSchedule = {},
                    onResumeSession = {},
                    onScheduleClick = { id ->
                        clicked += id
                        state = state.copy(sheet = ScheduleSheet.Edit(state.items.first { it.scheduleId == id }, today))
                    },
                    onAddClick = { added++ },
                )
            }
        }

        composeRule.onNodeWithText("코어").performClick()
        composeRule.onNodeWithText("가슴").performClick()
        assertEquals(listOf(1L), clicked)
        composeRule.onNodeWithText("날짜 옮기기").assertIsDisplayed()
        composeRule.onNodeWithText("지우기").assertIsDisplayed()

        val friday = LocalDate.of(2026, 10, 30)
        state = state.copy(sheet = null, selectedDate = friday, items = emptyList(), itemsDate = friday)
        composeRule.onNodeWithText("이 날짜에는 일정이 없어요.").assertIsDisplayed()
        composeRule.onNodeWithText("일정 추가").performClick()
        assertEquals(1, added)
    }

    /** 리뷰 F1. 쓰기를 보내는 중에는(옮기기 모드를 취소로 빠져나온 뒤에도) 시작 버튼이 꺼져 시작하지 않는다 */
    @Test
    fun startDisabledWhileSubmitting() {
        val today = LocalDate.of(2026, 10, 28)
        val started = mutableListOf<Long>()
        composeRule.setContent {
            KkugiTheme {
                WorkoutScheduleScreen(
                    uiState =
                        WorkoutScheduleUiState(
                            today = today,
                            weekStart = LocalDate.of(2026, 10, 26),
                            selectedDate = today,
                            window = scheduleWindow(today),
                            items = listOf(ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.PLANNED, null)),
                            itemsDate = today,
                            isSubmitting = true,
                        ),
                    onBack = {},
                    onRefresh = {},
                    onPreviousWeek = {},
                    onNextWeek = {},
                    onDateSelected = {},
                    onStartSchedule = { started += it },
                    onResumeSession = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("가슴 시작").assertIsNotEnabled().performClick()
        assertEquals(emptyList<Long>(), started)
    }
}
