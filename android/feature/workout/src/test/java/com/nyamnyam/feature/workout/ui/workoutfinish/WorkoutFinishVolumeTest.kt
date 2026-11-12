package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class WorkoutFinishVolumeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pendingUploadShowsLocalVolumeAndHintWithAccessibleValue() {
        val result = session().toResult()!!
        assertEquals(5220L, result.totalVolumeKg)
        show(result)
        composeRule.onNodeWithText("총 볼륨", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("5,220kg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        // 시안 W8의 수치 칸에는 안내 줄이 없다. 기준은 보조기술 설명으로 남긴다(플랜 S15P31E101-644 결정 3)
        composeRule.onNodeWithText("무게 운동 기준 · 맨몸·시간 종목 제외", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("총 볼륨 5,220kg. 무게 운동 기준, 맨몸과 시간 종목 제외").assertExists()
    }

    @Test
    fun zeroVolumeCardRemainsVisibleAndAccessible() {
        show(session().copy(performedExercises = emptyList()).toResult()!!)
        composeRule.onNodeWithText("0kg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("총 볼륨 0kg. 무게 운동 기준, 맨몸과 시간 종목 제외").assertExists()
    }

    private fun show(result: FinishResult) {
        composeRule.setContent {
            GTheme { WorkoutFinishScreen(WorkoutFinishUiState(isLoading = false, result = result), onDone = {}) }
        }
    }

    private fun session() =
        WorkoutSession(
            clientId = "volume",
            startedAt = Instant.EPOCH,
            source = null,
            startExercises = emptyList(),
            performedExercises =
                listOf(
                    SessionExercise(
                        1,
                        null,
                        1,
                        "벤치프레스",
                        RecordType.WEIGHT_REPS,
                        WeightType.EXTERNAL,
                        90,
                        false,
                        listOf(SessionSet(1, null, SetValues(), SetValues(BigDecimal("52.2"), 100), SetStatus.COMPLETED, Instant.EPOCH)),
                    ),
                ),
            state = WorkoutSessionState.PENDING_UPLOAD,
            endedAt = Instant.EPOCH.plusSeconds(600),
        )
}
