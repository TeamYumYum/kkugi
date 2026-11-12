package com.nyamnyam.feature.workout.ui.workoutstart

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** 운동 시작 화면(W1′-1 "오늘" 카드 모양): 루틴으로 시작, 오늘 일정, 빈 운동으로 시작, 루틴이 없을 때, 진행 중 운동이 있을 때(W27) */
@RunWith(RobolectricTestRunner::class)
class WorkoutStartScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions =
        WorkoutStartActions(
            onBack = { calls += "back" },
            onStartRoutine = { calls += "routine:$it" },
            onStartSchedule = { calls += "schedule:$it" },
            onStartFree = { calls += "free" },
            onCreateRoutine = { calls += "create" },
            onResumeSession = { calls += "resume" },
            onSaveAndStart = { id, next -> calls += "save:$id:$next" },
            onDiscardAndStart = { id, next -> calls += "discard:$id:$next" },
            onRetry = { calls += "retry" },
        )

    private val loaded =
        WorkoutStartUiState(
            isLoading = false,
            routines = listOf(RoutineChoice(1, "푸시 데이", 5, 15), RoutineChoice(2, "풀 데이", 4, 12)),
        )

    private fun show(
        uiState: WorkoutStartUiState,
        now: Instant = Instant.EPOCH,
    ) = composeRule.setContent {
        GTheme { WorkoutStartScreen(uiState = uiState, actions = actions, now = now) }
    }

    @Test
    fun routinesStartWithRoutine() {
        show(loaded)

        composeRule.onNodeWithText("내 루틴").assertIsDisplayed()
        composeRule.onNodeWithText("루틴 2개").assertIsDisplayed()
        composeRule.onNodeWithText("5종목 · 15세트").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("풀 데이 시작").performClick()
        composeRule.onNodeWithContentDescription("푸시 데이 시작").performClick()

        assertEquals(listOf("routine:2", "routine:1"), calls)
    }

    @Test
    fun freeStartExplainsAndStartsEmptyWorkout() {
        show(loaded)

        composeRule.onNodeWithText("빈 운동으로 시작").performScrollTo().performClick()

        assertEquals(listOf("free"), calls)
    }

    @Test
    fun todayScheduleOnTopStartsSchedule() {
        show(loaded.copy(todaySchedule = TodayTile.Scheduled(10, 1, "푸시 데이", 5, 25)))

        composeRule.onNodeWithText("오늘 일정").assertIsDisplayed()
        composeRule.onNodeWithText("5종목 · 약 25분").assertIsDisplayed()
        // 같은 루틴이 목록에도 있다. 오늘 일정 카드의 "시작"이 먼저 그려진다
        composeRule.onAllNodesWithContentDescription("푸시 데이 시작")[0].performClick()

        assertEquals(listOf("schedule:10"), calls)
    }

    @Test
    fun emptyRoutinesOfferCreateAndFreeStart() {
        show(WorkoutStartUiState(isLoading = false))

        composeRule.onNodeWithText("저장한 루틴이 없어요. 루틴을 만들면 여기서 바로 시작할 수 있어요.").assertIsDisplayed()
        composeRule.onNodeWithText("루틴 만들기").performClick()
        composeRule.onNodeWithText("빈 운동으로 시작").performScrollTo().performClick()

        assertEquals(listOf("create", "free"), calls)
    }

    /** 진행 중 운동이 있으면 맨 위에 진행 중 줄을 두고, 다른 운동의 시작은 W27을 연다 */
    @Test
    fun activeSessionAsksBeforeOtherStart() {
        val startedAt = Instant.parse("2026-11-11T10:02:00Z")
        show(
            loaded.copy(active = TodayTile.Active("active", "푸시 데이", 1, 5, startedAt = startedAt, completedSets = 2)),
            now = startedAt.plusSeconds(18 * 60),
        )

        composeRule.onNodeWithText("오후 7:02 시작 · 운동 18분째 · 끝낸 세트 2개").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("풀 데이 시작").performClick()
        composeRule.onNodeWithText("진행 중인 운동이 있어요").assertIsDisplayed()
        composeRule.onNodeWithText("푸시 데이로 돌아가기").assertIsDisplayed()
        composeRule.onNodeWithText("푸시 데이 버리고 풀 데이 시작").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("빈 운동으로 시작").performScrollTo().performClick()
        composeRule.onNodeWithText("푸시 데이 저장하고 빈 운동 시작").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("discard:active:${PendingStart.Routine(2)}", "save:active:${PendingStart.Free}"), calls)
    }

    /** D48. 진행 중 운동과 같은 루틴(일정 없이 시작)을 다시 누르면 W27 없이 그 운동으로 돌아간다 */
    @Test
    fun sameRoutineResumes() {
        show(loaded.copy(active = TodayTile.Active("active", "푸시 데이", 1, 5, Instant.EPOCH, 2, routineId = 1)))

        composeRule.onNodeWithContentDescription("푸시 데이 시작").performClick()
        composeRule.onNodeWithText("진행 중인 운동이 있어요").assertDoesNotExist()

        assertEquals(listOf("resume"), calls)
    }

    @Test
    fun loadFailureRetries() {
        show(WorkoutStartUiState(isLoading = false, loadFailed = true))

        composeRule.onNodeWithText("루틴을 불러오지 못했어요").assertIsDisplayed()
        composeRule.onNodeWithText("다시 시도").performClick()

        assertEquals(listOf("retry"), calls)
    }
}
