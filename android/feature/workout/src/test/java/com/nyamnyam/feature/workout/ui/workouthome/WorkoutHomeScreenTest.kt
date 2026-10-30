package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** 플랜 S15P31E101-365 T1·T2. 진행 중 카드의 이어 하기·끝내기·취소(시안 1-1·1-2) */
@RunWith(RobolectricTestRunner::class)
class WorkoutHomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(uiState: WorkoutHomeUiState) =
        composeRule.setContent {
            KkugiTheme {
                WorkoutHomeScreen(
                    uiState = uiState,
                    onStartFree = { calls += "free" },
                    onResumeSession = { calls += "resume" },
                    onFinishSession = { calls += "finish:$it" },
                    onCancelSession = { calls += "cancel:$it" },
                )
            }
        }

    @Test
    fun activeSession_showsThreeChoices() {
        show(WorkoutHomeUiState(activeSession = WorkoutSession("active", Instant.EPOCH, null, emptyList(), emptyList())))

        composeRule.onNodeWithText("자유 운동 시작").assertDoesNotExist()
        composeRule.onNodeWithText("운동 이어 하기").performClick()
        composeRule.onNodeWithText("운동 끝내기").performClick()
        composeRule.onNodeWithText("운동 취소").performClick()

        assertEquals(listOf("resume", "finish:active", "cancel:active"), calls)
    }

    @Test
    fun noActiveSession_keepsFreeStart() {
        show(WorkoutHomeUiState())

        composeRule.onNodeWithText("운동 끝내기").assertDoesNotExist()
        composeRule.onNodeWithText("운동 취소").assertDoesNotExist()
        composeRule.onNodeWithText("자유 운동 시작").assertIsDisplayed().performClick()

        assertEquals(listOf("free"), calls)
    }
}
