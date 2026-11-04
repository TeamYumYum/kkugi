package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import org.junit.Assert.assertEquals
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

    private val badges =
        listOf(
            BadgeItem("D3", "식단 3일", LocalDate.of(2026, 10, 17), null, false, category = "DIET"),
            BadgeItem("W1", "운동 1주", LocalDate.of(2026, 10, 18), null, false, category = "WORKOUT"),
            BadgeItem("D30", "식단 30일", null, 23, false, category = "DIET"),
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
    fun badgeRowShowsMedalsAndTitle() {
        show()
        composeRule.onNodeWithText("뱃지 2개 받았어요").performScrollTo().assertIsDisplayed()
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
        composeRule.onNodeWithText(GrowthHomeTexts.newsTitle(news)).performScrollTo().performClick()
        assertEquals(1, opened)
        assertEquals(1, dismissed)
    }

    @Test
    fun newsKindChangesIcon() {
        val news = mutableStateOf<GrowthNews>(GrowthNews.DietStreakBroken(previousDays = 9))
        composeRule.setContent {
            GTheme {
                GGrowthHomeScreen(
                    GrowthHomeUiState(content = GrowthSamples.ongoing.toContent(), news = news.value),
                    onRefresh = {},
                )
            }
        }
        composeRule.onNodeWithTag("growth-news-leaf", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("growth-news-trophy", useUnmergedTree = true).assertCountEquals(0)
        composeRule.runOnIdle { news.value = GrowthNews.DietNewRecord }
        composeRule.onNodeWithTag("growth-news-trophy", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("growth-news-leaf", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun streakCardsShowIcons() {
        show()
        composeRule.onNodeWithTag("growth-diet-flame", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("growth-workout-dumb", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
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
                    remainingDays = null,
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
