package com.nyamnyam.feature.member.ui.my

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 마이 화면의 탈퇴 입구(플랜 S15P31E101-286 설계 결정 1). 무상태 [MyScreen]을 Robolectric으로 그린다. */
@RunWith(RobolectricTestRunner::class)
class MyScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** 플랜 T21. "탈퇴하기"를 누르면 탈퇴 화면으로 가는 콜백을 한 번 부른다. 프로필을 읽지 못했어도 입구는 있다 */
    @Test
    fun withdrawalEntryOpensWithdrawal() {
        var opened = 0
        composeRule.setContent {
            KkugiTheme {
                MyScreen(
                    uiState = MyUiState(status = MyStatus.LOAD_FAILED),
                    versionName = "0.1.0",
                    actions = MyActions(onWithdraw = { opened++ }),
                )
            }
        }

        composeRule.onNodeWithText(MyTexts.WITHDRAW).performScrollTo().performClick()

        assertEquals(1, opened)
    }
}
