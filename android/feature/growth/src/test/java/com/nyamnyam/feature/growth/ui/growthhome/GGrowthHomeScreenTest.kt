package com.nyamnyam.feature.growth.ui.growthhome

import android.provider.Settings
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import org.junit.After
import org.junit.Assert.assertEquals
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

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun portraitBottomInsetKeepsBackgroundFullHeightAndLastCardSafe() {
        assertBottomInset()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun landscapeBottomInsetKeepsBackgroundFullHeightAndLastCardSafe() {
        assertBottomInset()
    }

    private fun assertBottomInset() {
        val bottom = 63
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = walkContent.copy(badges = emptyList())),
                    onRefresh = {},
                    bottomInsets = WindowInsets(bottom = bottom),
                )
            }
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val content = composeRule.onNodeWithTag("growth-home-content").fetchSemanticsNode().boundsInRoot
        assertEquals(root.bottom, content.bottom, 1f)
        val card = composeRule.onNodeWithTag("growth-day-card")
        card.performScrollTo()
        composeRule
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
            ).performSemanticsAction(SemanticsActions.ScrollBy) {
                it(0f, Float.MAX_VALUE)
            }
        card.assertIsDisplayed()
        assertTrue(card.fetchSemanticsNode().boundsInRoot.bottom <= root.bottom - bottom + 1f)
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
        var opened = 0
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = walkContent),
                    onRefresh = {},
                    onOpenStreak = { opened++ },
                    horizontalInsets = WindowInsets(left = left, right = right),
                )
            }
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val scene = composeRule.onNodeWithTag("growth-path-scene").fetchSemanticsNode().boundsInRoot
        assertEquals(root.left, scene.left, 1f)
        assertEquals(root.right, scene.right, 1f)
        val title = composeRule.onNodeWithText("성장 길")
        val today = composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(walkContent.path.last()))
        val card = composeRule.onNodeWithTag("growth-day-card")
        val link = composeRule.onNodeWithTag("growth-streak-link")
        listOf(title, today, card, link).forEach { node ->
            node.performScrollTo()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$bounds / $root, left=$left", bounds.left >= root.left + left)
            assertTrue("$bounds / $root, right=$right", bounds.right <= root.right - right)
        }
        link.performClick()
        assertEquals(1, opened)
        today.performScrollTo().performClick()
        composeRule.onNodeWithTag("growth-return-today").assertDoesNotExist()
        val earlier = composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(walkContent.path.first()))
        earlier.performScrollTo().performClick()
        val returnButton = composeRule.onNodeWithTag("growth-return-today")
        returnButton.performScrollTo()
        val bounds = returnButton.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.left >= root.left + left)
        assertTrue(bounds.right <= root.right - right)
        returnButton.performClick()
        composeRule.onNodeWithTag("growth-return-today").assertDoesNotExist()
    }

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
        content: GrowthHomeContent = walkContent,
    ) {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        previousAnimatorScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, if (reducedMotion) 0f else 1f)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = content),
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
    fun previousWeekGoldBlockDoesNotReplayThisWeekCelebration() {
        val content =
            walkContent.copy(
                path =
                    listOf(
                        PathBlock(LocalDate.of(2026, 11, 9), BlockKind.DONE),
                        PathBlock(LocalDate.of(2026, 11, 13), BlockKind.DONE, WorkoutBlockMark.WEEKLY_GOAL),
                        PathBlock(LocalDate.of(2026, 11, 16), BlockKind.TODAY),
                    ),
                workoutAchievedThisWeek = false,
            )
        assertPastGoldDoesNotCelebrate(content)
    }

    @Test
    fun previousWeekGoldDoesNotReplayEvenWhenCurrentWeekAchieved() {
        val content =
            walkContent.copy(
                path = walkContent.path.dropLast(1) + PathBlock(LocalDate.of(2026, 10, 26), BlockKind.TODAY),
                workoutAchievedThisWeek = true,
            )
        assertPastGoldDoesNotCelebrate(content)
    }

    @Test
    fun sundayReplaysFridayGoldFromSameWeek() {
        val content =
            walkContent.copy(
                path =
                    listOf(
                        PathBlock(LocalDate.of(2026, 11, 9), BlockKind.DONE),
                        PathBlock(LocalDate.of(2026, 11, 13), BlockKind.DONE, WorkoutBlockMark.WEEKLY_GOAL),
                        PathBlock(LocalDate.of(2026, 11, 15), BlockKind.TODAY),
                    ),
                workoutAchievedThisWeek = true,
            )
        showWalk(reducedMotion = true, content = content)
        composeRule.onAllNodesWithTag("growth-celebration-overlay").assertCountEquals(0)
        composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(content.path[1])).performClick()
        composeRule.waitForIdle()
        advanceFrames()
        composeRule.onNodeWithTag("growth-celebration-overlay").assertExists()
        composeRule.onNodeWithText(GrowthHomeTexts.CELEBRATION_TITLE).assertExists()
    }

    @Test
    fun mondayDoesNotReplayPreviousSundayGold() {
        val content =
            walkContent.copy(
                path =
                    listOf(
                        PathBlock(LocalDate.of(2026, 11, 9), BlockKind.DONE),
                        PathBlock(LocalDate.of(2026, 11, 15), BlockKind.DONE, WorkoutBlockMark.WEEKLY_GOAL),
                        PathBlock(LocalDate.of(2026, 11, 16), BlockKind.TODAY),
                    ),
                workoutAchievedThisWeek = true,
            )
        assertPastGoldDoesNotCelebrate(content)
    }

    private fun assertPastGoldDoesNotCelebrate(content: GrowthHomeContent) {
        showWalk(reducedMotion = true, content = content)
        val block = content.path[1]
        composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(block)).performClick()
        composeRule.waitForIdle()
        advanceFrames()
        composeRule.onAllNodesWithTag("growth-celebration-overlay").assertCountEquals(0)
        composeRule.onAllNodesWithText(GrowthHomeTexts.CELEBRATION_TITLE).assertCountEquals(0)
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardDate(block), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardTitle(block), useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithTag("growth-path-walking-kkugi", useUnmergedTree = true).assertCountEquals(0)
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

    // 날짜 요약 카드는 처음에 오늘을 보이고, 블럭을 누르면 그날로 바뀐다. 블럭 설명 한 줄(GCallout)을 대신한다
    @Test
    fun dayCardShowsTodayThenSelectedDay() {
        showWalk()
        val today = walkContent.path[2]
        val first = walkContent.path[0]
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardDate(today), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardTitle(today), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardDiet(today.kind), useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithText(GrowthHomeTexts.blockDescription(first)).assertCountEquals(0)
        tapBlock(0)
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardDate(first), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardTitle(first), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardWorkout(first.workout), useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithText(GrowthHomeTexts.dayCardDate(today), useUnmergedTree = true).assertCountEquals(0)
    }

    // 카드 전체를 한 번에 읽고, 내용이 바뀌면 화면 읽기 도구가 알린다
    @Test
    fun dayCardIsOnePoliteLiveRegion() {
        showWalk()
        composeRule
            .onNodeWithTag("growth-day-card")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(hasText(GrowthHomeTexts.dayCardTitle(walkContent.path[2])))
    }

    // 꾸기가 선 블럭의 날짜 아래에만 파란 막대가 있다. 다른 블럭으로 걸어가면 막대도 옮겨 간다
    @Test
    fun selectionBarFollowsStandingBlock() {
        showWalk()
        val bar = { composeRule.onNodeWithTag("growth-path-selected", useUnmergedTree = true).getUnclippedBoundsInRoot() }
        val block = { i: Int ->
            composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(walkContent.path[i])).getUnclippedBoundsInRoot()
        }
        composeRule.onAllNodesWithTag("growth-path-selected", useUnmergedTree = true).assertCountEquals(1)
        assertTrue(bar().left >= block(2).left && bar().right <= block(2).right)
        tapBlock(0)
        finishSelectionWalk(0)
        composeRule.onAllNodesWithTag("growth-path-selected", useUnmergedTree = true).assertCountEquals(1)
        assertTrue(bar().left >= block(0).left && bar().right <= block(0).right)
    }

    @Test
    fun loadingShowsSkeleton() {
        composeRule.setContent { GTheme { GGrowthHomeScreen(GrowthHomeUiState(isLoading = true), {}) } }
        composeRule.onNodeWithTag("growth-loading-path").assertIsDisplayed()
        composeRule.onAllNodesWithTag("growth-loading-block").assertCountEquals(4)
        composeRule.onAllNodesWithTag("growth-loading-card").assertCountEquals(1)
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
    @Config(qualifiers = "w640dp-h360dp-land")
    fun landscapeCelebrationKeepsFullBackgroundAndEntireConfirmButtonAboveBottomInset() {
        val bottom = 63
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
                    bottomInsets = WindowInsets(bottom = bottom),
                )
            }
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val overlay = composeRule.onNodeWithTag("growth-celebration-overlay").fetchSemanticsNode().boundsInRoot
        assertEquals(root, overlay)
        val button = composeRule.onNodeWithText("좋아요")
        button.performScrollTo()
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, Float.MAX_VALUE) }
        button.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        val bounds = button.getUnclippedBoundsInRoot()
        val density = button.fetchSemanticsNode().layoutInfo.density
        val safeBottom = with(density) { (root.bottom - bottom).toDp() }
        assertTrue("버튼 전체가 시스템 바 위에 있어야 한다: $bounds, $safeBottom", bounds.bottom <= safeBottom)
        assertTrue(bounds.top >= with(density) { root.top.toDp() })
        button.performClick()
        assertEquals(1, dismissed)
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
    fun streakCalendarLinkIsButtonWithTouchTarget() {
        var opened = 0
        show(onOpenStreak = { opened++ })
        composeRule.onAllNodesWithTag("growth-streak-link").assertCountEquals(1)
        composeRule
            .onNodeWithTag("growth-streak-link")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHeightIsAtLeast(48.dp)
            .assert(hasText(GrowthHomeTexts.STREAK_CALENDAR_LINK))
            .performClick()
        assertEquals(1, opened)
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
        onOpenStreak: () -> Unit = {},
        onNewsDismissed: () -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent().copy(badges = items), news = news),
                    onRefresh = {},
                    onOpenBadges = onOpenBadges,
                    onOpenStreak = onOpenStreak,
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
        // 성장 탭 첫 화면은 개수만 쓴다. 배지 모음의 "배지 N개 받았어요"는 그대로다
        composeRule.onNode(hasText("배지 2개") and isHeading()).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("배지 2개 받았어요").assertCountEquals(0)
        composeRule.onNodeWithText(BadgeTexts.SECTION_LINK).assertIsDisplayed()
        composeRule.onAllNodesWithText(BadgeTexts.COLLECTION_TITLE).assertCountEquals(0)
        badges.filter { it.earned }.forEach { badge ->
            composeRule.onNodeWithText(badge.name).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("growth-badge-${badge.code}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun badgeRowShowsOnlyEarned() {
        // 성장 탭에는 받은 배지만 둔다. 못 받은 배지는 전체 보기에서 본다(S15P31E101-675)
        show()
        // 메달 아래에는 이름만 둔다. "받았어요" 같은 상태 줄은 없다
        composeRule.onAllNodesWithText("받았어요").assertCountEquals(0)
        composeRule.onAllNodesWithText("23일 남았어요").assertCountEquals(0)
        composeRule.onAllNodesWithText("아직이에요").assertCountEquals(0)
        composeRule.onAllNodesWithTag("growth-badge-D30", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("growth-badge-W4", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun noEarnedBadgeShowsHintAndLink() {
        show(items = badges.filterNot { it.earned })
        composeRule.onNodeWithText(BadgeTexts.HOME_NONE_EARNED).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(BadgeTexts.SECTION_LINK).performScrollTo().assertIsDisplayed()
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
        val earned = badges.filter { it.earned }
        earned.forEach { badge ->
            composeRule.onNodeWithTag("growth-badge-${badge.code}", useUnmergedTree = true).performScrollTo().performClick()
        }
        composeRule.onNodeWithText(BadgeTexts.SECTION_LINK).performScrollTo().performClick()
        assertEquals(earned.size + 1, opened)
    }

    @Test
    fun newsShowsSectionTitleAndDismissHint() {
        val news = GrowthNews.DietStreakBroken(previousDays = 9)
        var opened = 0
        var dismissed = 0
        show(news = news, onOpenStreak = { opened++ }, onNewsDismissed = { dismissed++ })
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
    fun streakRowShowsDietAndWorkoutChips() {
        show()
        composeRule.onNodeWithTag("growth-streak-diet").performScrollTo().assert(hasText(GrowthHomeTexts.dietStreakChip(7)))
        composeRule.onNodeWithTag("growth-streak-workout").assert(hasText(GrowthHomeTexts.workoutStreakChip(2)))
        composeRule.onNodeWithText(GrowthHomeTexts.STREAK_CALENDAR_LINK).assertIsDisplayed()
        // 칩은 날짜 요약 카드보다 위에 있다. 화면 밖에서 잘린 경계는 0이 되므로 잘리지 않은 배치로 잰다
        val chip = composeRule.onNodeWithTag("growth-streak-diet").getUnclippedBoundsInRoot()
        assertTrue(chip.bottom <= composeRule.onNodeWithTag("growth-day-card").getUnclippedBoundsInRoot().top)
    }

    // 기존 스트릭 카드와 그 아래 안내 두 줄은 화면에서 뺐다
    @Test
    fun streakCardAndCaptionsAreGone() {
        show()
        val content = GrowthSamples.ongoing.toContent()
        composeRule.onAllNodesWithTag("growth-streak-card").assertCountEquals(0)
        listOf(
            GrowthHomeTexts.dietStreakCaption(content.dietStreakDays),
            GrowthHomeTexts.workoutStreakCaption(content.workoutStreakWeeks, content.workoutAchievedThisWeek),
        ).forEach { caption -> composeRule.onAllNodesWithText(caption, useUnmergedTree = true).assertCountEquals(0) }
    }

    // 탭 루트에서는 하늘 장면이 제목 뒤까지 깔린다. 제목은 장면 안에 있고, 위쪽 카드 자리는 시트로 내려간다
    @Test
    fun sceneStartsBehindTitleAndTopCardMovesToSheet() {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
                    onRefresh = {},
                    topCard = { modifier ->
                        androidx.compose.foundation.layout
                            .Box(modifier.testTag("growth-top-card").size(10.dp))
                    },
                )
            }
        }
        val scene =
            composeRule
                .onNodeWithContentDescription(
                    GrowthHomeTexts.pathDescription(GrowthSamples.ongoing.toContent()),
                ).getBoundsInRoot()
        val title = composeRule.onNode(hasText("성장 길") and isHeading()).getBoundsInRoot()
        assertTrue("하늘이 제목 뒤에서 시작하지 않는다", scene.top <= title.top && title.bottom <= scene.bottom)
        val card = composeRule.onNodeWithTag("growth-top-card").getUnclippedBoundsInRoot()
        val chip = composeRule.onNodeWithTag("growth-streak-diet").getUnclippedBoundsInRoot()
        assertTrue("위쪽 카드가 시트 맨 위에 있지 않다", card.top >= scene.bottom - 18.dp && card.bottom <= chip.top)
    }

    // 리뷰 F1. 서버가 주는 배지는 여덟 개다. 한 줄에 다 놓으면 칸이 40dp가 되므로 네 개씩 끊는다
    @Test
    fun eightBadgesShowOnlyEarnedNames() {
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

        eight.filter { it.earned }.forEach { composeRule.onNodeWithText(it.name).assertExists() }
        eight.filterNot { it.earned }.forEach { composeRule.onAllNodesWithText(it.name).assertCountEquals(0) }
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
        var dismissed = 0
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent(), news = news.value),
                    onRefresh = {},
                    onOpenStreak = { workoutOpened++ },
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
    }

    /** 오늘로 버튼을 끌어 보기에 충분히 긴 길. 마지막 칸이 오늘이다 */
    private val longContent =
        GrowthSamples.ongoing.toContent().copy(
            path =
                (0..19).map { i ->
                    PathBlock(LocalDate.of(2026, 10, 2).plusDays(i.toLong()), if (i == 19) BlockKind.TODAY else BlockKind.DONE)
                },
        )

    private fun dragPathIntoPast(content: GrowthHomeContent) {
        composeRule
            .onNodeWithContentDescription(GrowthHomeTexts.pathDescription(content))
            .performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        composeRule.waitForIdle()
    }

    @Test
    fun returnToTodayAppearsAfterLeavingTodayAndWalksBack() {
        showWalk()
        composeRule.onAllNodesWithTag("growth-return-today").assertCountEquals(0)
        tapBlock(0)
        finishSelectionWalk(0)
        composeRule
            .onNodeWithTag("growth-return-today")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assert(
                SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(GrowthHomeTexts.RETURN_TO_TODAY_DESCRIPTION)),
            ).performClick()
        composeRule.waitForIdle()
        advanceFrames()
        finishSelectionWalk(2)
        assertStandingOn(2)
        composeRule.onAllNodesWithTag("growth-return-today").assertCountEquals(0)
        // 오늘 블럭을 누른 것과 같이 요약 카드가 오늘로 돌아온다
        composeRule.onNodeWithText(GrowthHomeTexts.dayCardDate(walkContent.path[2]), useUnmergedTree = true).assertExists()
    }

    @Test
    fun draggingIntoPastShowsReturnToTodayAndTappingScrollsBack() {
        composeRule.setContent { GTheme { GGrowthHomeScreen(GrowthHomeUiState(content = longContent), onRefresh = {}) } }
        composeRule.onAllNodesWithTag("growth-return-today").assertCountEquals(0)
        dragPathIntoPast(longContent)
        composeRule
            .onNodeWithTag(
                "growth-return-today",
            ).assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.onNodeWithTag("growth-return-today").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("growth-return-today").assertCountEquals(0)
        val today = composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(longContent.path.last())).assertIsDisplayed()
        // 화면 끝에 걸치기만 해도 위 단언은 통과한다. 버튼이 사라지며 스크롤이 중간에 끊기지 않고 처음 자리(62%)까지 오는지 본다
        val root = composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot()
        val block = today.getBoundsInRoot()
        val center = (block.left + block.right) / 2
        val expected = root.left + (root.right - root.left) * 0.62f
        assertTrue("오늘 블럭이 처음 자리로 돌아오지 않았다: $center, 기대 $expected", abs((center - expected).value) < 2f)
    }

    @Test
    fun automaticWalkHidesReturnToToday() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { GTheme { GGrowthHomeScreen(GrowthHomeUiState(content = longContent, walkFrom = 0), onRefresh = {}) } }
        advanceFrames()
        dragPathIntoPast(longContent)
        advanceFrames()
        // 오늘이 정말 화면 밖으로 나갔는지 먼저 확인한다. 끌기가 먹지 않으면 숨김 조건을 지워도 이 테스트가 통과한다(리뷰 F5)
        composeRule.onNodeWithContentDescription(GrowthHomeTexts.blockDescription(longContent.path.last())).assertIsNotDisplayed()
        composeRule.onAllNodesWithTag("growth-return-today").assertCountEquals(0)
    }

    // 탭 루트로 열리면 식사·운동 탭처럼 왼쪽 큰 제목을 쓰고 제목 표식을 단다
    @Test
    fun tabRootShowsLeftAlignedHeadingTitle() {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
                    onRefresh = {},
                )
            }
        }
        val title = composeRule.onNode(hasText("성장 길") and isHeading())
        title.assertIsDisplayed()
        val root = composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot()
        assertTrue("제목이 왼쪽에 있지 않다", title.getBoundsInRoot().left < root.left + (root.right - root.left) / 4)
    }

    @Test
    fun stackedScreenKeepsCenteredAppBarWithoutHeading() {
        composeRule.setContent {
            GTheme { GGrowthHomeScreen(GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()), onRefresh = {}, onBack = {}) }
        }
        composeRule.onNodeWithText("성장 길").assertIsDisplayed()
        composeRule.onAllNodes(hasText("성장 길") and isHeading()).assertCountEquals(0)
    }

    // 성장 탭은 창 맨 위부터 그린다. 테스트 환경은 창 여백이 0이라 본문에 상태 표시줄 높이를 직접 넣어 확인한다
    private val statusBar = 24.dp

    private fun showWithStatusBar(
        state: GrowthHomeUiState,
        onBack: (() -> Unit)? = null,
    ) {
        composeRule.setContent { GTheme { GGrowthHomeBody(state, onRefresh = {}, statusBarTop = statusBar, onBack = onBack) } }
    }

    @Test
    fun skyRunsBehindStatusBarAndTitleSitsBelowIt() {
        val content = GrowthSamples.ongoing.toContent()
        showWithStatusBar(GrowthHomeUiState(content = content))
        val root = composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot()
        val scene = composeRule.onNodeWithContentDescription(GrowthHomeTexts.pathDescription(content)).getBoundsInRoot()
        val title = composeRule.onNode(hasText("성장 길") and isHeading()).getBoundsInRoot()
        assertEquals("하늘이 창 맨 위에서 시작하지 않는다", root.top.value, scene.top.value, 0.5f)
        assertTrue("제목이 상태 표시줄과 겹친다: ${title.top}", title.top >= root.top + statusBar)
    }

    // 본문을 내리면 상태 표시줄 자리를 배경색으로 덮는다. 덮개는 상태 표시줄 높이만큼만 있고, 맨 위에서는 투명하다(리뷰 F1)
    @Test
    fun statusBarScrimCoversOnlyTheStatusBar() {
        showWithStatusBar(GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()))
        val root = composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot()
        val scrim = composeRule.onNodeWithTag("growth-status-bar-scrim").getBoundsInRoot()
        assertEquals(root.top.value, scrim.top.value, 0.5f)
        assertEquals(statusBar.value, (scrim.bottom - scrim.top).value, 0.5f)
        assertEquals(0f, statusBarScrimAlpha(scrolledPx = 0, fadePx = 63f))
        assertEquals(0.5f, statusBarScrimAlpha(scrolledPx = 31, fadePx = 62f))
        assertEquals(1f, statusBarScrimAlpha(scrolledPx = 500, fadePx = 63f))
    }

    @Test
    fun noStatusBarMeansNoScrim() {
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
                    onRefresh = {},
                )
            }
        }
        composeRule.onAllNodesWithTag("growth-status-bar-scrim").assertCountEquals(0)
        assertEquals(0f, statusBarScrimAlpha(scrolledPx = 100, fadePx = 0f))
    }

    @Test
    fun loadingTitleSitsBelowStatusBar() {
        showWithStatusBar(GrowthHomeUiState(isLoading = true))
        val root = composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot()
        val title = composeRule.onNode(hasText("성장 길") and isHeading()).getBoundsInRoot()
        assertTrue(title.top >= root.top + statusBar)
        assertTrue(composeRule.onNodeWithTag("growth-loading-path").getBoundsInRoot().top >= title.bottom)
    }

    @Test
    fun firstErrorTextSitsBelowStatusBar() {
        showWithStatusBar(GrowthHomeUiState(hasError = true))
        val root = composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot()
        assertTrue(composeRule.onNode(hasText("성장 길") and isHeading()).getBoundsInRoot().top >= root.top + statusBar)
        assertTrue(composeRule.onNodeWithContentDescription("오류").getBoundsInRoot().top >= root.top + statusBar)
        assertTrue(composeRule.onNodeWithText("성장 기록을 불러오지 못했어요").getBoundsInRoot().top >= root.top + statusBar)
    }

    @Test
    fun stackedAppBarSitsBelowStatusBar() {
        showWithStatusBar(GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()), onBack = {})
        val root = composeRule.onNodeWithTag("growth-home-content").getBoundsInRoot()
        assertTrue(composeRule.onNodeWithContentDescription("뒤로").getBoundsInRoot().top >= root.top + statusBar)
    }
}
