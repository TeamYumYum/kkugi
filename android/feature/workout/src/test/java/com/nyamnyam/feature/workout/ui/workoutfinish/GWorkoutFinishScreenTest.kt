package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

/** 플랜 S15P31E101-491 T24. Route와 같이 [GTheme]로 감싼 [GWorkoutFinishScreen]의 "루틴에 반영하기"가 콜백을 한 번 부른다 */
@RunWith(RobolectricTestRunner::class)
class GWorkoutFinishScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun applyButtonCallsBack() {
        var applied = 0
        val state =
            WorkoutFinishUiState(
                isLoading = false,
                result = RESULT,
                routineApply = RoutineApply(visible = true, enabled = true),
            )
        composeRule.setContent { GTheme { GWorkoutFinishScreen(uiState = state, onDone = {}, onApplyToRoutine = { applied++ }) } }

        composeRule.onNodeWithText("루틴에 반영하기").performScrollTo().performClick()

        assertEquals(1, applied)
    }

    private companion object {
        val RESULT =
            FinishResult(
                routineName = "상체 A",
                startedAt = Instant.parse("2026-10-28T01:00:00Z"),
                endedAt = Instant.parse("2026-10-28T01:45:00Z"),
                elapsed = Duration.ofMinutes(45),
                exercises = listOf(FinishedExercise("벤치프레스", 3)),
                uploadState = WorkoutSessionState.PENDING_UPLOAD,
            )
    }
}
