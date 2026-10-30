package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-260 T24. 뱃지 모음 화면을 Robolectric으로 그려 받은 뱃지와 잠긴 뱃지를 확인한다(설계 결정 8). */
@RunWith(RobolectricTestRunner::class)
class BadgeCollectionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    // T24. 서버가 준 칸이 모두 있고, 받은 뱃지와 잠긴 뱃지가 다르게 읽힌다
    @Test
    fun showsEarnedAndLockedBadges() {
        val badges = GrowthSamples.ongoing.toBadges()
        composeRule.setContent {
            KkugiTheme {
                BadgeCollectionScreen(
                    uiState = BadgeCollectionUiState(isLoading = false, badges = badges),
                    onBack = {},
                    onRefresh = {},
                )
            }
        }

        badges.forEach { badge ->
            composeRule.onAllNodesWithContentDescription(BadgeTexts.description(badge, withDate = true)).assertCountEquals(1)
        }
        composeRule.onAllNodesWithText("뱃지 2개 받았어요").assertCountEquals(1)
        // 최고 기록 숫자는 뱃지 모음에도 두지 않는다(Q-GROWTH-05)
        composeRule.onAllNodesWithText("최고 기록", substring = true).assertCountEquals(0)
    }

    // 불러오지 못하면 다시 시도할 수 있다. 스트릭 상세와 같은 방식이다
    @Test
    fun errorOffersRetry() {
        var refreshed = 0
        composeRule.setContent {
            KkugiTheme {
                BadgeCollectionScreen(
                    uiState = BadgeCollectionUiState(isLoading = false, badges = null, hasError = true),
                    onBack = {},
                    onRefresh = { refreshed++ },
                )
            }
        }

        composeRule.onAllNodesWithContentDescription("뒤로").assertCountEquals(1)
        composeRule.onAllNodesWithText("다시 시도").assertCountEquals(1)
        composeRule.onAllNodesWithText("다시 시도")[0].performClick()

        assertEquals(1, refreshed)
    }
}
