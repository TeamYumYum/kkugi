package com.nyamnyam.feature.home.ui.home

import androidx.activity.ComponentActivity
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
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.streaksAt
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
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
        onOpenChat: () -> Unit = {},
        onNotificationClick: (com.nyamnyam.feature.home.data.model.HomeNotification) -> Unit = {},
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
                    onOpenChat = onOpenChat,
                    onNotificationClick = onNotificationClick,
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
        compose.onNodeWithText("꾸기 챗봇").assertExists()
        // 펼친 시트가 덮은 말풍선과 큰 숫자는 낭독하지 않는다(리뷰 F6)
        compose.onNodeWithContentDescription("꾸기:", substring = true).assertDoesNotExist()
        compose.onAllNodesWithText("820").assertCountEquals(0)
    }

    // T7
    @Test
    fun collapsedShowsOnlySheetHeader() {
        show()
        compose.onNodeWithText(HomeTexts.SUMMARY_TITLE).assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.REMAINING_TITLE).assertIsDisplayed()
        compose.onNodeWithText("820").assertIsDisplayed()
        compose.onNodeWithContentDescription(HomeTexts.streakRowDescription(7, 2)).assertIsDisplayed()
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
        compose.onNodeWithText("꾸기 챗봇").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithText("꾸기 챗봇").assertExists()
        compose.onNodeWithText(HomeTexts.SUMMARY_TITLE).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("꾸기 챗봇").assertDoesNotExist()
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
        compose.onNodeWithText("꾸기 챗봇").assertExists()
        compose.runOnIdle {
            val back = requireNotNull(dispatcher)
            assertTrue(back.hasEnabledCallbacks())
            back.onBackPressed()
        }
        compose.waitForIdle()
        compose.onNodeWithText("꾸기 챗봇").assertDoesNotExist()
        // 접힌 뒤에는 뒤로 가기를 가로채지 않아 앱 이동(종료)이 그대로 일어난다
        compose.runOnIdle { assertFalse(requireNotNull(dispatcher).hasEnabledCallbacks()) }
    }

    @Test
    fun cardsAppearInPlanOrderAndChatOpens() {
        var chats = 0
        show(state.copy(lastMeal = recommended()), onOpenChat = { chats++ })
        toggleSheet()
        compose.onNodeWithText("꾸기 챗봇").performClick()
        assertEquals(1, chats)
        val chat = compose.onNodeWithText("꾸기 챗봇").getUnclippedBoundsInRoot().top
        val report = compose.onNodeWithText(HomeTexts.WEEKLY_REPORT).getUnclippedBoundsInRoot().top
        val meal = compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_RECORD, substring = true).getUnclippedBoundsInRoot().top
        val notifications = compose.onNodeWithText("알림").getUnclippedBoundsInRoot().top
        assertTrue(chat < report && report < meal && meal < notifications)
    }

    @Test
    fun noRecommendationLeavesTwoCardsAndEmptyNotifications() {
        show()
        toggleSheet()
        compose.onNodeWithText("꾸기 챗봇").assertExists()
        compose.onNodeWithText(HomeTexts.WEEKLY_REPORT).assertExists().assertHasNoClickAction()
        compose.onNodeWithText("아직 리포트가 없어요").assertExists()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_TITLE).assertDoesNotExist()
        compose.onNodeWithText("새 알림이 없어요").performScrollTo().assertIsDisplayed()
        listOf(HomeTexts.CARD_CALORIE, HomeTexts.CARD_DIET, HomeTexts.CARD_WORKOUT, HomeTexts.CARD_NEW_BADGE).forEach {
            compose.onNodeWithText(it).assertDoesNotExist()
        }
    }

    @Test
    fun weeklyReportCardOpensItsWeek() {
        val opened = mutableListOf<LocalDate>()
        val week = LocalDate.parse("2026-11-02")
        show(state.copy(latestReportWeek = week), onOpenWeeklyReport = { opened += it })
        toggleSheet()
        compose.onNodeWithText("11월 2일 주").assertExists()
        compose.onNodeWithText(HomeTexts.WEEKLY_REPORT).performScrollTo().performClick()
        assertEquals(listOf(week), opened)
    }

    @Test
    fun lastMealRecordsAndSwipeDismissalSurvivesSheetReopening() {
        val recorded = mutableListOf<HomeLastMealFood>()
        show(state.copy(lastMeal = recommended()), onLastMeal = { recorded += it })
        toggleSheet()
        card(HomeTexts.LAST_MEAL_RECORD).performScrollTo().performClick()
        assertEquals(listOf("김밥"), recorded.map { it.name })
        card(HomeTexts.LAST_MEAL_RECORD).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        card(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
        toggleSheet()
        toggleSheet()
        card(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
        compose.onNodeWithText("꾸기 챗봇").assertExists()
        compose.onNodeWithText(HomeTexts.WEEKLY_REPORT).assertExists()
    }

    @Test
    fun notificationsAreNewestFirstAndUnreadIsMarkedAndClickable() {
        val older =
            com.nyamnyam.feature.home.ui.notification
                .notification(1, "2026-11-01T12:00:00+09:00", read = true)
        val newest =
            com.nyamnyam.feature.home.ui.notification
                .notification(2, "2026-11-03T12:00:00+09:00", type = "BADGE")
        val middle =
            com.nyamnyam.feature.home.ui.notification
                .notification(3, "2026-11-02T12:00:00+09:00", read = true)
        val opened = mutableListOf<Long>()
        var inbox = 0
        show(state.copy(notifications = listOf(older, newest, middle)), onNotificationClick = {
            opened += it.id
        }, onOpenNotifications = { inbox++ })
        toggleSheet()
        card("제목 2").performScrollTo()
        assertTrue(card("제목 2").getUnclippedBoundsInRoot().top < card("제목 3").getUnclippedBoundsInRoot().top)
        assertTrue(card("제목 3").getUnclippedBoundsInRoot().top < card("제목 1").getUnclippedBoundsInRoot().top)
        compose.onAllNodesWithContentDescription("안 읽음", substring = true).assertCountEquals(1)
        card("제목 2").performClick()
        assertEquals(listOf(2L), opened)
        compose.onNodeWithText("모두 보기 ›").performScrollTo().performClick()
        assertEquals(1, inbox)
    }

    @Test
    fun remainingCaloriesOpenTarget() {
        var opened = 0
        show(onOpenTargetCalorie = { opened++ })
        compose.onNodeWithText("820").performClick()
        assertEquals(1, opened)
    }

    // S15P31E101-664 T1·T2. 상단 칩 두 개가 식단 일수와 운동 주수를 보이고, 누르면 통합 스트릭 화면으로 간다. 길게 누르면 개발 메뉴다
    @Test
    fun streakChipsOpenStreakScreenAndDevMenu() {
        var diet = 0
        var devMenu = 0
        show(actions = HomeActions(onOpenDevMenu = { devMenu++ }), onOpenDietStreak = { diet++ })
        val row = compose.onNodeWithContentDescription(HomeTexts.streakRowDescription(7, 2))
        row.performTouchInput { longClick() }
        row.performClick()
        compose.waitForIdle()
        assertEquals(listOf(1, 1), listOf(diet, devMenu))
        compose.onNodeWithText("7일", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("2주", useUnmergedTree = true).assertExists()
    }

    // T14
    @Test
    fun streakRowHasNoLongClickWithoutDevMenu() {
        show()
        compose
            .onNodeWithContentDescription(HomeTexts.streakRowDescription(7, 2))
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
        compose.onNodeWithText("꾸기 챗봇").assertExists()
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
        compose.onNodeWithText("모두 보기 ›").performScrollTo().assertIsDisplayed()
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
