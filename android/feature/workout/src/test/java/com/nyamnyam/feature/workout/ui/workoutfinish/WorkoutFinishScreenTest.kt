package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

/** 플랜 S15P31E101-102 T7. 결과 화면의 "확인"과 찾을 수 없음 화면의 "운동 홈으로"가 모두 [WorkoutFinishScreen]의 onDone을 한 번 부른다 */
@RunWith(RobolectricTestRunner::class)
class WorkoutFinishScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun confirmAndGoHomeCallOnDone() {
        var state by mutableStateOf(WorkoutFinishUiState(isLoading = false, result = RESULT))
        var done = 0
        composeRule.setContent { KkugiTheme { WorkoutFinishScreen(uiState = state, onDone = { done++ }) } }

        composeRule.onNodeWithText("전송 대기").assertExists()
        composeRule.onNodeWithText("확인").performClick()
        assertEquals(1, done)

        state = WorkoutFinishUiState(isLoading = false)
        composeRule.onNodeWithText("기록을 찾을 수 없어요.").assertExists()
        composeRule.onNodeWithText("운동 홈으로").performClick()
        assertEquals(2, done)
    }

    private companion object {
        val RESULT =
            FinishResult(
                routineName = null,
                startedAt = Instant.parse("2026-10-28T01:00:00Z"),
                endedAt = Instant.parse("2026-10-28T01:45:00Z"),
                elapsed = Duration.ofMinutes(45),
                exercises = listOf(FinishedExercise("스쿼트", 3)),
                uploadState = WorkoutSessionState.PENDING_UPLOAD,
            )
    }
}
