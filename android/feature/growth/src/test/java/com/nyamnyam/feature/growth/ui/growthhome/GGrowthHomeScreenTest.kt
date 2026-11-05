package com.nyamnyam.feature.growth.ui.growthhome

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
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** S15P31E101-504의 T1~T7은 실제 G 화면을 그려 복원한 요소와 이동을 확인한다. */
@RunWith(RobolectricTestRunner::class)
class GGrowthHomeScreenTest {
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
}
