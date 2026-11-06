package com.nyamnyam.feature.home.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.streaksAt
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class GHomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val at = Instant.parse("2026-10-21T03:05:00Z")
    private val today = LocalDate.parse("2026-10-21")
    private val state =
        HomeUiState(
            calorie = calorieOf(1280),
            streaks = streaksAt(7, 2, at.toString()),
            dietWeek = HomeDietWeek(today, mapOf(today.minusDays(2) to true, today.minusDays(1) to false), at),
            workoutWeek = HomeWorkoutWeek(today.minusDays(2), 2, 3, at),
        )

    @Test
    fun summaryAndGrowthActions() {
        var diet = 0
        var workout = 0
        var growth = 0
        compose.setContent {
            GTheme {
                GHomeScreen(
                    state,
                    HomeActions(),
                    onOpenDietStreak = { diet++ },
                    onOpenWorkoutStreak = { workout++ },
                    onOpenGrowth = { growth++ },
                )
            }
        }
        compose.onNodeWithText("2,100 kcal 중 1,280 kcal 섭취").performScrollTo().assertIsDisplayed()
        expand()
        compose.onNodeWithText("2 / 3회 이번 주", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026-10-19 달성", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026-10-20 미달성", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026-10-21 판정 없음", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("식단 스트릭 보기").performScrollTo().performClick()
        compose.onNodeWithText("운동 스트릭 보기").performScrollTo().performClick()
        compose.onNodeWithText("꾸기의 성장", useUnmergedTree = true).performScrollTo().performTouchInput { click() }
        assertEquals(listOf(1, 1, 1), listOf(diet, workout, growth))
    }

    @Test
    fun growthCardShowsBothStreaks() {
        compose.setContent {
            GTheme { GHomeScreen(state.copy(streaks = streaksAt(8, 3, at.toString())), HomeActions()) }
        }
        expand()
        compose
            .onNode(hasText("꾸기의 성장") and hasText("8일 연속") and hasText("3주 연속") and hasClickAction())
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("8일 연속", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("3주 연속", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("꾸기의 성장 보기").assertDoesNotExist()
    }

    @Test
    fun growthCardOpensGrowthPath() {
        var diet = 0
        var workout = 0
        var growth = 0
        compose.setContent {
            GTheme {
                GHomeScreen(
                    state,
                    HomeActions(),
                    onOpenDietStreak = { diet++ },
                    onOpenWorkoutStreak = { workout++ },
                    onOpenGrowth = { growth++ },
                )
            }
        }
        expand()
        compose.onNodeWithText("꾸기의 성장", useUnmergedTree = true).performScrollTo().performTouchInput { click() }
        assertEquals(listOf(0, 0, 1), listOf(diet, workout, growth))
    }

    @Test
    fun streakValueButtonOpensGrowthPath() {
        var diet = 0
        var workout = 0
        var growth = 0
        compose.setContent {
            GTheme {
                GHomeScreen(
                    state,
                    HomeActions(),
                    onOpenDietStreak = { diet++ },
                    onOpenWorkoutStreak = { workout++ },
                    onOpenGrowth = { growth++ },
                )
            }
        }
        compose.onNodeWithText("7일째").performScrollTo().performClick()
        assertEquals(listOf(0, 0, 1), listOf(diet, workout, growth))
    }

    @Test
    fun detailEntriesStillWork() {
        var diet = 0
        var workout = 0
        var growth = 0
        compose.setContent {
            GTheme {
                GHomeScreen(
                    state,
                    HomeActions(),
                    onOpenDietStreak = { diet++ },
                    onOpenWorkoutStreak = { workout++ },
                    onOpenGrowth = { growth++ },
                )
            }
        }
        expand()
        val inGrowthCard = hasAnyAncestor(hasText("꾸기의 성장") and hasClickAction())
        compose.onNode(hasText("식단 스트릭 보기") and inGrowthCard).performScrollTo().performClick()
        assertEquals(listOf(1, 0, 0), listOf(diet, workout, growth))
        compose.onNode(hasText("운동 스트릭 보기") and inGrowthCard).performScrollTo().performClick()
        assertEquals(listOf(1, 1, 0), listOf(diet, workout, growth))
    }

    @Test
    fun growthCardShowsEarnedBadgeCount() {
        compose.setContent {
            GTheme {
                GHomeScreen(state.copy(streaks = requireNotNull(state.streaks).copy(earnedBadgeCount = 5)), HomeActions())
            }
        }
        expand()
        compose.onNode(hasText("꾸기의 성장") and hasText("받은 뱃지 5개")).assertExists()
        compose.onNodeWithText("받은 뱃지 5개", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun offlineAndError() {
        var captures = 0
        compose.setContent { GTheme { GHomeScreen(state.copy(isOffline = true), HomeActions(onCapture = { captures++ })) } }
        compose.onNodeWithText("${HomeTexts.OFFLINE_TITLE}. ${HomeTexts.offlineBanner(at)}").assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.CAPTURE).performScrollTo().performClick()
        assertEquals(1, captures)
        // ViewModel's existing offline event tests verify this callback gives a reason instead of navigating.
        expand()
        compose.onNodeWithText("7일 연속", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun generalErrorRetriesWithoutInventingValues() {
        var retries = 0
        compose.setContent {
            GTheme {
                GHomeScreen(
                    HomeUiState(hasError = true, calorieError = true),
                    HomeActions(onRetry = { retries++ }),
                )
            }
        }
        compose.onNodeWithText("잠깐 문제가 생겼어요").assertIsDisplayed()
        compose.onNodeWithText(HomeTexts.RETRY).performScrollTo().performClick()
        compose.onNodeWithText("홈으로").performScrollTo().performClick()
        assertEquals(2, retries)
        compose.onNodeWithText("오늘 요약 펼치기").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2 / 3회 이번 주").assertDoesNotExist()
    }

    @Test
    fun expansionSurvivesRestoration() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { GTheme { GHomeScreen(state, HomeActions()) } }
        expand()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("오늘 요약 접기").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun largeTextKeepsActionsReachableAndHidesUnknownSummary() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                GTheme { GHomeScreen(state.copy(dietWeek = null, workoutWeek = null), HomeActions(), Modifier) }
            }
        }
        expand()
        compose.onNodeWithText("꾸기의 성장").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("식단 스트릭 보기").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("운동 스트릭 보기").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2 / 3회 이번 주").assertDoesNotExist()
    }

    private fun expand() {
        compose.onNodeWithText("오늘 요약 펼치기").performScrollTo().performClick()
    }

    /**
     * 성장 카드가 누를 수 있는 노드라 안쪽 글자가 한 노드로 합쳐진다. 그래서 카드 설명이 뱃지 수와 운동 값까지
     * 직접 읽어 줘야 한다. 꺾쇠 설명만 남으면 그것만 읽힌다(리뷰 F1·F2).
     */
    @Test
    fun growthCardAnnouncesEverythingAsButton() {
        compose.setContent { GTheme { GHomeScreen(state, HomeActions()) } }
        expand()
        val card = compose.onNodeWithContentDescription("꾸기의 성장", substring = true)
        card.assertExists()
        card.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        listOf("받은 뱃지", "식단", "연속", "성장 길 열기").forEach { part ->
            compose.onNodeWithContentDescription(part, substring = true).assertExists()
        }
    }
}
