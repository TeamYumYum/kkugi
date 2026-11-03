package com.nyamnyam.feature.home.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
        compose.onNodeWithText("2 / 3회 이번 주").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026-10-19 달성").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026-10-20 미달성").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026-10-21 판정 없음").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("식단 스트릭 보기").performScrollTo().performClick()
        compose.onNodeWithText("운동 스트릭 보기").performScrollTo().performClick()
        compose.onNodeWithText("꾸기의 성장 보기").performScrollTo().performClick()
        assertEquals(listOf(1, 1, 1), listOf(diet, workout, growth))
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
        compose.onNodeWithText("7일 연속").performScrollTo().assertIsDisplayed()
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
        compose.onNodeWithText("꾸기의 성장 보기").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2 / 3회 이번 주").assertDoesNotExist()
    }

    private fun expand() {
        compose.onNodeWithText("오늘 요약 펼치기").performScrollTo().performClick()
    }
}
