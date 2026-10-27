package com.nyamnyam.feature.member.ui.withdrawal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 탈퇴 안내 화면(플랜 S15P31E101-286 설계 결정 1·2). 무상태 [WithdrawalScreen]을 Robolectric으로 그린다. */
@RunWith(RobolectricTestRunner::class)
class WithdrawalScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** 플랜 T19. 지워지는 데이터, 남는 데이터, 되돌릴 수 없다는 안내가 보인다 */
    @Test
    fun showsDeletedKeptAndIrreversible() {
        composeRule.setContent {
            KkugiTheme { WithdrawalScreen(uiState = WithdrawalUiState(), actions = WithdrawalActions()) }
        }

        composeRule.onNodeWithText(WithdrawalTexts.DELETED_HEADER).assertIsDisplayed()
        WithdrawalTexts.DELETED_ITEMS.forEach { item ->
            composeRule.onNodeWithText("· $item").performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithText(WithdrawalTexts.KEPT_HEADER).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(WithdrawalTexts.KEPT_BODY).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(WithdrawalTexts.IRREVERSIBLE, substring = true).performScrollTo().assertIsDisplayed()
        // 확인 대화상자는 아직 없다
        composeRule.onAllNodesWithText(WithdrawalTexts.CONFIRM_TITLE).assertCountEquals(0)
    }

    /** 플랜 T20. 하단 "탈퇴하기"는 대화상자만 열고, 확정 콜백은 대화상자의 "탈퇴하기"에서만 불린다 */
    @Test
    fun confirmCallbackOnlyFromDialog() {
        var confirms = 0
        var dismisses = 0
        var state by mutableStateOf(WithdrawalUiState())
        composeRule.setContent {
            KkugiTheme {
                WithdrawalScreen(
                    uiState = state,
                    actions =
                        WithdrawalActions(
                            onWithdraw = { state = state.copy(confirming = true) },
                            onConfirm = { confirms++ },
                            onDismissConfirm = {
                                dismisses++
                                state = state.copy(confirming = false)
                            },
                        ),
                )
            }
        }

        composeRule.onNodeWithText(WithdrawalTexts.WITHDRAW).performClick()
        composeRule.waitForIdle()
        assertEquals(0, confirms)
        composeRule.onNodeWithText(WithdrawalTexts.CONFIRM_TITLE).assertIsDisplayed()

        composeRule.onNodeWithText(WithdrawalTexts.KEEP_USING).performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismisses)
        assertEquals(0, confirms)
        composeRule.onAllNodesWithText(WithdrawalTexts.CONFIRM_TITLE).assertCountEquals(0)

        composeRule.onNodeWithText(WithdrawalTexts.WITHDRAW).performClick()
        composeRule.waitForIdle()
        composeRule
            .onNode(hasText(WithdrawalTexts.CONFIRM) and hasClickAction() and hasAnyAncestor(isDialog()))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, confirms)
    }

    /** 플랜 T17(리뷰 U2). 진행 중에는 하단 "탈퇴하기"가 눌리지 않는다 */
    @Test
    fun withdrawButtonIsDisabledWhileWithdrawing() {
        var withdraws = 0
        composeRule.setContent {
            KkugiTheme {
                WithdrawalScreen(
                    uiState = WithdrawalUiState(isWithdrawing = true),
                    actions = WithdrawalActions(onWithdraw = { withdraws++ }),
                )
            }
        }

        // 진행 중에는 글자 대신 진행 표시가 나오고 버튼 설명만 남는다
        composeRule.onNodeWithContentDescription(WithdrawalTexts.WITHDRAW).performClick()
        composeRule.waitForIdle()
        assertEquals(0, withdraws)
    }
}
