package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import com.nyamnyam.feature.growth.ui.badges.nextAfter
import com.nyamnyam.feature.growth.ui.badges.toBadges
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-301 T13~T14. 획득 시트가 서버가 준 값을 그대로 보여 주고 뱃지 모음으로 보낸다. */
@RunWith(RobolectricTestRunner::class)
class BadgeEarnedSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    // ongoing 표본에서 가장 높은 단계로 받은 뱃지. 서버가 준 표시명·설명·받은 날짜를 그대로 쓴다
    private val badges = GrowthSamples.ongoing.toBadges()
    private val earned = badges.last { it.earned }

    // T13. 제목·설명·표시명 칩·받은 날짜 칩이 보인다
    @Test
    fun showsNameDescriptionAndEarnedDate() {
        composeRule.setContent {
            KkugiTheme {
                BadgeEarnedSheet(badge = earned, next = badges.nextAfter(earned), onDismiss = {}, onOpenCollection = {})
            }
        }

        composeRule.onAllNodesWithText(BadgeTexts.earnedTitle(earned)).assertCountEquals(1)
        composeRule.onAllNodesWithText(BadgeTexts.earnedDescription(earned, badges.nextAfter(earned))).assertCountEquals(1)
        composeRule.onAllNodesWithText(BadgeTexts.label(earned)).assertCountEquals(1)
        composeRule.onAllNodesWithText(BadgeTexts.earnedOn(checkNotNull(earned.earnedOn))).assertCountEquals(1)
    }

    @Test
    fun closingSheetShowsNextBadge() {
        val earnedBadges = badges.filter { it.earned }
        composeRule.setContent {
            var index by remember { mutableStateOf(0) }
            KkugiTheme {
                GrowthHomeScreen(
                    uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent(), earnedBadge = earnedBadges.getOrNull(index)),
                    onRefresh = {},
                    onEarnedBadgeDismissed = { index++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("닫기").performClick()
        composeRule.onNodeWithText(BadgeTexts.earnedTitle(earnedBadges[1])).assertIsDisplayed()
        composeRule.onNodeWithText(BadgeTexts.SHEET_CONFIRM).performClick()
        composeRule.onNodeWithText(BadgeTexts.earnedTitle(earnedBadges[1])).assertDoesNotExist()
    }

    // T14. "뱃지 모음 보기"를 누르면 이동 콜백이 불린다
    @Test
    fun collectionButtonCallsBack() {
        var opened = false
        composeRule.setContent {
            KkugiTheme {
                BadgeEarnedSheet(badge = earned, next = null, onDismiss = {}, onOpenCollection = { opened = true })
            }
        }

        composeRule.onAllNodesWithText(BadgeTexts.SHEET_COLLECTION)[0].performClick()

        assertTrue(opened)
    }
}
