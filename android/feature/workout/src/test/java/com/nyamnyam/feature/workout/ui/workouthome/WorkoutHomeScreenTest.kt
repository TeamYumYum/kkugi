package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-641 T14~T19와 S15P31E101-365 T1·T2(진행 중 카드의 이어 하기·끝내기·취소) */
@RunWith(RobolectricTestRunner::class)
class WorkoutHomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions =
        WorkoutHomeActions(
            onOpenRecords = { calls += "records" },
            onOpenSchedule = { calls += "schedule" },
            onOpenRoutines = { calls += "routines" },
            onOpenRoutine = { calls += "routine:$it" },
            onCreateRoutine = { calls += "create" },
            onStartSchedule = { calls += "start:$it" },
            onStartFree = { calls += "free" },
            onResumeSession = { calls += "resume" },
            onFinishSession = { calls += "finish:$it" },
            onCancelSession = { calls += "cancel:$it" },
            onRecommend = { calls += "recommend" },
            onGoalSelected = { calls += "goal:$it" },
            onOpenGoalSheet = { calls += "goalSheet" },
        )

    private val main =
        WorkoutHomeUiState(
            isLoading = false,
            weekly = WeeklyCard.Progress(2, 3),
            streakWeeks = 3,
            today = TodayTile.Scheduled(10, 1, "푸시 데이", 5, 50),
            weekTiles = listOf(WeekTile(12, WEDNESDAY.plusDays(2), "풀 데이", 4, 0)),
            routineCount = 2,
        )

    private fun show(uiState: WorkoutHomeUiState) =
        composeRule.setContent {
            GTheme { WorkoutHomeScreen(uiState = uiState, actions = actions) }
        }

    @Test
    fun startTapStartsTodaySchedule() {
        show(main)

        composeRule.onNodeWithText("0 / 5 종목 · 약 50분").assertIsDisplayed()
        composeRule.onNodeWithText("시작하기").performClick()
        composeRule.onNodeWithContentDescription("푸시 데이 루틴 열기").performClick()

        assertEquals(listOf("start:10", "routine:1"), calls)
    }

    @Test
    fun calendarOpensRecords() {
        show(main)

        composeRule.onNodeWithContentDescription("운동 기록").performClick()

        assertEquals(listOf("records"), calls)
    }

    @Test
    fun recommendTileAndLinks() {
        show(main)

        composeRule.onNodeWithText("꾸기에게 루틴 추천받기").performScrollTo().performClick()
        composeRule.onNodeWithText("루틴 2개").performScrollTo().performClick()
        composeRule.onNodeWithText("날짜별 일정").performScrollTo().performClick()
        composeRule.onNodeWithText("풀 데이").performScrollTo().performClick()

        assertEquals(listOf("recommend", "routines", "schedule", "schedule"), calls)
    }

    @Test
    fun firstRunChipsAndCreate() {
        show(WorkoutHomeUiState(isLoading = false, isFirstRun = true, weekly = WeeklyCard.Unset))

        composeRule.onNodeWithText("주 몇 번 운동할까요?").assertIsDisplayed()
        composeRule.onNodeWithText("4회").performClick()
        composeRule.onNodeWithText("꾸기에게 추천받기").performScrollTo().performClick()
        composeRule.onNodeWithText("직접 만들기").performScrollTo().performClick()

        assertEquals(listOf("goal:4", "recommend", "create"), calls)
    }

    @Test
    fun activeSessionKeepsThreeChoices() {
        show(main.copy(today = TodayTile.Active("active", null, 1, 2)))

        composeRule.onNodeWithText("시작하기").assertDoesNotExist()
        composeRule.onNodeWithText("1 / 2 종목").assertIsDisplayed()
        composeRule.onNodeWithText("운동 이어 하기").performClick()
        composeRule.onNodeWithText("운동 끝내기").performScrollTo().performClick()
        composeRule.onNodeWithText("운동 취소").performScrollTo().performClick()

        assertEquals(listOf("resume", "finish:active", "cancel:active"), calls)
    }

    @Test
    fun streakPillHiddenAtZero() {
        show(main.copy(streakWeeks = null))

        composeRule.onNodeWithText("3주 연속").assertDoesNotExist()
    }

    @Test
    fun streakPillShown() {
        show(main)

        composeRule.onNodeWithText("3주 연속").assertIsDisplayed()
    }

    /** 리뷰 F1: 2~5회 밖의 횟수는 "다른 횟수" 칩으로 1~7회 시트를 연다. 고른 값이 칩 밖이면 그 값을 칩에 보인다 */
    @Test
    fun otherCountChipOpensGoalSheet() {
        show(WorkoutHomeUiState(isLoading = false, isFirstRun = true, weekly = WeeklyCard.Unset))

        composeRule.onNodeWithText("다른 횟수").performScrollTo().performClick()

        assertEquals(listOf("goalSheet"), calls)
    }

    @Test
    fun otherCountChipShowsChosenValue() {
        val goal = FakeWeeklyWorkoutRepository.configured(thisWeek = 7, nextWeek = 7)
        show(WorkoutHomeUiState(isLoading = false, isFirstRun = true, goal = goal, weekly = weeklyCard(goal)))

        composeRule.onNodeWithText("7회").assertIsDisplayed()
        composeRule.onNodeWithText("다른 횟수").assertDoesNotExist()
    }

    /** 리뷰 F2: 처음 정한 주와 다음 주 적용을 진행 카드 아래에 기존 문구로 알린다 */
    @Test
    fun progressCardExplainsFirstWeekAndNextWeek() {
        val first = FakeWeeklyWorkoutRepository.configured(thisWeek = 1, nextWeek = 4, firstWeek = true)
        show(main.copy(goal = first, weekly = weeklyCard(first)))

        composeRule.onNodeWithText("첫 주는 1회만 운동해도 달성이에요.").assertIsDisplayed()
        composeRule.onNodeWithText("다음 주부터 주 4회").assertIsDisplayed()
    }

    /** 리뷰 F6: 추천 화면에서 저장하고 돌아오면 루틴 목록과 같은 안내를 보인다 */
    @Test
    fun recommendSavedNoticeShown() {
        show(main.copy(recommendSaved = true))

        composeRule.onNodeWithText("추천 루틴을 내 루틴에 저장했어요.").assertIsDisplayed()
    }

    @Test
    fun noScheduleStartsFreeWorkout() {
        show(main.copy(today = TodayTile.Free))

        composeRule.onNodeWithText("자유 운동 시작").performClick()

        assertEquals(listOf("free"), calls)
    }
}
