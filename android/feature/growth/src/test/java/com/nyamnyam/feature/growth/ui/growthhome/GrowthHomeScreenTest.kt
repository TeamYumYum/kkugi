package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-253 T4. 무상태 [GrowthHomeScreen]을 Robolectric으로 그려 꾸기 영역을 확인한다. */
@RunWith(RobolectricTestRunner::class)
class GrowthHomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** 꾸기 그림은 "꾸기"로 읽히고, 꾸기가 자란다는 약속 문구와 임시 제목은 보이지 않는다(설계 결정 5·6) */
    @Test
    fun heroShowsKkugiWithoutOldTexts() {
        composeRule.setContent {
            KkugiTheme {
                GrowthHomeScreen(uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()), onRefresh = {})
            }
        }

        composeRule.onAllNodesWithContentDescription("꾸기").assertCountEquals(1)
        composeRule.onAllNodesWithText("나의 꾸기").assertCountEquals(0)
        composeRule.onAllNodesWithText("기록이 이어질수록 꾸기가 든든해져요").assertCountEquals(0)
    }

    /** 플랜 S15P31E101-253 T12. 숫자 카드를 누르면 각 스트릭 상세를 연다(설계 결정 11) */
    @Test
    fun cardsOpenStreakDetails() {
        var diet = 0
        var workout = 0
        composeRule.setContent {
            KkugiTheme {
                GrowthHomeScreen(
                    uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
                    onRefresh = {},
                    onOpenDietStreak = { diet++ },
                    onOpenWorkoutStreak = { workout++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("식단 스트릭 7일째, 자세히 보기").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("운동 스트릭 2주째, 자세히 보기").performScrollTo().performClick()

        assertEquals(1, diet)
        assertEquals(1, workout)
    }

    /** 플랜 S15P31E101-253 T13. 최고 기록은 상세에만 두고(Q-GROWTH-05), "스트릭이 쌓이는 법"은 성장 탭에서 뺀다(설계 결정 12) */
    @Test
    fun homeShowsNoBestRecordOrRules() {
        composeRule.setContent {
            KkugiTheme {
                GrowthHomeScreen(uiState = GrowthHomeUiState(content = GrowthSamples.afterMiss.toContent()), onRefresh = {})
            }
        }

        composeRule.onAllNodesWithText("최고", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("스트릭이 쌓이는 법").assertCountEquals(0)
    }

    /** 플랜 S15P31E101-253 T22. 축하 컷신이 보이고 "좋아요"로 닫힌다(설계 결정 16) */
    @Test
    fun celebrationShowsAndCloses() {
        var dismissed = 0
        composeRule.setContent {
            KkugiTheme {
                GrowthHomeScreen(
                    uiState = GrowthHomeUiState(content = GrowthSamples.workoutAchievedThisWeek.toContent(), celebrating = true),
                    onRefresh = {},
                    onCelebrationDismissed = { dismissed++ },
                )
            }
        }

        composeRule.onAllNodesWithText(GrowthHomeTexts.CELEBRATION_TITLE).assertCountEquals(1)
        // 리뷰 F1. 컷신이 떠 있는 동안 뒤에 깔린 카드는 화면 읽기 도구에 드러나지 않는다
        composeRule.onAllNodesWithContentDescription("식단 스트릭", substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("좋아요").performClick()

        assertEquals(1, dismissed)
    }
}
