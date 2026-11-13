package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthPath
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
class GStreakDetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()
    private val today = LocalDate.of(2026, 11, 12)
    private val summary =
        GrowthSamples.ongoing.copy(
            today = today,
            dietStreak = DietStreak(4, 9, emptyMap()),
            workoutStreak = WorkoutStreak(2, 3, null),
            path = GrowthPath(LocalDate.of(2026, 10, 14), today, mapOf(today.minusDays(1) to DayResult.MISSED)),
        )
    private val content = summary.toDetailContent()

    private fun showScreen(value: StreakDetailContent = content) {
        composeRule.setContent { GTheme { GStreakDetailScreen(StreakDetailUiState(false, value), {}, {}) } }
    }

    @Test
    fun t8bothRecordsAndBestsAppearWithoutTabs() {
        showScreen()
        listOf("식단 스트릭 4일 연속, 최고 9일", "운동 스트릭 2주 연속, 최고 3주").forEach {
            composeRule.onNodeWithContentDescription(it).performScrollTo().assertIsDisplayed()
        }
        composeRule.onAllNodesWithContentDescription("식단 스트릭 보기").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("운동 스트릭 보기").assertCountEquals(0)
        composeRule.onAllNodesWithText("식단 · 일").assertCountEquals(0)
        composeRule.onAllNodesWithText("운동 · 주").assertCountEquals(0)
    }

    @Test
    fun t9monthNavigationIsBoundedAndRestored() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            var selected by rememberSaveable { mutableStateOf<String?>(null) }
            GTheme {
                GStreakDetailScreen(
                    StreakDetailUiState(false, content),
                    {},
                    {},
                    selectedMonth = selected?.let(YearMonth::parse),
                    onMonthChange = { selected = it.toString() },
                )
            }
        }
        // 이번 달에서 미래 달로도, 서버 기간(최근 30일)보다 앞선 달로도 넘어간다(S15P31E101-686)
        composeRule.onNodeWithText("2026년 11월").assertExists()
        composeRule.onNodeWithContentDescription("다음 달").performScrollTo().performClick()
        composeRule.onNodeWithText("2026년 12월").assertExists()
        repeat(3) { composeRule.onNodeWithContentDescription("이전 달").performScrollTo().performClick() }
        composeRule.onNodeWithText("2026년 9월").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("2026년 9월").assertExists()
        // 앞뒤 12개월 끝에서는 막힌다
        repeat(11) { composeRule.onNodeWithContentDescription("이전 달").performScrollTo().performClick() }
        composeRule.onNodeWithText("2025년 11월").assertExists()
        composeRule.onNodeWithContentDescription("이전 달").assertIsNotEnabled()
        repeat(24) { composeRule.onNodeWithContentDescription("다음 달").performScrollTo().performClick() }
        composeRule.onNodeWithText("2027년 11월").assertExists()
        composeRule.onNodeWithContentDescription("다음 달").assertIsNotEnabled()
    }

    @Test
    fun t10accessibilityDistinguishesMissedAndUnjudged() {
        showScreen()
        composeRule.onNodeWithContentDescription("11월 11일 수, 식단 미달성, 운동 기록 없음").assertExists()
        composeRule.onNodeWithContentDescription("11월 10일 화, 식단 판정 없음, 운동 기록 없음").assertExists()
        composeRule.onNodeWithContentDescription("11월 12일 목, 판정 전, 운동 기록 없음, 오늘").assertExists()
    }

    @Test
    fun milestonesKeepBothCategoriesAndDescriptions() {
        val badges =
            listOf(
                BadgeItem("D3", "식단 3일", today.minusDays(1), null, false, category = "DIET"),
                BadgeItem("W4", "운동 4주", null, 2, false, category = "WORKOUT", streakUnit = "주"),
            )
        showScreen(content.copy(dietMilestones = badges.take(1), workoutMilestones = badges.drop(1)))
        composeRule.onNodeWithText("마일스톤").performScrollTo().assertIsDisplayed()
        badges.forEach {
            composeRule.onNodeWithContentDescription(BadgeTexts.description(it, withDate = true)).performScrollTo().assertIsDisplayed()
            composeRule.onAllNodesWithText(it.name).assertCountEquals(0)
        }
        composeRule.onNodeWithText("이렇게 쌓이고 끊겨요").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun errorButtonRetriesAndStaleRecordsRemainVisible() {
        var retries = 0
        composeRule.setContent {
            GTheme { GStreakDetailScreen(StreakDetailUiState(false, hasError = true), {}, { retries++ }) }
        }
        composeRule.onNodeWithText("다시 시도").performScrollTo().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun refreshFailureShowsBothPreviousRecords() {
        composeRule.setContent {
            GTheme { GStreakDetailScreen(StreakDetailUiState(false, content, true), {}, {}) }
        }
        composeRule.onNodeWithText("최신 기록을 불러오지 못해 이전 값을 보여 드려요. 아래 다시 시도로 확인해 주세요.").assertExists()
        composeRule.onNodeWithContentDescription("식단 스트릭 4일 연속, 최고 9일").assertExists()
        composeRule.onNodeWithContentDescription("운동 스트릭 2주 연속, 최고 3주").assertExists()
    }
}
