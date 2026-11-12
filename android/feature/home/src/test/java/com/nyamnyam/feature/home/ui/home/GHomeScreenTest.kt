package com.nyamnyam.feature.home.ui.home

import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.streaksAt
import com.nyamnyam.feature.home.data.model.HomeBadge
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
import com.nyamnyam.feature.home.data.model.HomeNextBadge
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import com.nyamnyam.feature.home.data.model.LastMealStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 플랜 S15P31E101-601 T5~T18. 시안 G 홈(H1·H2·E1·E2)의 장면, 말풍선, 요약 시트와 카드 이동을 본다. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class GHomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    /** 2026-10-21 한국 시간 12:05 */
    private val at = Instant.parse("2026-10-21T03:05:00Z")
    private val clock = Clock.fixed(at, ZoneOffset.UTC)
    private val today = LocalDate.parse("2026-10-21")
    private val state =
        HomeUiState(
            calorie = calorieOf(1280),
            streaks = streaksAt(7, 2, at.toString()),
            dietWeek = HomeDietWeek(today, mapOf(today.minusDays(2) to true, today.minusDays(1) to false), at),
            workoutWeek = HomeWorkoutWeek(today.minusDays(2), 2, 3, at),
        )

    private fun show(
        uiState: HomeUiState = state,
        actions: HomeActions = HomeActions(),
        onOpenDietStreak: () -> Unit = {},
        onOpenWorkoutStreak: () -> Unit = {},
        onOpenGrowth: () -> Unit = {},
        onLastMeal: (HomeLastMealFood) -> Unit = {},
        onOpenTargetCalorie: (() -> Unit)? = null,
        onOpenWeeklyReport: (LocalDate) -> Unit = {},
        onOpenNotifications: () -> Unit = {},
    ) {
        compose.setContent {
            GTheme {
                GHomeScreen(
                    uiState,
                    actions,
                    onOpenDietStreak = onOpenDietStreak,
                    onOpenWorkoutStreak = onOpenWorkoutStreak,
                    onOpenGrowth = onOpenGrowth,
                    onLastMeal = onLastMeal,
                    onOpenTargetCalorie = onOpenTargetCalorie,
                    onOpenWeeklyReport = onOpenWeeklyReport,
                    onOpenNotifications = onOpenNotifications,
                    clock = clock,
                )
            }
        }
    }

    // S15P31E101-615 T12. 종 아이콘은 늘 있고 누르면 알림함을 연다. 안 읽은 알림이 있을 때만 그렇다고 낭독한다
    @Test
    fun bellOpensNotificationsAndAnnouncesUnread() {
        var opened = 0
        var uiState by mutableStateOf(state)
        compose.setContent {
            GTheme { GHomeScreen(uiState, HomeActions(), onOpenNotifications = { opened++ }, clock = clock) }
        }
        compose.onNodeWithContentDescription(HomeTexts.notificationBell(false)).assertExists().performClick()
        assertEquals(1, opened)
        compose.onAllNodesWithContentDescription(HomeTexts.notificationBell(true)).assertCountEquals(0)

        uiState = state.copy(unreadNotificationCount = 2)
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.notificationBell(true)).assertExists()
    }

    // S15P31E101-654 T7·T8. 마이가 탭에서 빠져 상단 줄 꾸기 그림 단추로 들어온다. 종과 따로 눌린다
    @Test
    fun myButtonOpensMyAndDoesNotSwallowTheBell() {
        var my = 0
        var bell = 0
        compose.setContent {
            GTheme {
                GHomeScreen(
                    state,
                    HomeActions(),
                    onOpenNotifications = { bell++ },
                    onOpenMy = { my++ },
                    clock = clock,
                )
            }
        }
        compose.onNodeWithContentDescription(HomeTexts.MY_BUTTON).assertExists().performClick()
        assertEquals(1, my)
        assertEquals(0, bell)

        // 마이 단추를 더해도 종이 가려지지 않는다
        compose.onNodeWithContentDescription(HomeTexts.notificationBell(false)).assertExists().performClick()
        assertEquals(1, bell)
        assertEquals(1, my)
    }

    private fun toggleSheet() {
        compose.onNodeWithText(HomeTexts.SUMMARY_TITLE).performClick()
        compose.waitForIdle()
    }

    private fun card(part: String) = compose.onNodeWithContentDescription(part, substring = true)

    // T5
    @Test
    fun recommendationBubbleOpensLastMealAndRecords() {
        val recorded = mutableListOf<HomeLastMealFood>()
        show(state.copy(lastMeal = recommended()), onLastMeal = { recorded += it })
        compose.onNodeWithContentDescription("꾸기: 저녁은 김밥 어때?").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_RECORD, substring = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf("김밥"), recorded.map { it.name })
    }

    // T6
    @Test
    fun cannedBubbleExpandsSummary() {
        show()
        card(HomeTexts.CARD_DIET).assertDoesNotExist()
        compose.onAllNodesWithText("820").assertCountEquals(1)
        compose.onNodeWithContentDescription("꾸기:", substring = true).performScrollTo().performClick()
        compose.waitForIdle()
        card("식단 스트릭 보기").assertExists()
        // 펼친 시트가 덮은 말풍선과 큰 숫자는 낭독하지 않는다(리뷰 F6)
        compose.onNodeWithContentDescription("꾸기:", substring = true).assertDoesNotExist()
        compose.onAllNodesWithText("820").assertCountEquals(1)
        compose.onNodeWithContentDescription("2026-10-19 달성", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("2026-10-20 미달성", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("2026-10-21 판정 없음", useUnmergedTree = true).assertExists()
    }

    // T7
    @Test
    fun collapsedShowsOnlySheetHeader() {
        show()
        compose.onNodeWithText(HomeTexts.SUMMARY_TITLE).assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.REMAINING_TITLE).assertIsDisplayed()
        compose.onNodeWithText("820").assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.streakDay(7)).assertIsDisplayed()
        listOf("식단 스트릭 보기", "운동 스트릭 보기", "성장 길 열기").forEach { card(it).assertDoesNotExist() }
        compose.onNodeWithText(HomeTexts.CAPTURE).assertDoesNotExist()
        compose.onNodeWithText(HomeTexts.REFRESH_ACTION).assertDoesNotExist()
    }

    // T8
    @Test
    fun sheetTogglesAndSurvivesRestoration() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { GTheme { GHomeScreen(state, HomeActions(), clock = clock) } }
        compose.onNodeWithText(HomeTexts.SUMMARY_TITLE).performClick()
        compose.waitForIdle()
        card("운동 스트릭 보기").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        card("운동 스트릭 보기").assertExists()
        compose.onNodeWithText(HomeTexts.SUMMARY_TITLE).performClick()
        compose.waitForIdle()
        card("운동 스트릭 보기").assertDoesNotExist()
    }

    // T9
    @Test
    fun backCollapsesExpandedSheet() {
        var dispatcher: OnBackPressedDispatcher? = null
        compose.setContent {
            dispatcher = (LocalContext.current as ComponentActivity).onBackPressedDispatcher
            GTheme { GHomeScreen(state, HomeActions(), clock = clock) }
        }
        toggleSheet()
        card("운동 스트릭 보기").assertExists()
        compose.runOnIdle {
            val back = requireNotNull(dispatcher)
            assertTrue(back.hasEnabledCallbacks())
            back.onBackPressed()
        }
        compose.waitForIdle()
        card("운동 스트릭 보기").assertDoesNotExist()
        // 접힌 뒤에는 뒤로 가기를 가로채지 않아 앱 이동(종료)이 그대로 일어난다
        compose.runOnIdle { assertFalse(requireNotNull(dispatcher).hasEnabledCallbacks()) }
    }

    // T10
    @Test
    fun weeklyReportLinkOnlyWithWeek() {
        val opened = mutableListOf<LocalDate>()
        val week = LocalDate.parse("2026-10-12")
        show(state.copy(latestReportWeek = week), onOpenWeeklyReport = { opened += it })
        compose.onNodeWithText(HomeTexts.WEEKLY_REPORT).performClick()
        assertEquals(listOf(week), opened)
    }

    // T10
    @Test
    fun weeklyReportLinkHiddenWithoutWeek() {
        show()
        compose.onNodeWithText(HomeTexts.WEEKLY_REPORT).assertDoesNotExist()
    }

    // T11
    @Test
    fun cardsOpenTheirDestinations() {
        val opened = mutableListOf<String>()
        show(
            onOpenDietStreak = { opened += "diet" },
            onOpenWorkoutStreak = { opened += "workout" },
            onOpenGrowth = { opened += "growth" },
            onOpenTargetCalorie = { opened += "target" },
        )
        toggleSheet()
        // 설명과 클릭이 한 노드에 있어야 TalkBack이 카드마다 한 번만 멈추고 두 번 탭으로 연다(리뷰 F2)
        listOf("목표 칼로리 근거 보기", "식단 스트릭 보기", "운동 스트릭 보기", "성장 길 열기").forEach {
            card(it).assert(hasClickAction()).performScrollTo().performClick()
        }
        assertEquals(listOf("target", "diet", "workout", "growth"), opened)
        card("2 / 3회 이번 주").assertExists()
        card("2주 연속").assertExists()
        card("7일 연속").assertExists()
    }

    // T12
    @Test
    fun calorieCardStates() {
        var opened = 0
        val preparing = calorieOf(500).copy(goalReady = false, targetKcal = null, remainingKcal = null)
        show(state.copy(calorie = preparing), onOpenTargetCalorie = { opened++ })
        compose.onAllNodesWithText(HomeTexts.GOAL_CALCULATING).assertCountEquals(1)
        toggleSheet()
        // 펼치면 장면의 값은 시트에 덮여 낭독에서 빠지고 카드의 값만 남는다
        compose.onAllNodesWithText(HomeTexts.GOAL_CALCULATING).assertCountEquals(1)
        // 목표가 없으면 카드를 눌러도 목표 칼로리로 가지 않는다(리뷰 F3: 실제로 누른다)
        val calorieCard = card("하루 목표를 계산하고 있어요")
        calorieCard.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        calorieCard.performScrollTo().performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(0, opened)
    }

    // T12
    @Test
    fun calorieCardShowsOverAndRecalc() {
        show(state.copy(calorie = calorieOf(2300), recalcPending = true), onOpenTargetCalorie = {})
        compose.onNodeWithText(HomeTexts.OVER_TITLE).assertIsDisplayed()
        toggleSheet()
        compose.onNodeWithText("kcal ${HomeTexts.CALORIE_OVER}", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText(HomeTexts.RECALC_PENDING, useUnmergedTree = true).assertExists()
    }

    // T13
    @Test
    fun badgeCardShowsRecentBadge() {
        val badge = HomeBadge("식단 3일 연속", Instant.parse("2026-10-18T03:00:00Z"))
        show(state.copy(streaks = streaksAt(7, 2, at.toString()).copy(earnedBadgeCount = 4, recentBadge = badge)))
        toggleSheet()
        card("성장 길 열기").performScrollTo()
        compose.onNodeWithText(HomeTexts.badgeEarned("식단 3일 연속"), useUnmergedTree = true).assertExists()
        compose.onNodeWithText("3일 전", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(HomeTexts.CARD_NEW_BADGE, useUnmergedTree = true).assertExists()
    }

    // T13
    @Test
    fun badgeCardFallsBackToCount() {
        val old = HomeBadge("식단 3일 연속", Instant.parse("2026-10-11T03:00:00Z"))
        show(state.copy(streaks = streaksAt(7, 2, at.toString()).copy(earnedBadgeCount = 4, recentBadge = old)))
        toggleSheet()
        compose.onNodeWithText("받은 뱃지 4개", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(HomeTexts.CARD_NEW_BADGE, useUnmergedTree = true).assertDoesNotExist()
    }

    // T13
    @Test
    fun badgeCardWithoutBadges() {
        show()
        toggleSheet()
        compose.onNodeWithText(HomeTexts.NO_BADGE, useUnmergedTree = true).assertExists()
    }

    // T14, S15P31E101-602 T6. "N일 연속"은 스트릭 상세로 가지 않고 홈 위에 시트를 띄운다. 길게 누르면 개발 메뉴다
    @Test
    fun streakRowOpensStreakSheetAndDevMenu() {
        var diet = 0
        var devMenu = 0
        show(actions = HomeActions(onOpenDevMenu = { devMenu++ }), onOpenDietStreak = { diet++ })
        val row = compose.onNodeWithContentDescription(HomeTexts.streakRowDescription(7))
        row.performTouchInput { longClick() }
        row.performClick()
        compose.waitForIdle()
        assertEquals(listOf(0, 1), listOf(diet, devMenu))
        compose.onNodeWithText(HomeTexts.streakSheetHeadline(7)).assertExists()
    }

    private val sheetStreaks =
        streaksAt(12, 3, at.toString()).copy(nextDietBadge = HomeNextBadge("식단 30일", 18))

    private fun openStreakSheet(uiState: HomeUiState = state.copy(streaks = sheetStreaks)) {
        show(uiState)
        compose.onNodeWithContentDescription(HomeTexts.streakRowDescription(requireNotNull(uiState.streaks).dietDays)).performClick()
        compose.waitForIdle()
    }

    // S15P31E101-602 T6. 시트가 식단 일수, 운동 스트릭, 다음 뱃지와 남은 날을 보인다
    @Test
    fun streakSheetShowsStreaksAndNextBadge() {
        openStreakSheet()
        listOf(
            HomeTexts.streakSheetHeadline(12),
            HomeTexts.STREAK_SHEET_WORKOUT,
            "3주",
            HomeTexts.STREAK_SHEET_NEXT_BADGE,
            "식단 30일",
            "18일 남음",
        ).forEach { compose.onNodeWithText(it).assertExists() }
    }

    // S15P31E101-602 T7. 닫기 버튼으로 홈에 돌아온다
    @Test
    fun streakSheetClosesWithButton() {
        openStreakSheet()
        compose.onNodeWithText(HomeTexts.STREAK_SHEET_CLOSE).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.streakSheetHeadline(12)).assertDoesNotExist()
        compose.onNodeWithContentDescription(HomeTexts.streakRowDescription(12)).assertExists()
    }

    // S15P31E101-602 T8. 뒤로 가기는 앱을 떠나지 않고 시트만 닫는다
    @Test
    fun streakSheetClosesWithBack() {
        openStreakSheet()
        compose.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.streakSheetHeadline(12)).assertDoesNotExist()
        compose.onNodeWithContentDescription(HomeTexts.streakRowDescription(12)).assertExists()
    }

    // S15P31E101-602 T9. 다음 뱃지가 없으면 그 줄이 없다
    @Test
    fun streakSheetHidesNextBadgeWhenAbsent() {
        openStreakSheet(state.copy(streaks = sheetStreaks.copy(nextDietBadge = null)))
        compose.onNodeWithText(HomeTexts.STREAK_SHEET_NEXT_BADGE).assertDoesNotExist()
        compose.onNodeWithText(HomeTexts.STREAK_SHEET_WORKOUT).assertExists()
    }

    // S15P31E101-602 T9. 지급 대기면 뱃지 이름만 보이고 남은 날은 없다
    @Test
    fun streakSheetWaitingBadgeHasNoRemaining() {
        openStreakSheet(state.copy(streaks = sheetStreaks.copy(nextDietBadge = HomeNextBadge("식단 30일", null))))
        compose.onNodeWithText("식단 30일").assertExists()
        compose.onNodeWithText("남음", substring = true).assertDoesNotExist()
    }

    // S15P31E101-602 T10. 이번 주 판정을 받지 못했으면 요일 칸을 그리지 않는다
    @Test
    fun streakSheetWithoutWeekHasNoDays() {
        openStreakSheet(state.copy(streaks = sheetStreaks, dietWeek = null))
        compose.onNodeWithText(HomeTexts.streakSheetHeadline(12)).assertExists()
        compose.onAllNodesWithContentDescription("이번 주 식단", substring = true).assertCountEquals(0)
    }

    // S15P31E101-602 T10 대조, 리뷰 F1. 판정이 있으면 요일 칸을 그리고, 판정 없는 날과 앞날을 미달성으로 읽지 않는다
    @Test
    fun streakSheetDaysReadOnlyServerJudgments() {
        // 2026-10-21은 수요일. 월요일 판정 없음, 화요일 미달성, 수요일 오늘, 목~일 예정
        openStreakSheet(state.copy(streaks = sheetStreaks, dietWeek = HomeDietWeek(today, mapOf(today.minusDays(1) to false), at)))
        compose
            .onNodeWithContentDescription(
                "이번 주 식단, 월 판정 없음, 화 미달성, 수 오늘, 목 예정, 금 예정, 토 예정, 일 예정",
            ).assertExists()
        compose.onAllNodesWithContentDescription("미완료", substring = true).assertCountEquals(0)
    }

    // S15P31E101-602 T10 대조. 달성한 날을 달성으로 읽는다
    @Test
    fun streakSheetDaysReadAchieved() {
        openStreakSheet()
        compose.onNodeWithContentDescription("월 달성, 화 미달성, 수 오늘", substring = true).assertExists()
    }

    // T14
    @Test
    fun streakRowHasNoLongClickWithoutDevMenu() {
        show()
        compose
            .onNodeWithContentDescription(HomeTexts.streakRowDescription(7))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
    }

    // T15
    @Test
    fun offlineSceneShowsBannerAndSleeps() {
        show(state.copy(isOffline = true, lastMeal = recommended()))
        compose.onNodeWithText(HomeTexts.offlineSceneBanner(at)).assertIsDisplayed()
        compose.onNodeWithContentDescription(HomeTexts.SLEEPING_KKUGI).assertExists()
        compose.onNodeWithContentDescription("꾸기:", substring = true).assertDoesNotExist()
        toggleSheet()
        card("7일 연속").assertExists()
    }

    // T16
    @Test
    fun generalErrorRetriesWithoutInventingValues() {
        var retries = 0
        show(HomeUiState(hasError = true, calorieError = true), HomeActions(onRetry = { retries++ }))
        compose.onNodeWithText("잠깐 문제가 생겼어요").assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.RETRY).performScrollTo().performClick()
        compose.onNodeWithText("홈으로").performScrollTo().performClick()
        assertEquals(2, retries)
        compose.onNodeWithText(HomeTexts.SUMMARY_TITLE).assertIsDisplayed()
        card("2 / 3회 이번 주").assertDoesNotExist()
    }

    // T17
    @Test
    fun largeTextReachesLastCard() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                GTheme { GHomeScreen(state.copy(dietWeek = null, workoutWeek = null), HomeActions(), clock = clock) }
            }
        }
        toggleSheet()
        card("성장 길 열기").performScrollTo().assertIsDisplayed()
        card("2 / 3회 이번 주").assertDoesNotExist()
    }

    // T18
    @Test
    fun refreshActionForTalkBack() {
        var refreshes = 0
        show(actions = HomeActions(onRefresh = { refreshes++ }))
        val node =
            compose
                .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
                .fetchSemanticsNode()
        compose.runOnIdle {
            node.config[SemanticsActions.CustomActions]
                .single { it.label == HomeTexts.REFRESH_ACTION }
                .action()
        }
        assertEquals(1, refreshes)
    }

    private fun recommended(): HomeLastMeal {
        val per100 = HomeMealNutrition(BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4"))
        val portion = HomeMealNutrition(BigDecimal("350"), BigDecimal("50"), BigDecimal("12.5"), BigDecimal("10"))
        return HomeLastMeal(LastMealStatus.RECOMMENDED, false, HomeLastMealFood(42, "김밥", 250, portion, per100), "부족한 영양 보충")
    }
}
