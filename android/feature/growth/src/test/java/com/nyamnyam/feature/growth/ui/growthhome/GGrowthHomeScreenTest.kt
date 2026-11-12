package com.nyamnyam.feature.growth.ui.growthhome

import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.math.abs

/** 850ms 걸은 뒤 출발 칸에서 최소한 이만큼은 떨어져 있어야 한다(dp). 한 칸 간격의 4분의 1보다 작게 잡았다. */
private const val MIN_WALK_DP = 10f

/** 선택 걷기를 기다리는 시계 상한. 가장 먼 칸까지 걷는 시간보다 넉넉히 둔다 */
private const val WALK_TIMEOUT_MILLIS = 30_000L

/** S15P31E101-504의 T1~T7은 실제 G 화면을 그려 복원한 요소와 이동을 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GGrowthHomeScreenTest {
    private val walkContent =
        GrowthSamples.ongoing.toContent().copy(
            path =
                listOf(
                    PathBlock(LocalDate.of(2026, 10, 19), BlockKind.DONE),
                    PathBlock(LocalDate.of(2026, 10, 20), BlockKind.DONE, WorkoutBlockMark.WEEKLY_GOAL),
                    PathBlock(LocalDate.of(2026, 10, 21), BlockKind.TODAY),
                ),
        )
    private var previousAnimatorScale: Float? = null

    @After
    fun restoreAnimatorScale() {
        previousAnimatorScale?.let {
            Settings.Global.putFloat(
                ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                it,
            )
        }
    }

    private fun showWalk(
        reducedMotion: Boolean = false,
        onCelebrationDismissed: () -> Unit = {},
    ) {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        previousAnimatorScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, if (reducedMotion) 0f else 1f)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = walkContent),
                    onRefresh = {},
                    onCelebrationDismissed = onCelebrationDismissed,
                )
            }
        }
        advanceFrames()
    }

    // Flush click handling and layout after each manually advanced frame.
    private fun advanceFrames() {
        repeat(2) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
    }

    private fun tapBlock(index: Int) {
        composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(walkContent.path[index])).performClick()
        composeRule.waitForIdle()
        advanceFrames()
    }

    /**
     * 꾸기가 [index]번 칸에 설 때까지 시계를 조금씩 돌린다.
     *
     * <p>이 테스트는 `mainClock.autoAdvance = false`라 시계가 저절로 가지 않는다. 그래서 `waitUntil`을 쓰면 멈춘
     * 시계를 기다리다 시간이 넘는다. 대신 시계를 200ms씩 밀면서 도착했는지 본다. 한 번에 크게 점프시키면 걷기
     * 애니메이션이 진행되지 않고 출발 칸에 머문다.
     *
     * <p>고정 횟수로 돌리면 걷는 거리가 길 때 도착 전에 빠져나온다(S15P31E101-628). 걷는 꾸기가 사라졌는지만
     * 보는 것도 모자라다. 부르는 순간 아직 걷기가 시작되지 않았으면 시계를 한 번도 밀지 않고 빠져나온다.
     * 그래서 도착 칸을 받아 그 칸에 설 때까지 기다린다.
     *
     * <p>이미 그 칸에 서 있으면 바로 돌아온다. 같은 칸을 다시 눌러 걷기가 일어나지 않는 경우다.
     */
    private fun finishSelectionWalk(index: Int) {
        val deadline = composeRule.mainClock.currentTime + WALK_TIMEOUT_MILLIS
        while (!isStandingOn(index)) {
            assertTrue(
                "시계로 ${WALK_TIMEOUT_MILLIS}ms가 지나도 꾸기가 ${index}번 칸에 서지 않았다",
                composeRule.mainClock.currentTime < deadline,
            )
            composeRule.mainClock.advanceTimeBy(200)
            advanceFrames()
        }
        advanceFrames()
    }

    /**
     * 걷기가 끝났고 선 꾸기가 [index]번 칸에 가장 가까운지. 아직 걷는 중이면 거짓이다.
     *
     * <p>축하 덮개가 떠 있으면 칸 위치를 잴 수 없다. 덮개가 길을 가려 블럭이 화면 노드에서 사라지기 때문이다.
     * 덮개는 도착한 뒤에만 뜨므로 이때는 걷기가 끝난 것으로 본다.
     */
    private fun isStandingOn(index: Int): Boolean {
        val walking = composeRule.onAllNodesWithTag("growth-path-walking-kkugi", useUnmergedTree = true)
        if (walking.fetchSemanticsNodes().isNotEmpty()) return false
        if (composeRule.onAllNodesWithTag("growth-celebration-overlay").fetchSemanticsNodes().isNotEmpty()) return true
        val standing = composeRule.onAllNodesWithTag("growth-path-kkugi", useUnmergedTree = true)
        if (standing.fetchSemanticsNodes().isEmpty()) return false
        return nearestBlockToKkugi() == index
    }

    /**
     * Checks that the nearest block to Kkugi is [index], using unclipped layout centers.
     * Clipped bounds can collapse to zero outside the scroll viewport and misidentify the block.
     * Every block remains in the comparison, so arriving at another block still fails.
     */
    private fun assertStandingOn(index: Int) {
        assertEquals(index, nearestBlockToKkugi())
        composeRule.onAllNodesWithTag("growth-path-walking-kkugi", useUnmergedTree = true).assertCountEquals(0)
    }

    /** 선 꾸기에게 가장 가까운 칸. 잘린 경계는 스크롤 영역 밖에서 0이 되므로 잘리지 않은 배치 중심으로 잰다 */
    private fun nearestBlockToKkugi(): Int? {
        val kkugi = composeRule.onNodeWithTag("growth-path-kkugi", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val kkugiCenterX = (kkugi.left.value + kkugi.right.value) / 2f
        return walkContent.path.indices.minByOrNull { i ->
            val b =
                composeRule
                    .onNodeWithContentDescription(
                        GrowthHomeTexts.blockDescription(walkContent.path[i]),
                    ).getUnclippedBoundsInRoot()
            abs(kkugiCenterX - (b.left.value + b.right.value) / 2f)
        }
    }

    @Test
    fun tappingBlockMovesKkugiThere() {
        showWalk()
        tapBlock(0)
        finishSelectionWalk(0)
        assertStandingOn(0)
        tapBlock(2)
        composeRule.onNodeWithTag("growth-path-walking-kkugi", useUnmergedTree = true).assertExists()
        finishSelectionWalk(2)
        assertStandingOn(2)
    }

    @Test
    fun tappingEarlierBlockWalksBackward() {
        showWalk()
        val start = composeRule.onNodeWithTag("growth-path-kkugi", useUnmergedTree = true).getBoundsInRoot().left
        tapBlock(0)
        composeRule.mainClock.advanceTimeBy(850)
        val moving = composeRule.onNodeWithTag("growth-path-walking-kkugi", useUnmergedTree = true).getBoundsInRoot().left
        assertTrue(moving < start)
        finishSelectionWalk(0)
        assertStandingOn(0)
    }

    /**
     * 왼쪽으로 걷는 동안 꾸기가 출발 칸과 목적지 칸 사이에 있는지 본다.
     *
     * <p>[tappingEarlierBlockWalksBackward]는 "왼쪽으로 갔다"만 보므로, 꾸기가 길 밖으로 날아가도 통과한다.
     * 실제로 S15P31E101-539에서 그런 일이 있었다(S15P31E101-548).
     *
     * <p>블럭 노드가 아니라 선 꾸기의 좌표를 기준으로 삼는다. 블럭과 꾸기는 가로 스크롤 안에서 재는 시점이
     * 달라 바로 견줄 수 없다.
     */
    @Test
    fun walkingLeftKeepsKkugiBetweenBlocks() {
        showWalk()
        val right = standingCenterX(2)
        val left = standingCenterX(0)
        val from = standingCenterX(2)
        tapBlock(0)
        composeRule.mainClock.advanceTimeBy(850)
        assertWalkingBetween(left, right, from)
    }

    /** 오른쪽으로 걸을 때도 같은 조건을 지킨다. */
    @Test
    fun walkingRightKeepsKkugiBetweenBlocks() {
        showWalk()
        val right = standingCenterX(2)
        val from = standingCenterX(0)
        tapBlock(2)
        composeRule.mainClock.advanceTimeBy(850)
        assertWalkingBetween(from, right, from)
    }

    /** [index]번 칸까지 걸어가 선 꾸기의 가로 중심. */
    private fun standingCenterX(index: Int): Float {
        tapBlock(index)
        finishSelectionWalk(index)
        val b = composeRule.onNodeWithTag("growth-path-kkugi", useUnmergedTree = true).getUnclippedBoundsInRoot()
        return (b.left.value + b.right.value) / 2f
    }

    /**
     * 걷는 꾸기의 가로 중심이 [left]와 [right] 사이에 있고, 출발한 [from]에서 떠났는지 본다.
     *
     * <p>범위만 보면 출발 칸에 멈춰 있어도 통과한다(리뷰 F1). 그래서 떠났는지를 함께 본다.
     */
    private fun assertWalkingBetween(
        left: Float,
        right: Float,
        from: Float,
    ) {
        val b = composeRule.onNodeWithTag("growth-path-walking-kkugi", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val center = (b.left.value + b.right.value) / 2f
        assertTrue("걷는 꾸기가 길 왼쪽 밖에 있다: $center < $left", center >= left)
        assertTrue("걷는 꾸기가 길 오른쪽 밖에 있다: $center > $right", center <= right)
        assertTrue("걷는 꾸기가 출발 칸을 떠나지 않았다: $center ≈ $from", abs(center - from) > MIN_WALK_DP)
    }

    @Test
    fun goldBlockReplaysCelebration() {
        showWalk()
        repeat(2) {
            tapBlock(1)
            if (it == 0) {
                composeRule.onNodeWithTag("growth-path-walking-kkugi", useUnmergedTree = true).assertExists()
                composeRule.onAllNodesWithTag("growth-celebration-overlay").assertCountEquals(0)
            }
            finishSelectionWalk(1)
            composeRule.onNodeWithTag("growth-celebration-overlay").performClick()
            advanceFrames()
            composeRule.onAllNodesWithTag("growth-celebration-overlay").assertCountEquals(0)
        }
    }

    @Test
    fun replayedCelebrationDoesNotConsumeAutoPlay() {
        var dismissed = 0
        showWalk(onCelebrationDismissed = { dismissed++ })
        tapBlock(1)
        finishSelectionWalk(1)
        composeRule.onNodeWithTag("growth-celebration-overlay").performClick()
        advanceFrames()
        composeRule.onAllNodesWithTag("growth-celebration-overlay").assertCountEquals(0)
        assertEquals(0, dismissed)
        assertStandingOn(1)
    }

    @Test
    fun plainBlockDoesNotReplayCelebration() {
        showWalk()
        tapBlock(0)
        finishSelectionWalk(0)
        assertStandingOn(0)
        composeRule.onAllNodesWithTag("growth-celebration-overlay").assertCountEquals(0)
    }

    @Test
    fun reducedMotionPlacesKkugiWithoutWalking() {
        showWalk(reducedMotion = true)
        tapBlock(0)
        assertStandingOn(0)
        tapBlock(1)
        composeRule.onAllNodesWithTag("growth-path-walking-kkugi", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("growth-celebration-overlay").assertExists()
    }

    @Test
    fun blockStillShowsDayDescription() {
        showWalk()
        val description = GrowthHomeTexts.blockDescription(walkContent.path[0])
        // The block description exists before selection; assert the new callout text.
        composeRule.onAllNodesWithText(description).assertCountEquals(0)
        tapBlock(0)
        composeRule.onNodeWithText(description).assertExists()
    }

    @Test
    fun loadingShowsSkeleton() {
        composeRule.setContent { GTheme { GGrowthHomeScreen(GrowthHomeUiState(isLoading = true), {}) } }
        composeRule.onNodeWithTag("growth-loading-path").assertIsDisplayed()
        composeRule.onAllNodesWithTag("growth-loading-block").assertCountEquals(4)
        composeRule.onAllNodesWithTag("growth-loading-card").assertCountEquals(2)
        composeRule.onAllNodesWithTag("growth-loading-caption").assertCountEquals(2)
        composeRule.onAllNodesWithText("성장 기록을 불러오는 중이에요").assertCountEquals(0)
    }

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun celebrationCoversContent() {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(
                        content = GrowthSamples.ongoing.toContent().copy(workoutAchievedThisWeek = true, workoutStreakWeeks = 1),
                        celebrating = true,
                    ),
                    onRefresh = {},
                )
            }
        }
        val overlay = composeRule.onNodeWithTag("growth-celebration-overlay")
        overlay.assertIsDisplayed()
        assertEquals(composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot(), overlay.getBoundsInRoot())
        composeRule
            .onNodeWithTag("growth-celebration-kkugi", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(220.dp)
        composeRule
            .onNodeWithText(GrowthHomeTexts.CELEBRATION_TITLE, useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit))
        // 덮개 뒤 카드가 낭독되면 축하 중에도 가려진 본문으로 이동할 수 있으므로 제외를 확인한다.
        composeRule.onAllNodesWithContentDescription("식단 스트릭", substring = true).assertCountEquals(0)
    }

    @Test
    fun tappingOverlayDismissesCelebration() {
        var dismissed = 0
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(
                        content = GrowthSamples.ongoing.toContent().copy(workoutAchievedThisWeek = true, workoutStreakWeeks = 1),
                        celebrating = true,
                    ),
                    onRefresh = {},
                    onCelebrationDismissed = { dismissed++ },
                )
            }
        }
        composeRule.onNodeWithTag("growth-celebration-overlay").performTouchInput { click(Offset(1f, 1f)) }
        assertEquals(1, dismissed)
        composeRule.onNodeWithText(GrowthHomeTexts.CELEBRATION_TITLE, useUnmergedTree = true).performTouchInput { click() }
        assertEquals(2, dismissed)
        composeRule.onNodeWithText("좋아요").performClick()
        assertEquals(3, dismissed)
    }

    /**
     * 축하를 띄운 채 화면을 떠나도 닫힌 것으로 처리한다. 처리하지 않으면 다시 들어올 때 같은 축하가 또 뜬다.
     * 뒤로 가기도 같은 콜백을 쓰지만 단위 테스트에서는 뒤로 가기를 전달할 수 없어 화면 이탈만 확인한다(리뷰 F2).
     */
    @Test
    fun leavingScreenDismissesCelebration() {
        var dismissed = 0
        val onScreen = mutableStateOf(true)
        composeRule.setContent {
            GTheme {
                if (onScreen.value) {
                    GGrowthHomeScreen(
                        GrowthHomeUiState(
                            content = GrowthSamples.ongoing.toContent().copy(workoutAchievedThisWeek = true, workoutStreakWeeks = 1),
                            celebrating = true,
                        ),
                        onRefresh = {},
                        onCelebrationDismissed = { dismissed++ },
                    )
                }
            }
        }
        assertEquals(0, dismissed)
        onScreen.value = false
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
    }

    @Test
    fun cardsAnnounceAsButtons() {
        val news = GrowthNews.DietStreakBroken(previousDays = 9)
        var dietOpened = 0
        var workoutOpened = 0
        var newsDismissed = 0
        val content = GrowthSamples.ongoing.toContent()
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = content, news = news),
                    onRefresh = {},
                    onOpenDietStreak = { dietOpened++ },
                    onOpenWorkoutStreak = { workoutOpened++ },
                    onNewsDismissed = { newsDismissed++ },
                )
            }
        }
        listOf(
            GrowthHomeTexts.cardDescription(
                "식단 스트릭",
                GrowthHomeTexts.dietStreakValue(content.dietStreakDays),
            ),
            GrowthHomeTexts.cardDescription(
                "운동 스트릭",
                GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks),
            ),
            GrowthHomeTexts.newsDescription(news),
        ).forEach { description ->
            composeRule
                .onNodeWithContentDescription(description)
                .performScrollTo()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .performClick()
        }
        assertEquals(2, dietOpened)
        assertEquals(1, workoutOpened)
        assertEquals(1, newsDismissed)
    }

    private val badges =
        listOf(
            BadgeItem("D3", "식단 3일", LocalDate.of(2026, 10, 17), null, false, category = "DIET"),
            BadgeItem("W1", "운동 1주", LocalDate.of(2026, 10, 18), null, false, category = "WORKOUT"),
            BadgeItem("D30", "식단 30일", null, 23, false, category = "DIET", streakUnit = "일"),
            BadgeItem("W4", "운동 4주", null, null, true, category = "WORKOUT"),
        )

    private fun show(
        items: List<BadgeItem> = badges,
        news: GrowthNews? = null,
        onOpenBadges: () -> Unit = {},
        onOpenDietStreak: () -> Unit = {},
        onNewsDismissed: () -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent().copy(badges = items), news = news),
                    onRefresh = {},
                    onOpenBadges = onOpenBadges,
                    onOpenDietStreak = onOpenDietStreak,
                    onNewsDismissed = onNewsDismissed,
                )
            }
        }
    }

    // S15P31E101-654 T9·T10. 탭 루트로 열리면 앱바에 뒤로가기를 두지 않는다. 쌓인 화면으로 열면 그대로 남는다
    @Test
    fun backArrowOnlyShowsWhenStacked() {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
                    onRefresh = {},
                    onBack = null,
                )
            }
        }
        composeRule.onAllNodesWithContentDescription("뒤로").assertCountEquals(0)
    }

    // 리뷰 F2. onBack을 생략해도 화살표가 없어야 한다. 기본값을 {}로 되돌리면 이 검사가 실패한다
    @Test
    fun backArrowIsAbsentWhenOnBackOmitted() {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
                    onRefresh = {},
                )
            }
        }
        composeRule.onAllNodesWithContentDescription("뒤로").assertCountEquals(0)
    }

    @Test
    fun backArrowCallsBackWhenStacked() {
        var back = 0
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
                    onRefresh = {},
                    onBack = { back++ },
                )
            }
        }
        composeRule.onNodeWithContentDescription("뒤로").assertExists().performClick()
        assertEquals(1, back)
    }

    @Test
    fun badgeRowShowsMedalsNotBanner() {
        show()
        composeRule.onNodeWithText("뱃지 2개 받았어요").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(BadgeTexts.SECTION_LINK).assertIsDisplayed()
        composeRule.onAllNodesWithText(BadgeTexts.COLLECTION_TITLE).assertCountEquals(0)
        badges.forEach { badge ->
            composeRule.onNodeWithText(badge.name).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("growth-badge-${badge.code}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun badgeRowDistinguishesEarned() {
        show()
        composeRule.onAllNodesWithText("받았어요").assertCountEquals(2)
        composeRule.onNodeWithText("23일 남았어요").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("아직이에요").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun emptyBadgeListHidesRow() {
        show(items = emptyList())
        composeRule.onAllNodesWithTag("growth-badge-section").assertCountEquals(0)
        composeRule.onAllNodesWithText(BadgeTexts.SECTION_LINK).assertCountEquals(0)
        composeRule.onAllNodesWithText(BadgeTexts.COLLECTION_TITLE).assertCountEquals(0)
    }

    @Test
    fun badgeRowNavigatesToCollection() {
        var opened = 0
        show(onOpenBadges = { opened++ })
        badges.forEach { badge ->
            composeRule.onNodeWithTag("growth-badge-${badge.code}", useUnmergedTree = true).performScrollTo().performClick()
        }
        composeRule.onNodeWithText(BadgeTexts.SECTION_LINK).performScrollTo().performClick()
        assertEquals(badges.size + 1, opened)
    }

    @Test
    fun newsShowsSectionTitleAndDismissHint() {
        val news = GrowthNews.DietStreakBroken(previousDays = 9)
        var opened = 0
        var dismissed = 0
        show(news = news, onOpenDietStreak = { opened++ }, onNewsDismissed = { dismissed++ })
        composeRule.onNodeWithText(GrowthHomeTexts.NEWS_SECTION_TITLE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(GrowthHomeTexts.NEWS_SECTION_HINT).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(GrowthHomeTexts.newsDescription(news)).performScrollTo().performClick()
        assertEquals(1, opened)
        assertEquals(1, dismissed)
    }

    @Test
    fun newsKindChangesDescription() {
        val news = mutableStateOf<GrowthNews>(GrowthNews.DietStreakBroken(previousDays = 9))
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent(), news = news.value),
                    onRefresh = {},
                )
            }
        }
        // 카드 안의 의미를 하나로 합쳤으므로 내부 아이콘 대신 소식 전체 설명으로 상태 전환을 확인한다.
        composeRule.onNodeWithContentDescription(GrowthHomeTexts.newsDescription(news.value)).performScrollTo().assertIsDisplayed()
        composeRule.runOnIdle { news.value = GrowthNews.DietNewRecord }
        composeRule.onNodeWithContentDescription(GrowthHomeTexts.newsDescription(news.value)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(GrowthHomeTexts.newsDescription(GrowthNews.DietStreakBroken(9))).assertCountEquals(0)
    }

    @Test
    fun streakCardsSitSideBySide() {
        show()
        val content = GrowthSamples.ongoing.toContent()
        val diet =
            composeRule.onNodeWithContentDescription(
                GrowthHomeTexts.cardDescription("식단 스트릭", GrowthHomeTexts.dietStreakValue(content.dietStreakDays)),
            )
        val workout =
            composeRule.onNodeWithContentDescription(
                GrowthHomeTexts.cardDescription("운동 스트릭", GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks)),
            )
        diet.performScrollTo().assertIsDisplayed()
        workout.assertIsDisplayed()
        val dietBounds = diet.getBoundsInRoot()
        val workoutBounds = workout.getBoundsInRoot()
        assertEquals(dietBounds.top, workoutBounds.top)
        assertTrue(dietBounds.left < workoutBounds.left)
        assertTrue(dietBounds.right < workoutBounds.left)
        // DpRect에는 width가 없다. 오른쪽에서 왼쪽을 빼서 두 칸이 같은 너비인지 본다
        assertEquals(dietBounds.right - dietBounds.left, workoutBounds.right - workoutBounds.left)
    }

    @Test
    fun captionAppearsOnceOutsideCards() {
        show()
        val content = GrowthSamples.ongoing.toContent()
        val dietDescription = GrowthHomeTexts.cardDescription("식단 스트릭", GrowthHomeTexts.dietStreakValue(content.dietStreakDays))
        val workoutDescription = GrowthHomeTexts.cardDescription("운동 스트릭", GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks))
        listOf(
            GrowthHomeTexts.dietStreakCaption(content.dietStreakDays),
            GrowthHomeTexts.workoutStreakCaption(content.workoutStreakWeeks, content.workoutAchievedThisWeek),
        ).forEach { caption ->
            composeRule.onAllNodesWithText(caption, useUnmergedTree = true).assertCountEquals(1)
            val node = composeRule.onNodeWithText(caption)
            node.performScrollTo().assertIsDisplayed()
            val captionBounds = node.getBoundsInRoot()
            assertTrue(captionBounds.top >= composeRule.onNodeWithContentDescription(dietDescription).getBoundsInRoot().bottom)
            assertTrue(captionBounds.top >= composeRule.onNodeWithContentDescription(workoutDescription).getBoundsInRoot().bottom)
        }
    }

    @Test
    fun cardDescriptionDoesNotRepeatCaption() {
        show()
        val content = GrowthSamples.ongoing.toContent()
        val captions =
            listOf(
                GrowthHomeTexts.dietStreakCaption(content.dietStreakDays),
                GrowthHomeTexts.workoutStreakCaption(content.workoutStreakWeeks, content.workoutAchievedThisWeek),
            )
        listOf(
            GrowthHomeTexts.cardDescription("식단 스트릭", GrowthHomeTexts.dietStreakValue(content.dietStreakDays)),
            GrowthHomeTexts.cardDescription("운동 스트릭", GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks)),
        ).forEach { expectedDescription ->
            val descriptions =
                composeRule
                    .onNodeWithContentDescription(expectedDescription)
                    .fetchSemanticsNode()
                    .config[SemanticsProperties.ContentDescription]
            assertEquals(listOf(expectedDescription), descriptions)
            captions.forEach { caption ->
                assertFalse(descriptions.any { it.contains(caption) })
            }
        }
    }

    @Test
    fun streakCardsDescribeTheirValues() {
        show()
        val content = GrowthSamples.ongoing.toContent()
        composeRule
            .onNodeWithContentDescription(
                GrowthHomeTexts.cardDescription(
                    "식단 스트릭",
                    GrowthHomeTexts.dietStreakValue(content.dietStreakDays),
                ),
            ).performScrollTo()
            .assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(
                GrowthHomeTexts.cardDescription(
                    "운동 스트릭",
                    GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks),
                ),
            ).performScrollTo()
            .assertIsDisplayed()
    }

    // 리뷰 F1. 서버가 주는 뱃지는 여덟 개다. 한 줄에 다 놓으면 칸이 40dp가 되므로 네 개씩 끊는다
    @Test
    fun eightBadgesStillShowEveryName() {
        val eight =
            (1..8).map { i ->
                BadgeItem(
                    code = "B$i",
                    name = if (i <= 4) "식단 ${i}일" else "운동 ${i}주",
                    earnedOn = if (i <= 2) LocalDate.of(2026, 10, 17) else null,
                    remaining = null,
                    top = false,
                    category = if (i <= 4) "DIET" else "WORKOUT",
                )
            }

        show(items = eight)

        eight.forEach { composeRule.onNodeWithText(it.name).assertExists() }
    }

    // T2(S15P31E101-505, 리뷰 F1). 최초 오류에는 느낌표 표식과 안내, 복구 버튼이 함께 보인다
    @Test
    fun firstErrorShowsIcon() {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(isLoading = false, content = null, hasError = true),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("오류").assertExists()
        composeRule.onNodeWithText("성장 기록을 불러오지 못했어요").assertExists()
        composeRule.onNodeWithText("다시 시도").assertExists()
    }

    @Test
    fun workoutNewsOpensWorkoutStreak() {
        val news = mutableStateOf<GrowthNews?>(GrowthNews.WorkoutStreakBroken(3))
        var workoutOpened = 0
        var dietOpened = 0
        var dismissed = 0
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent(), news = news.value),
                    onRefresh = {},
                    onOpenWorkoutStreak = { workoutOpened++ },
                    onOpenDietStreak = { dietOpened++ },
                    onNewsDismissed = { dismissed++ },
                )
            }
        }
        listOf(GrowthNews.WorkoutStreakBroken(3), GrowthNews.WorkoutNewRecord).forEach { item ->
            composeRule.runOnIdle { news.value = item }
            composeRule.onNodeWithTag("growth-news-workout", useUnmergedTree = true).assertExists()
            composeRule.onNodeWithContentDescription(GrowthHomeTexts.newsDescription(item)).performScrollTo().performClick()
        }
        assertEquals(2, workoutOpened)
        assertEquals(2, dismissed)
        assertEquals(0, dietOpened)
    }
}
