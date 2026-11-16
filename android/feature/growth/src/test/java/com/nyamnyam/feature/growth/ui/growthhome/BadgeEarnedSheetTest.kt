package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.G_BADGE_EARNED_ART_TAG
import com.nyamnyam.designsystem.g.G_BADGE_EARNED_KKUGI_TAG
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

/** 플랜 S15P31E101-301 T13~T14. 획득 시트가 서버가 준 값을 그대로 보여 주고 배지 모음으로 보낸다. */
@RunWith(RobolectricTestRunner::class)
class BadgeEarnedSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    // ongoing 표본에서 가장 높은 단계로 받은 배지. 서버가 준 표시명·설명·받은 날짜를 그대로 쓴다
    private val badges = GrowthSamples.ongoing.toBadges()
    private val earned = badges.last { it.earned }

    // T13(S15P31E101-301), T1(S15P31E101-463). 라벨·제목·설명·받은 날짜가 G 시트에 보인다
    @Test
    fun showsNameDescriptionAndEarnedDate() {
        composeRule.setContent {
            GTheme {
                BadgeEarnedSheet(badge = earned, next = badges.nextAfter(earned), onDismiss = {}, onOpenCollection = {})
            }
        }

        composeRule.onAllNodesWithText(BadgeTexts.earnedTitle(earned)).assertCountEquals(1)
        composeRule.onAllNodesWithText(BadgeTexts.earnedDescription(earned, badges.nextAfter(earned))).assertCountEquals(1)
        composeRule.onAllNodesWithText(BadgeTexts.SHEET_NEW).assertCountEquals(1)
        composeRule.onAllNodesWithText(BadgeTexts.earnedOn(checkNotNull(earned.earnedOn))).assertCountEquals(1)
    }

    // S15P31E101-748. 그림이 있는 뱃지는 꾸기 대신 그 그림을, 그림이 없는 code는 꾸기를 크게 보인다
    @Test
    fun showsBadgeArtInsteadOfKkugi() {
        var badge by mutableStateOf(earned.copy(code = "WORKOUT_VOLUME_1000"))
        composeRule.setContent {
            GTheme { BadgeEarnedSheet(badge = badge, next = null, onDismiss = {}, onOpenCollection = {}) }
        }
        composeRule.onNodeWithTag(G_BADGE_EARNED_ART_TAG, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(G_BADGE_EARNED_KKUGI_TAG, useUnmergedTree = true).assertDoesNotExist()

        composeRule.runOnIdle { badge = earned.copy(code = "NO_ART_CODE") }
        composeRule.onNodeWithTag(G_BADGE_EARNED_KKUGI_TAG, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(G_BADGE_EARNED_ART_TAG, useUnmergedTree = true).assertDoesNotExist()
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

        // G 시트에는 오른쪽 위 닫기 단추가 없다. 끌어내리기·바깥 누르기·확인 버튼으로 닫는다(S15P31E101-463 설계 결정 10)
        composeRule.onNodeWithText(BadgeTexts.SHEET_CONFIRM).performClick()
        composeRule.onNodeWithText(BadgeTexts.earnedTitle(earnedBadges[1])).assertIsDisplayed()
        composeRule.onNodeWithText(BadgeTexts.SHEET_CONFIRM).performClick()
        composeRule.onNodeWithText(BadgeTexts.earnedTitle(earnedBadges[1])).assertDoesNotExist()
    }

    // T14(S15P31E101-301), T2(S15P31E101-463). "배지 모음 보기"를 누르면 이동 콜백이 불린다
    @Test
    fun collectionButtonCallsBack() {
        var opened = false
        composeRule.setContent {
            GTheme {
                BadgeEarnedSheet(badge = earned, next = null, onDismiss = {}, onOpenCollection = { opened = true })
            }
        }

        composeRule.onAllNodesWithText(BadgeTexts.SHEET_COLLECTION)[0].performClick()

        assertTrue(opened)
    }

    // T4(S15P31E101-463, 리뷰 F3). 설명을 그릴지 말지는 문구가 비었는지로 갈린다.
    // 빈 글자는 화면에서 찾을 수 없어 값으로 확인한다. 빈 줄이 자리를 차지하지 않는 것은 화면 확인으로 본다
    @Test
    fun descriptionIsBlankWhenServerGaveNoneAndNoNextBadge() {
        val noDescription = earned.copy(description = "")

        assertTrue(BadgeTexts.earnedDescription(noDescription, null).isBlank())
        // 다음 배지가 있으면 설명이 비지 않는다. 그때는 줄을 그린다
        assertTrue(BadgeTexts.earnedDescription(noDescription, earned).isNotBlank())
    }

    // T5(S15P31E101-463). 서버가 준 설명은 화면에 그대로 보인다
    @Test
    fun showsServerDescription() {
        composeRule.setContent {
            GTheme { BadgeEarnedSheet(badge = earned, next = null, onDismiss = {}, onOpenCollection = {}) }
        }

        composeRule.onAllNodesWithText(BadgeTexts.earnedDescription(earned, null)).assertCountEquals(1)
    }
}
