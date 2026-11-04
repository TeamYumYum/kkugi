package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthBadge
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

@RunWith(RobolectricTestRunner::class)
class GStreakDetailScreenTest {
    @Test
    fun showsWeekDateRange() {
        val monday = LocalDate.of(2026, 12, 28)
        val week = (0L..6L).map { StreakDay(monday.plusDays(it), StreakDayStatus.UNJUDGED) }
        composeRule.setContent {
            GTheme { GStreakDetailScreen(StreakDetailUiState(false, content.copy(week = week)), StreakType.DIET, {}, {}, {}) }
        }
        composeRule.onNodeWithText("2026-12-28 ~ 2027-01-03").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun showsWeekdayAndTodayLabel() {
        val monday = LocalDate.of(2026, 11, 2)
        val week =
            (0L..6L).map {
                StreakDay(monday.plusDays(it), if (it == 2L) StreakDayStatus.TODAY else StreakDayStatus.UNJUDGED)
            }
        composeRule.setContent {
            GTheme { GStreakDetailScreen(StreakDetailUiState(false, content.copy(week = week)), StreakType.DIET, {}, {}, {}) }
        }
        // 날짜 칸은 clearAndSetSemantics로 안쪽 글자의 의미를 지운다. 그래서 칸의 설명으로 확인한다
        listOf("월", "화", "수", "목", "금", "토", "일").forEachIndexed { index, weekday ->
            val date = monday.plusDays(index.toLong())
            val today = if (index == 2) ", 오늘" else ""
            composeRule.onNodeWithContentDescription("$date $weekday$today", substring = true).assertExists()
        }
        composeRule.onAllNodesWithContentDescription(", 오늘", substring = true).assertCountEquals(1)
    }

    @Test
    fun showsSectionTitles() {
        showScreen()
        composeRule.onNodeWithText("지금 연속").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("이렇게 쌓이고 끊겨요").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun errorButtonSaysRetry() {
        var retries = 0
        composeRule.setContent {
            GTheme { GStreakDetailScreen(StreakDetailUiState(false, hasError = true), StreakType.DIET, {}, {}, { retries++ }) }
        }
        composeRule.onNodeWithText("다시 시도").performScrollTo().performClick()
        assertEquals(1, retries)
        composeRule.onAllNodesWithText("새로고침").assertCountEquals(0)
    }

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tabsAnnounceMeaning() {
        showScreen()
        composeRule.onNodeWithContentDescription("식단 스트릭 보기").assertIsSelected()
        composeRule
            .onNodeWithContentDescription("운동 스트릭 보기")
            .assertIsNotSelected()
            .performClick()
            .assertIsSelected()
        composeRule.onNodeWithContentDescription("식단 스트릭 보기").assertIsNotSelected()
        composeRule.onNodeWithText("최고 기록 ${content.workoutBest}주").performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription("식단 스트릭 보기")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
        composeRule.onNodeWithText("최고 기록 ${content.dietBest}일").performScrollTo().assertIsDisplayed()
    }

    private val milestones =
        listOf(3, 7, 30, 100).mapIndexed { index, days ->
            BadgeItem(
                code = "DIET_$days",
                name = "식단 ${days}일",
                earnedOn = if (index < 2) LocalDate.of(2026, 10, 21) else null,
                remaining = if (index < 2) null else days - 7,
                streakUnit = if (index < 2) null else "일",
                top = index == 3,
                category = "DIET",
            )
        }
    private val workoutMilestones =
        GrowthSamples.ongoing
            .copy(
                workoutStreak = WorkoutStreak(4, 4, null),
                badges =
                    listOf(1, 4, 12, 26).mapIndexed { index, weeks ->
                        GrowthBadge(
                            "WORKOUT_$weeks",
                            "운동 ${weeks}주",
                            "조건",
                            "WORKOUT",
                            "STREAK_WEEKS",
                            weeks,
                            if (index < 2) LocalDate.of(2026, 10, 21) else null,
                        )
                    },
            ).toDetailContent()
            .workoutMilestones
    private val content =
        GrowthSamples.ongoing.toDetailContent().copy(dietMilestones = milestones, workoutMilestones = workoutMilestones)

    @Test
    fun workoutTabShowsAllMilestones() {
        showScreen()
        composeRule.onNodeWithContentDescription("운동 스트릭 보기").performClick()

        composeRule.onNodeWithText("운동 마일스톤").performScrollTo().assertIsDisplayed()
        listOf(
            "운동 1주 뱃지, 10월 21일에 받았어요",
            "운동 4주 뱃지, 10월 21일에 받았어요",
            "운동 12주 뱃지, 8주 남았어요",
            "운동 26주 뱃지, 22주 남았어요",
        ).forEach { description ->
            composeRule.onNodeWithContentDescription(description).performScrollTo().assertIsDisplayed()
        }
        composeRule.onAllNodesWithContentDescription("받았어요", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("주 남았어요", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithText("식단 마일스톤").assertCountEquals(0)
    }

    @Test
    fun dietTabHidesWorkoutMilestones() {
        showScreen()

        composeRule.onNodeWithText("식단 마일스톤").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("운동 마일스톤").assertCountEquals(0)
        // 표본이 비면 아래 반복문이 한 번도 돌지 않아 숨김을 확인하지 못한 채 통과한다(리뷰 F1)
        assertEquals(4, workoutMilestones.size)
        workoutMilestones.forEach { badge ->
            composeRule.onAllNodesWithContentDescription(BadgeTexts.description(badge, withDate = true)).assertCountEquals(0)
        }
    }

    @Test
    fun dietTabShowsAllMilestones() {
        showScreen()

        composeRule.onNodeWithText("식단 마일스톤").performScrollTo().assertIsDisplayed()
        milestones.forEach { badge ->
            composeRule
                .onNodeWithContentDescription(BadgeTexts.description(badge, withDate = true))
                .performScrollTo()
                .assertIsDisplayed()
        }
        composeRule.onAllNodesWithContentDescription("받았어요", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("일 남았어요", substring = true).assertCountEquals(2)
        composeRule.onAllNodesWithText("다음 뱃지", substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("최고 기록 ${content.dietBest}일").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("운동 스트릭 ${content.workoutCurrent}주").assertIsDisplayed()
    }

    @Test
    fun workoutTabHidesDietMilestones() {
        showScreen()
        composeRule.onNodeWithText(StreakType.WORKOUT.label).performClick()

        composeRule.onAllNodesWithText("식단 마일스톤").assertCountEquals(0)
        milestones.forEach { badge ->
            composeRule.onAllNodesWithContentDescription(BadgeTexts.description(badge, withDate = true)).assertCountEquals(0)
        }
        composeRule.onNodeWithText("최고 기록 ${content.workoutBest}주").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("식단 스트릭 ${content.dietCurrent}일").assertIsDisplayed()
    }

    @Test
    fun milestoneCellsKeepAccessibilityDescription() {
        showScreen()

        milestones.forEach { badge ->
            composeRule.onAllNodesWithContentDescription(BadgeTexts.description(badge, withDate = true)).assertCountEquals(1)
            composeRule.onAllNodesWithText(badge.name).assertCountEquals(0)
        }
        composeRule.onAllNodesWithContentDescription("10월 21일에 받았어요", substring = true).assertCountEquals(2)
    }

    private fun showScreen() {
        composeRule.setContent {
            var selected by remember { mutableStateOf(StreakType.DIET) }
            GTheme {
                GStreakDetailScreen(StreakDetailUiState(false, content), selected, { selected = it }, {}, {})
            }
        }
    }
}
