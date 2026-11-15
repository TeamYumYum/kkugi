package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.ui.workoutstart.RoutineChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate

/** 플랜 S15P31E101-641 T14~T19, S15P31E101-670 T1~T5와 시안 W1′-1·W1′-2·W1′-3·W14·W17·W29 */
@RunWith(RobolectricTestRunner::class)
class WorkoutHomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions =
        WorkoutHomeActions(
            onOpenSchedule = { calls += "schedule" },
            onOpenRecords = { calls += "records" },
            onOpenRoutines = { calls += "routines" },
            onCreateRoutine = { calls += "create" },
            onStartSchedule = { calls += "start:$it" },
            onStartRoutine = { calls += "startRoutine:$it" },
            onStartFree = { calls += "free" },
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

    /** T1(W1′-3): 오늘 일정이 있어도 같은 "오늘" 카드다. 일정 루틴 줄이 "오늘 일정" 칩과 함께 맨 위이고 그 시작은 일정 시작이다 */
    @Test
    fun scheduledDayUsesSameCardWithScheduleFirst() {
        show(main.copy(routines = routines + RoutineChoice(3, "하체 데이", 4, 12)))

        composeRule.onNodeWithText("오늘은 푸시 데이 일정이 있어요.").assertIsDisplayed()
        composeRule.onNodeWithText("오늘 일정").assertIsDisplayed()
        composeRule.onNodeWithText("다른 운동으로 시작").assertDoesNotExist()
        val schedule = composeRule.onNodeWithContentDescription("푸시 데이 시작").getBoundsInRoot()
        val pull = composeRule.onNodeWithContentDescription("풀 데이 시작").performScrollTo().getBoundsInRoot()
        composeRule.onNodeWithContentDescription("하체 데이 시작").performScrollTo().assertIsDisplayed()
        assertTrue(schedule.top < pull.top)
        composeRule.onNodeWithContentDescription("푸시 데이 시작").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("풀 데이 시작").performScrollTo().performClick()

        assertEquals(listOf("start:10", "startRoutine:2"), calls)
    }

    /** S15P31E101-705. 구역 머리에 뜻 없는 순번("01", "02")을 그리지 않는다 */
    @Test
    fun sectionHeadersHaveNoOrderNumbers() {
        show(main)

        composeRule.onNodeWithText("01").assertDoesNotExist()
        composeRule.onNodeWithText("02").assertDoesNotExist()
    }

    /** S15P31E101-705. 목표를 넘으면 "2 / 1회" 대신 "목표 1회"와 "1회 중 2회" 대신 문장으로 읽는다 */
    @Test
    fun overTargetShowsTargetInsteadOfFraction() {
        show(main.copy(weekly = WeeklyCard.Progress(4, 1)))

        composeRule.onNodeWithText("목표 1회", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("/ 1회", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("이번 주 목표 1회, 4회 운동했어요").assertExists()
    }

    /** 일정의 루틴이 사본에 없어도(지운 루틴) 일정 줄은 일정 타일의 이름과 종목 수로 보인다 */
    @Test
    fun scheduledRoutineMissingStillShowsRow() {
        show(main.copy(routines = routines.drop(1)))

        composeRule.onNodeWithText("5종목").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("푸시 데이 시작").performClick()

        assertEquals(listOf("start:10"), calls)
    }

    /** T4: 머리줄 달력 왼쪽의 기록 단추는 운동 기록 목록을 연다 */
    @Test
    fun recordsButtonOpensRecords() {
        show(main)

        composeRule.onNodeWithContentDescription("운동 기록").performClick()

        assertEquals(listOf("records"), calls)
    }

    /** W22b 메모: 오른쪽 위 달력은 기록 목록이 아니라 한 달 일정을 연다 */
    @Test
    fun calendarOpensSchedule() {
        show(main)

        composeRule.onNodeWithContentDescription("일정 달력").performClick()

        assertEquals(listOf("schedule"), calls)
    }

    /** 오늘 일정이 있는 날(W1′-3): 내 루틴 링크는 남고 "02 이번 주" 격자는 없다(S15P31E101-670 결정 2) */
    @Test
    fun scheduledDayLinks() {
        show(main)

        composeRule.onNodeWithText("10월 28일", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("오늘 · 11월 11일 수요일").assertIsDisplayed()
        composeRule.onNodeWithText("내 루틴 전체 보기 ›").performClick()
        composeRule.onNodeWithText("이번 주").assertDoesNotExist()
        composeRule.onNodeWithText("내 루틴 2개\n전체 보기").assertDoesNotExist()

        assertEquals(listOf("routines"), calls)
    }

    /** 진행 중(W1′-2)에는 "02 이번 주" 격자를 유지한다 */
    @Test
    fun activeDayKeepsWeekSection() {
        show(main.copy(today = TodayTile.Active("active", "푸시 데이", 1, 5, startedAt = Instant.EPOCH, completedSets = 2)))

        composeRule.onNodeWithText("루틴 2개").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("풀 데이").performScrollTo().performClick()
        composeRule.onNodeWithText("내 루틴 2개\n전체 보기").performScrollTo().performClick()

        assertEquals(listOf("schedule", "routines"), calls)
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

    /** T2(W1′-1): 루틴은 개수 제한 없이 모두 "시작"을 두고 "루틴 N개 더 보기"는 없다. "빈 운동으로 시작"은 맨 아래에 남는다 */
    @Test
    fun noScheduleListsAllRoutines() {
        val many = (1L..5L).map { RoutineChoice(it, "루틴 $it", 3, 9) }
        show(main.copy(today = TodayTile.Free, routines = many))

        (1..5).forEach { composeRule.onNodeWithContentDescription("루틴 $it 시작").performScrollTo().assertIsDisplayed() }
        composeRule.onNodeWithText("더 보기", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("빈 운동으로 시작").performScrollTo().assertIsDisplayed()
    }

    /** W1′-1 목표 카드 아래 "주간 목표 주 N회 … 바꾸기 >"는 W17 시트를 연다 */
    @Test
    fun goalRowOpensGoalSheet() {
        show(main.copy(today = TodayTile.Free))

        composeRule.onNodeWithText("주 3회").assertIsDisplayed()
        composeRule.onNodeWithText("바꾸기").performClick()

        assertEquals(listOf("goalSheet"), calls)
    }

    /** T3(W1′-2): 진행 중에도 목표 카드 아래 "바꾸기" 줄이 있고 W17 시트를 연다 */
    @Test
    fun goalRowShownWhileActive() {
        show(main.copy(today = TodayTile.Active("active", "푸시 데이", 1, 5, startedAt = Instant.EPOCH, completedSets = 2)))

        composeRule.onNodeWithText("주간 목표").assertIsDisplayed()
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
        // T5: "끝내고 저장하기"가 주 단추로 "이어 하기"보다 위에 있다(S15P31E101-670 결정 6)
        val finish = composeRule.onNodeWithText("끝내고 저장하기").getBoundsInRoot()
        val resume = composeRule.onNodeWithText("이어 하기").getBoundsInRoot()
        assertTrue(finish.top < resume.top)
        composeRule.onNodeWithText("끝내고 저장하기").performClick()

        assertEquals(listOf("finish:a"), calls)
    }
}
