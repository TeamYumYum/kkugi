package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.ui.workoutstart.RoutineChoice
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate

/** 플랜 S15P31E101-641 T14~T19와 시안 W1′-1·W1′-2·W14·W17·W29 */
@RunWith(RobolectricTestRunner::class)
class WorkoutHomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions =
        WorkoutHomeActions(
            onOpenSchedule = { calls += "schedule" },
            onOpenRoutines = { calls += "routines" },
            onOpenRoutine = { calls += "routine:$it" },
            onCreateRoutine = { calls += "create" },
            onStartSchedule = { calls += "start:$it" },
            onStartRoutine = { calls += "startRoutine:$it" },
            onStartFree = { calls += "free" },
            onOpenStart = { calls += "start" },
            onResumeSession = { calls += "resume" },
            onFinishSession = { calls += "finish:$it" },
            onCancelSession = { calls += "cancel:$it" },
            onRecommend = { calls += "recommend" },
            onGoalSelected = { calls += "goal:$it" },
            onOpenGoalSheet = { calls += "goalSheet" },
        )

    private val routines = listOf(RoutineChoice(1, "푸시 데이", 5, 17), RoutineChoice(2, "풀 데이", 4, 14))

    private val main =
        WorkoutHomeUiState(
            isLoading = false,
            weekly = WeeklyCard.Progress(2, 3),
            streakWeeks = 3,
            today = TodayTile.Scheduled(10, 1, "푸시 데이", 5, 50),
            weekTiles = listOf(WeekTile(12, WEDNESDAY.plusDays(2), "풀 데이", 4, 0)),
            date = WEDNESDAY,
            routines = routines,
            weekRoutineCount = 2,
        )

    private fun show(
        uiState: WorkoutHomeUiState,
        now: Instant = Instant.EPOCH,
    ) = composeRule.setContent {
        GTheme { WorkoutHomeScreen(uiState = uiState, actions = actions, now = now) }
    }

    @Test
    fun startTapStartsTodaySchedule() {
        show(main)

        composeRule.onNodeWithText("0 / 5 종목 · 약 50분").assertIsDisplayed()
        composeRule.onNodeWithText("시작하기").performClick()
        composeRule.onNodeWithContentDescription("푸시 데이 루틴 열기").performClick()

        assertEquals(listOf("start:10", "routine:1"), calls)
    }

    /** W22b 메모: 오른쪽 위 달력은 기록 목록이 아니라 한 달 일정을 연다 */
    @Test
    fun calendarOpensSchedule() {
        show(main)

        composeRule.onNodeWithContentDescription("일정 달력").performClick()

        assertEquals(listOf("schedule"), calls)
    }

    /** 오늘 일정이 있는 날: 내 루틴 링크, 이번 주 타일, "내 루틴 N개 전체 보기" 타일, 다른 운동으로 시작 */
    @Test
    fun scheduledDayLinks() {
        show(main)

        composeRule.onNodeWithText("10월 28일", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("오늘 · 11월 11일 수요일").assertIsDisplayed()
        composeRule.onNodeWithText("내 루틴 전체 보기 ›").performClick()
        composeRule.onNodeWithText("다른 운동으로 시작").performScrollTo().performClick()
        composeRule.onNodeWithText("루틴 2개").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("풀 데이").performScrollTo().performClick()
        composeRule.onNodeWithText("내 루틴 2개\n전체 보기").performScrollTo().performClick()

        assertEquals(listOf("routines", "start", "schedule", "routines"), calls)
    }

    /** W14: 1~7회 칩(W17 메모), 꾸기 추천, 직접 만들기, 루틴 없이도 빈 운동으로 시작 */
    @Test
    fun firstRunChipsAndCreate() {
        show(WorkoutHomeUiState(isLoading = false, isFirstRun = true, weekly = WeeklyCard.Unset))

        composeRule.onNodeWithText("주 몇 번 운동할까요?").assertIsDisplayed()
        composeRule.onNodeWithText("1회").assertIsDisplayed()
        composeRule.onNodeWithText("7회").assertIsDisplayed()
        composeRule.onNodeWithText("다른 횟수").assertDoesNotExist()
        composeRule.onNodeWithText("4회").performClick()
        composeRule.onNodeWithText("꾸기에게 추천받기").performScrollTo().performClick()
        composeRule.onNodeWithText("직접 만들기").performScrollTo().performClick()
        composeRule.onNodeWithText("빈 운동으로 시작").performScrollTo().performClick()

        assertEquals(listOf("goal:4", "recommend", "create", "free"), calls)
    }

    /** 시안 W1′-2: 진행 중이면 경과 분·시작 시각·끝낸 세트를 보이고 "돌아가기" 하나만 둔다. 끝내기·취소는 운동 화면에 있다 */
    @Test
    fun activeSessionShowsElapsedAndOnlyResume() {
        val startedAt = Instant.parse("2026-11-11T10:02:00Z")
        val active = TodayTile.Active("active", "푸시 데이", 1, 5, startedAt = startedAt, completedSets = 2)
        show(main.copy(today = active), now = startedAt.plusSeconds(18 * 60 + 30))

        composeRule.onNodeWithText("진행 중").assertIsDisplayed()
        composeRule.onNodeWithText("오후 7:02 시작").assertIsDisplayed()
        composeRule.onNodeWithText("운동 18분째").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 5 종목 · 끝낸 세트 2개").assertIsDisplayed()
        composeRule.onNodeWithText("시작하기").assertDoesNotExist()
        composeRule.onNodeWithText("운동 끝내기").assertDoesNotExist()
        composeRule.onNodeWithText("운동 취소").assertDoesNotExist()
        composeRule.onNodeWithText("다른 운동으로 시작").assertDoesNotExist()
        composeRule.onNodeWithText("주간 목표").assertDoesNotExist()
        composeRule.onNodeWithText("돌아가기").performClick()

        assertEquals(listOf("resume"), calls)
    }

    @Test
    fun activeFreeWorkoutWithoutExercises() {
        show(main.copy(today = TodayTile.Active("active", null, 0, 0, startedAt = Instant.EPOCH, completedSets = 0)))

        composeRule.onNodeWithText("자유 운동").assertIsDisplayed()
        composeRule.onNodeWithText("아직 고른 종목이 없어요").assertIsDisplayed()
        composeRule.onNodeWithText("운동 1분째").assertIsDisplayed()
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

    /** W14 칩은 고른 목표(다음 주 값)를 보인다 */
    @Test
    fun firstRunChipShowsChosenValue() {
        val goal = FakeWeeklyWorkoutRepository.configured(thisWeek = 7, nextWeek = 7)
        show(WorkoutHomeUiState(isLoading = false, isFirstRun = true, goal = goal, weekly = weeklyCard(goal)))

        composeRule.onNodeWithText("7회").assertIsDisplayed()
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

    /** 시안 W1′-1: 일정이 없는 날에는 다음 일정을 알리고, 루틴마다 "시작"과 "빈 운동으로 시작"을 둔다(2탭) */
    @Test
    fun noScheduleListsRoutines() {
        show(
            main.copy(
                today = TodayTile.Free,
                date = LocalDate.of(2026, 10, 28),
                nextSchedule = NextSchedule(LocalDate.of(2026, 10, 30), "풀 데이"),
            ),
        )

        composeRule.onNodeWithText("오늘은 잡힌 일정이 없어요. 다음 일정은 30일(금) 풀 데이예요.").assertIsDisplayed()
        composeRule.onNodeWithText("이번 주").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("풀 데이 시작").performScrollTo().performClick()
        composeRule.onNodeWithText("빈 운동으로 시작").performScrollTo().performClick()

        assertEquals(listOf("startRoutine:2", "free"), calls)
    }

    /** W1′-1: 루틴이 많아도 앞의 3개만 "시작"을 두고, 나머지는 "루틴 N개 더 보기"로 루틴 목록을 연다. "빈 운동으로 시작"은 맨 아래에 남는다 */
    @Test
    fun noScheduleCapsRoutinesAtThree() {
        val many = (1L..9L).map { RoutineChoice(it, "루틴 $it", 3, 9) }
        show(main.copy(today = TodayTile.Free, routines = many))

        composeRule.onNodeWithContentDescription("루틴 3 시작").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("루틴 4 시작").assertDoesNotExist()
        composeRule.onNodeWithText("루틴 6개 더 보기 ›").performScrollTo().performClick()
        composeRule.onNodeWithText("빈 운동으로 시작").performScrollTo().assertIsDisplayed()

        assertEquals(listOf("routines"), calls)
    }

    /** W1′-1 목표 카드 아래 "주간 목표 주 N회 … 바꾸기 >"는 W17 시트를 연다 */
    @Test
    fun goalRowOpensGoalSheet() {
        show(main.copy(today = TodayTile.Free))

        composeRule.onNodeWithText("주 3회").assertIsDisplayed()
        composeRule.onNodeWithText("바꾸기").performClick()

        assertEquals(listOf("goalSheet"), calls)
    }

    /** W29: 오래 둔 운동은 시작·마지막 세트 시각을 보이고, 끝내기·버리기는 운동 화면의 확인으로 보낸다 */
    @Test
    fun unfinishedSheetChoices() {
        val unfinished =
            UnfinishedWorkout(
                "a",
                "푸시 데이",
                Instant.parse("2026-10-27T10:02:00Z"),
                Instant.parse("2026-10-27T10:51:00Z"),
                13,
            )
        show(main.copy(date = LocalDate.of(2026, 10, 28), unfinished = unfinished))

        composeRule.onNodeWithText("끝내지 않은 운동이 있어요").assertIsDisplayed()
        composeRule.onNodeWithText("어제(10월 27일) 오후 7:02").assertIsDisplayed()
        composeRule.onNodeWithText("어제 오후 7:51").assertIsDisplayed()
        composeRule.onNodeWithText("끝낸 세트 13개").assertIsDisplayed()
        composeRule.onNodeWithText("끝내고 저장하기").performClick()

        assertEquals(listOf("finish:a"), calls)
    }
}
