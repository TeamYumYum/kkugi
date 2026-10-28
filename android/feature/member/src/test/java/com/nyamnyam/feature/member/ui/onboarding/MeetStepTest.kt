package com.nyamnyam.feature.member.ui.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nyamnyam.designsystem.theme.KkugiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// S15P31E101-333 리뷰 F2. 하루 목표를 읽기 전에는 "계산 중"과 안내를, 읽은 뒤에는 값만 보인다
@RunWith(RobolectricTestRunner::class)
class MeetStepTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsCalculatingUntilTargetArrives() {
        var target by mutableStateOf<Int?>(null)
        composeRule.setContent {
            KkugiTheme {
                Column { MeetStep(nickname = "지현", dailyTargetKcal = target) }
            }
        }

        composeRule.onNodeWithText("계산 중").assertExists()
        composeRule.onNodeWithText(CALLOUT).assertExists()

        target = 1850

        composeRule.onNodeWithText("1,850kcal").assertExists()
        composeRule.onNodeWithText("계산 중").assertDoesNotExist()
        composeRule.onNodeWithText(CALLOUT).assertDoesNotExist()
    }

    private companion object {
        const val CALLOUT = "하루 목표를 계산하고 있어요. 홈에서 볼 수 있어요."
    }
}
