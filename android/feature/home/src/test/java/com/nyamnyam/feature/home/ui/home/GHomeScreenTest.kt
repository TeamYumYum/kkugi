package com.nyamnyam.feature.home.ui.home

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.LocalGTabBarInset
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.streaksAt
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeLastMealPage
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.ui.notification.notification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
import kotlin.math.abs

/**
 * E05 홈(시안 `e05-final.html`). 정원 위의 위쪽 줄, 종 아래 레일, 펼치는 마지막 끼니 카드를 본다.
 *
 * 시안 G의 요약 시트·말풍선·남은 칼로리 숫자를 보던 테스트(T5~T8, 카드 순서, 지난주 리포트 카드, 알림 목록, 남은 칼로리 누르기)는
 * E05가 그 요소를 홈에서 뺐으므로 "없다"는 확인([removedElementsAreGone])과 레일·카드 테스트로 바꿨다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class GHomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    /** 2026-11-14 한국 시간 18:00. 추천은 17:00에 왔고 22:00에 거둔다 */
    private val at = Instant.parse("2026-11-14T09:00:00Z")
    private val clock = Clock.fixed(at, ZoneOffset.UTC)
    private val arrivedAt = Instant.parse("2026-11-14T08:00:00Z")
    private val state =
        HomeUiState(
            calorie = calorieOf(1280),
            streaks = streaksAt(7, 2, at.toString()),
        )

    private fun food(
        id: Long,
        name: String,
        grams: Int,
        kcal: String,
        count: Int? = null,
    ): HomeLastMealFood {
        val portion = HomeMealNutrition(BigDecimal(kcal), BigDecimal("62.4"), BigDecimal("30"), BigDecimal("17.6"))
        return HomeLastMealFood(id, name, grams, portion, portion, count)
    }

    private val salmon = food(1, "연어 포케", 400, "560")
    private val egg = food(2, "삶은 달걀", 100, "155", count = 2)
    private val tofu = food(3, "두부 샐러드", 250, "210")

    private fun page(
        vararg foods: HomeLastMealFood,
        reason: String = "모자란 단백질과 지방을 한 그릇으로 채울 수 있어요",
    ) = HomeLastMealPage(arrivedAt, foods.toList(), reason, false, false, emptyList())

    private fun meal(
        pages: List<HomeLastMealPage> = listOf(page(salmon, egg)),
        refreshRemaining: Int = 3,
        refreshing: Boolean = false,
    ) = HomeLastMeal(
        status = LastMealStatus.RECOMMENDED,
        hidden = false,
        food = pages.first().foods.first(),
        reason = pages.first().reason,
        pages = pages,
        refreshRemaining = refreshRemaining,
        refreshing = refreshing,
    )

    private fun withCard(
        meal: HomeLastMeal = meal(),
        page: Int = meal.pages.lastIndex,
    ) = state.copy(lastMeal = meal, lastMealVisible = true, lastMealPage = page)

    private fun show(
        uiState: HomeUiState = state,
        actions: HomeActions = HomeActions(),
        clock: Clock = this.clock,
        onOpenDietStreak: () -> Unit = {},
        onLastMeal: (List<HomeLastMealFood>) -> Unit = {},
        onLastMealRefresh: () -> Unit = {},
        onLastMealPageSelected: (Int) -> Unit = {},
        onOpenWeeklyReport: (LocalDate) -> Unit = {},
        onOpenNotifications: () -> Unit = {},
        onOpenChat: () -> Unit = {},
        horizontalInsets: WindowInsets = WindowInsets(0),
        bottomInsets: WindowInsets = WindowInsets(0),
    ) {
        compose.setContent {
            GTheme {
                GHomeScreen(
                    uiState,
                    actions,
                    onOpenDietStreak = onOpenDietStreak,
                    onLastMeal = onLastMeal,
                    onLastMealRefresh = onLastMealRefresh,
                    onLastMealPageSelected = onLastMealPageSelected,
                    onOpenWeeklyReport = onOpenWeeklyReport,
                    onOpenNotifications = onOpenNotifications,
                    onOpenChat = onOpenChat,
                    clock = clock,
                    horizontalInsets = horizontalInsets,
                    bottomInsets = bottomInsets,
                )
            }
        }
    }

    @Test
    fun portraitBottomInsetKeepsGardenFullHeightAndCardSafe() {
        assertBottomInset()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun landscapeBottomInsetKeepsGardenFullHeightAndCardSafe() {
        assertBottomInset()
    }

    private fun assertBottomInset() {
        val bottom = 63
        show(uiState = withCard(), bottomInsets = WindowInsets(bottom = bottom))
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val scene = compose.onNodeWithTag(SCENE_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals(root.bottom, scene.bottom, 1f)
        val card = compose.onNodeWithContentDescription(collapsedDescription)
        card.performScrollTo()
        compose
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
            ).performSemanticsAction(SemanticsActions.ScrollBy) {
                it(0f, Float.MAX_VALUE)
            }
        card.assertIsDisplayed()
        assertTrue(card.fetchSemanticsNode().boundsInRoot.bottom <= root.bottom - bottom + 1f)
        compose.onNodeWithContentDescription(HomeTexts.RAIL_CHAT_DESCRIPTION).performClick()
        expand()
        val record = compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD)
        record.performScrollTo()
        compose
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
            ).performSemanticsAction(SemanticsActions.ScrollBy) {
                it(0f, Float.MAX_VALUE)
            }
        record.assertIsDisplayed()
        assertTrue(record.fetchSemanticsNode().boundsInRoot.bottom <= root.bottom - bottom + 1f)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun leftCutoutKeepsSceneFullWidthAndControlsSafe() {
        assertHorizontalInsets(left = 64, right = 24)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun rightCutoutKeepsSceneFullWidthAndControlsSafe() {
        assertHorizontalInsets(left = 24, right = 64)
    }

    @Test
    fun zeroHorizontalInsetsKeepsPortraitSceneFullWidth() {
        assertHorizontalInsets(left = 0, right = 0)
    }

    private fun assertHorizontalInsets(
        left: Int,
        right: Int,
    ) {
        var notifications = 0
        var chats = 0
        show(
            uiState = withCard(),
            onOpenNotifications = { notifications++ },
            onOpenChat = { chats++ },
            horizontalInsets = WindowInsets(left = left, right = right),
        )
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val scene = compose.onNodeWithTag(SCENE_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals(root.left, scene.left, 1f)
        assertEquals(root.right, scene.right, 1f)
        val bell = compose.onNodeWithContentDescription(HomeTexts.notificationBell(false))
        val chat = compose.onNodeWithContentDescription(HomeTexts.RAIL_CHAT_DESCRIPTION)
        val card = compose.onNodeWithContentDescription(collapsedDescription)
        listOf(bell, chat, card).forEach { node ->
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$bounds / $root, left=$left", bounds.left >= root.left + left)
            assertTrue("$bounds / $root, right=$right", bounds.right <= root.right - right)
        }
        bell.performClick()
        chat.performClick()
        assertEquals(1, notifications)
        assertEquals(1, chats)
    }

    private val collapsedDescription
        get() = HomeTexts.lastMealCardDescription(240, listOf("연어 포케", "삶은 달걀"), BigDecimal("715"))

    private val salmonRow =
        HomeTexts.lastMealFoodDescription("연어 포케", "400g", BigDecimal("560"), BigDecimal("62.4"), BigDecimal("30"), BigDecimal("17.6"))

    private fun expand() {
        compose.onNodeWithContentDescription(collapsedDescription).performClick()
        compose.waitForIdle()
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
                GHomeScreen(state, HomeActions(), onOpenNotifications = { bell++ }, onOpenMy = { my++ }, clock = clock)
            }
        }
        compose.onNodeWithContentDescription(HomeTexts.MY_BUTTON).assertExists().performClick()
        assertEquals(1, my)
        assertEquals(0, bell)
        compose.onNodeWithContentDescription(HomeTexts.notificationBell(false)).assertExists().performClick()
        assertEquals(1, bell)
        assertEquals(1, my)
    }

    // E05. 남은 칼로리 숫자, 오늘 요약 시트, 말풍선, 촬영 입구가 홈에 없다(이전 T6·T7의 의도가 바뀌었다)
    @Test
    fun removedElementsAreGone() {
        show(withCard())
        listOf("오늘 남은 칼로리", "오늘 요약", "820", "꾸기 챗봇", HomeTexts.CAPTURE).forEach {
            compose.onAllNodesWithText(it, substring = true).assertCountEquals(0)
        }
        compose.onAllNodesWithContentDescription("꾸기:", substring = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription(HomeTexts.CAPTURE).assertCountEquals(0)
        compose.onNodeWithContentDescription(HomeTexts.streakRowDescription(7, 2)).assertIsDisplayed()
    }

    // 장면은 보이는 화면 높이로 고정한다. 글자가 커져 위쪽 내용이 길어져도 길이 내용 높이를 따라 내려가지 않는다
    @Test
    fun sceneKeepsViewportHeightWhenContentGrows() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GTheme {
                    GHomeScreen(
                        withCard().copy(isOffline = true, unreadNotificationCount = 1),
                        HomeActions(),
                        clock = clock,
                    )
                }
            }
        }
        expand()
        // 장면은 G 테마(1.2배) 안에 있어 dp가 화면과 다르므로 픽셀로 비교한다
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val scene = compose.onNodeWithTag(SCENE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("장면 ${scene.height} / 화면 ${root.height}", abs(scene.height - root.height) < 1f)
        // 펼친 카드가 화면보다 길어도 스크롤해서 끝까지 닿는다
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).performScrollTo().assertIsDisplayed()
    }

    // 레일: 대화는 대화를, 리포트는 최신 리포트의 주를 연다. 리포트가 없으면 비활성이다
    @Test
    fun railOpensChatAndReport() {
        var chats = 0
        val opened = mutableListOf<LocalDate>()
        val week = LocalDate.parse("2026-11-02")
        var uiState by mutableStateOf(state)
        compose.setContent {
            GTheme {
                GHomeScreen(uiState, HomeActions(), onOpenChat = { chats++ }, onOpenWeeklyReport = { opened += it }, clock = clock)
            }
        }
        compose.onNodeWithContentDescription(HomeTexts.RAIL_CHAT_DESCRIPTION).performClick()
        assertEquals(1, chats)
        compose.onNodeWithText(HomeTexts.RAIL_CHAT).assertExists()
        compose.onNodeWithContentDescription(HomeTexts.reportRailDescription(false)).assertDoesNotExist()
        assertTrue(opened.isEmpty())

        uiState = state.copy(latestReportWeek = week)
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.reportRailDescription(false)).assertIsEnabled().performClick()
        assertEquals(listOf(week), opened)
    }

    // 안 읽은 주간 리포트 알림이 있으면 리포트 단추가 그렇다고 낭독한다(점). 다른 종류의 안 읽은 알림은 리포트 점을 켜지 않는다
    @Test
    fun reportDotFollowsUnreadWeeklyReportNotification() {
        val week = LocalDate.parse("2026-11-02")
        val badge = notification(1, "2026-11-12T12:00:00+09:00", type = HomeNotification.TYPE_BADGE)
        var uiState by mutableStateOf(state.copy(latestReportWeek = week, notifications = listOf(badge)))
        compose.setContent { GTheme { GHomeScreen(uiState, HomeActions(), clock = clock) } }
        compose.onNodeWithContentDescription(HomeTexts.reportRailDescription(false)).assertExists()

        val report = notification(2, "2026-11-10T09:00:00+09:00", type = HomeNotification.TYPE_WEEKLY_REPORT)
        uiState = uiState.copy(notifications = listOf(badge, report))
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.reportRailDescription(true)).assertExists()

        uiState = uiState.copy(notifications = listOf(badge, report.copy(read = true)))
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.reportRailDescription(false)).assertExists()
    }

    @Test
    fun nightIsDarkFrom2120To0600InKorea() {
        fun dark(utc: String) = isSceneDark(Instant.parse(utc))
        assertFalse(dark("2026-11-14T09:00:00Z")) // 18:00
        assertFalse(dark("2026-11-14T12:19:00Z")) // 21:19
        assertTrue(dark("2026-11-14T12:20:00Z")) // 21:20
        assertTrue(dark("2026-11-14T20:59:00Z")) // 05:59
        assertFalse(dark("2026-11-14T21:00:00Z")) // 06:00
    }

    // 카드는 보일 때만 있다
    @Test
    fun cardOnlyWhenVisible() {
        show(state.copy(lastMeal = meal(), lastMealVisible = false))
        compose.onNodeWithTag(CARD_TAG).assertDoesNotExist()
    }

    // 접힌 카드: 두 줄(제목·남은 시간, 음식·열량·"눌러서 보기"). 한 번에 읽히는 단추이고, 레일과 겹치지 않는 폭이다
    @Test
    fun collapsedCardShowsTwoLinesAndLeavesRoomForRail() {
        show(withCard())
        compose
            .onNodeWithContentDescription(collapsedDescription)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
        compose.onNodeWithText("4:00 남음", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("연어 포케 + 삶은 달걀", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("715kcal · 눌러서 보기", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
        val card = compose.onNodeWithTag(CARD_TAG).getUnclippedBoundsInRoot()
        val rail = compose.onNodeWithTag(RAIL_TAG).getUnclippedBoundsInRoot()
        assertTrue("카드 ${card.right} < 레일 ${rail.left}", card.right < rail.left)
        assertTrue(card.height >= 48.dp)
    }

    // 남은 시간이 한 시간 이하면 분으로 보인다
    @Test
    fun timeLeftTurnsToMinutesWithinAnHour() {
        show(withCard(), clock = Clock.fixed(Instant.parse("2026-11-14T12:15:00Z"), ZoneOffset.UTC))
        compose.onNodeWithText("45분 남음", useUnmergedTree = true).assertExists()
    }

    // 누르면 화면 폭으로 펼쳐 음식 전부, 이유, 다시 추천, 이대로 기록, 거두는 시각을 보인다. 펼친 동안 레일이 비켜 숨는다
    @Test
    fun tapExpandsCardToFullWidthAndHidesRail() {
        show(withCard())
        val collapsedWidth = compose.onNodeWithTag(CARD_TAG).getUnclippedBoundsInRoot().width
        expand()
        val expanded = compose.onNodeWithTag(CARD_TAG).getUnclippedBoundsInRoot()
        assertTrue("펼친 폭 ${expanded.width} > 접힌 폭 $collapsedWidth", expanded.width > collapsedWidth)
        compose.onNodeWithContentDescription(salmonRow).assertExists()
        compose.onNodeWithContentDescription("삶은 달걀 2개", substring = true).assertExists()
        compose.onNodeWithText("모자란 단백질과 지방을 한 그릇으로 채울 수 있어요").assertExists()
        compose.onNodeWithContentDescription(HomeTexts.lastMealRefreshDescription(3)).assertIsEnabled()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertIsEnabled()
        compose.onNodeWithText("오후 10:00까지 보여요 · 저녁을 기록하면 사라져요").assertExists()
        compose.onNodeWithContentDescription("4시간 남음").assertExists()
        // 장이 하나면 장 넘김이 없다
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_NEXT).assertDoesNotExist()
        compose.onNodeWithContentDescription(HomeTexts.RAIL_CHAT_DESCRIPTION).assertDoesNotExist()
    }

    // "이대로 기록"은 보던 장의 음식을 모두 넘기고 카드를 접는다
    @Test
    fun recordPassesAllFoodsOfCurrentPage() {
        val recorded = mutableListOf<List<HomeLastMealFood>>()
        show(withCard(meal(listOf(page(salmon), page(tofu, egg))), page = 1), onLastMeal = { recorded += it })
        compose.onNodeWithContentDescription("두부 샐러드", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).performClick()
        assertEquals(listOf(listOf(tofu, egg)), recorded)
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
    }

    // 접기 단추와 카드 바깥 누르기로 접는다. 카드 안을 눌러서는 접히지 않는다
    @Test
    fun collapseButtonAndOutsideTapCollapse() {
        show(withCard())
        expand()
        compose.onNodeWithText("모자란 단백질과 지방을 한 그릇으로 채울 수 있어요").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertExists()
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_COLLAPSE).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
        compose.onNodeWithContentDescription(HomeTexts.RAIL_CHAT_DESCRIPTION).assertExists()

        expand()
        compose.onNodeWithTag(SCRIM_TAG).performTouchInput { click(Offset(centerX, bottom - 20f)) }
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
        compose.onNodeWithTag(SCRIM_TAG).assertDoesNotExist()
    }

    // 뒤로 가기는 펼친 카드부터 접고, 접힌 뒤에는 가로채지 않는다
    @Test
    fun backCollapsesExpandedCard() {
        var dispatcher: OnBackPressedDispatcher? = null
        compose.setContent {
            dispatcher = (LocalContext.current as ComponentActivity).onBackPressedDispatcher
            GTheme { GHomeScreen(withCard(), HomeActions(), clock = clock) }
        }
        compose.runOnIdle { assertFalse(requireNotNull(dispatcher).hasEnabledCallbacks()) }
        expand()
        compose.runOnIdle {
            val back = requireNotNull(dispatcher)
            assertTrue(back.hasEnabledCallbacks())
            back.onBackPressed()
        }
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
        compose.runOnIdle { assertFalse(requireNotNull(dispatcher).hasEnabledCallbacks()) }
    }

    // 다시 추천: 남은 횟수를 보이고, 0이거나 서버가 막으면 비활성, 진행 중이면 진행 안내를 덮고 단추를 막는다
    @Test
    fun refreshButtonStates() {
        var refreshes = 0
        var uiState by mutableStateOf(withCard())
        compose.setContent {
            GTheme { GHomeScreen(uiState, HomeActions(), onLastMealRefresh = { refreshes++ }, clock = clock) }
        }
        expand()
        compose.onNodeWithContentDescription(HomeTexts.lastMealRefreshDescription(3)).performClick()
        assertEquals(1, refreshes)

        uiState = withCard(meal(refreshing = true))
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_REFRESHING).assertExists()
        compose.onNodeWithContentDescription(HomeTexts.lastMealRefreshDescription(3)).assertIsNotEnabled()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertIsNotEnabled()

        uiState = withCard(meal(refreshRemaining = 0))
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_REFRESHING).assertDoesNotExist()
        compose.onNodeWithContentDescription(HomeTexts.lastMealRefreshDescription(0)).assertIsNotEnabled().performClick()
        assertEquals(1, refreshes)
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertIsEnabled()
    }

    // 장이 둘 이상이면 ‹ n/N ›로 넘긴다. 끝 장에서는 그쪽 화살표가 비활성이다
    @Test
    fun pagerSwitchesPages() {
        val selected = mutableListOf<Int>()
        var uiState by mutableStateOf(withCard(meal(listOf(page(salmon), page(tofu))), page = 1))
        compose.setContent {
            GTheme { GHomeScreen(uiState, HomeActions(), onLastMealPageSelected = { selected += it }, clock = clock) }
        }
        compose.onNodeWithContentDescription("두부 샐러드", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.lastMealPageSpoken(2, 2)).assertExists()
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_NEXT).assertIsNotEnabled()
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_PREVIOUS).assertIsEnabled().performClick()
        assertEquals(listOf(0), selected)

        uiState = uiState.copy(lastMealPage = 0)
        compose.waitForIdle()
        compose.onNodeWithContentDescription(HomeTexts.lastMealPageSpoken(1, 2)).assertExists()
        compose.onNodeWithContentDescription(salmonRow).assertExists()
        compose.onNodeWithContentDescription(HomeTexts.LAST_MEAL_PREVIOUS).assertIsNotEnabled()
        // 장을 넘겨도 펼친 채로 있다
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertExists()
    }

    // 홈을 보는 중에 카드가 새로 나타나면 잠시 펼쳤다가 저절로 접는다
    @Test
    fun newlyShownCardAutoExpandsThenCollapses() {
        var uiState by mutableStateOf(state.copy(lastMeal = meal(), lastMealVisible = false))
        compose.setContent { GTheme { GHomeScreen(uiState, HomeActions(), clock = clock) } }
        compose.onNodeWithTag(CARD_TAG).assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        uiState = withCard()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertExists()
        compose.mainClock.advanceTimeBy(LAST_MEAL_AUTO_OPEN_MS)
        compose.waitForIdle()
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
        compose.onNodeWithContentDescription(collapsedDescription).assertExists()
    }

    // 이미 보이던 카드(다른 화면에서 돌아옴)는 저절로 펼치지 않는다
    @Test
    fun alreadyVisibleCardStaysCollapsed() {
        show(withCard())
        compose.onNodeWithText(HomeTexts.LAST_MEAL_RECORD).assertDoesNotExist()
    }

    // 스낵바는 떠 있는 탭 바 위로 올라간다
    @Test
    fun snackbarSitsAboveFloatingTabBar() {
        val host = SnackbarHostState()
        var scope: CoroutineScope? = null
        var insetPx = 0f
        compose.setContent {
            scope = rememberCoroutineScope()
            GTheme {
                CompositionLocalProvider(LocalGTabBarInset provides 96.dp) {
                    insetPx = with(LocalDensity.current) { 96.dp.toPx() }
                    GHomeScreen(state, HomeActions(), snackbarHostState = host, clock = clock)
                }
            }
        }
        compose.runOnIdle { requireNotNull(scope).launch { host.showSnackbar("안내 문구") } }
        compose.waitForIdle()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val snackbar = compose.onNodeWithText("안내 문구").fetchSemanticsNode().boundsInRoot
        assertTrue("스낵바 아래 ${snackbar.bottom}, 화면 아래 ${root.bottom}, 여백 $insetPx", root.bottom - snackbar.bottom >= insetPx - 1f)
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

    // T15. 오프라인이면 위쪽 줄 아래에 배너를 보이고 꾸기가 잠든다. 레일은 그대로 쓸 수 있다
    @Test
    fun offlineSceneShowsBannerAndSleeps() {
        val offline = state.copy(isOffline = true)
        val bannerText = HomeTexts.offlineSceneBanner(offline.offlineSince)
        show(offline)
        compose.onNodeWithText(bannerText).assertIsDisplayed()
        compose.onNodeWithContentDescription(HomeTexts.SLEEPING_KKUGI).assertExists()
        val banner = compose.onNodeWithText(bannerText).getUnclippedBoundsInRoot()
        val bell = compose.onNodeWithContentDescription(HomeTexts.notificationBell(false)).getUnclippedBoundsInRoot()
        assertTrue(banner.top >= bell.bottom)
        compose.onNodeWithContentDescription(HomeTexts.RAIL_CHAT_DESCRIPTION).assertExists()
    }

    // 일부만 실패하면 위쪽 줄 아래에 안내를 둔다
    @Test
    fun partialErrorCalloutUnderTopRow() {
        show(state.copy(calorieError = true))
        compose.onNodeWithText(HomeTexts.PARTIAL_ERROR).assertIsDisplayed()
    }

    // T16. 값이 하나도 없이 실패하면 전체 오류 화면이다. "홈으로"는 다시 시도하며 정원 홈으로 돌아간다
    @Test
    fun generalErrorRetriesWithoutInventingValues() {
        var retries = 0
        show(HomeUiState(hasError = true, calorieError = true), HomeActions(onRetry = { retries++ }))
        compose.onNodeWithText("잠깐 문제가 생겼어요").assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.RETRY).performScrollTo().performClick()
        compose.onNodeWithText("홈으로").performScrollTo().performClick()
        assertEquals(2, retries)
        compose.onNodeWithContentDescription(HomeTexts.notificationBell(false)).assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.PARTIAL_ERROR).assertIsDisplayed()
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
}
