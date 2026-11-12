package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.ui.routinerecommend.ExerciseChoiceUi
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineChoiceUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-575의 T13 */
@RunWith(RobolectricTestRunner::class)
class AiRoutineResultScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `의료_안내와_운동_이름이_든_버튼_설명`() {
        val swapped = mutableListOf<Pair<Int, Int>>()
        composeRule.setContent {
            GTheme {
                GAiRoutineResultScreen(
                    uiState =
                        AiRoutineResultUiState(
                            routines =
                                listOf(
                                    RoutineChoiceUi(
                                        key = "AI_1",
                                        name = "가벼운 상체",
                                        timesPerWeek = 2,
                                        exercises =
                                            listOf(ExerciseChoiceUi(original = RecommendedExercise(1, 42, "바벨 벤치프레스", BodyPart.CHEST))),
                                    ),
                                ),
                            isLoading = false,
                            needsMedicalNotice = true,
                            comment = "무릎 부담을 줄였어요.",
                            remainingCount = 3,
                        ),
                    onBack = {},
                    onExpand = {},
                    onToggleRoutine = {},
                    onSwapExercise = { r, e -> swapped += r to e },
                    onRemoveExercise = { _, _ -> },
                    onRestoreExercise = { _, _ -> },
                    onRetry = {},
                    onOpenRoutines = {},
                    onRetakeSurvey = {},
                    onSave = {},
                )
            }
        }

        composeRule
            .onNodeWithText("수술이나 부상 뒤 운동은 의료진의 지시를 먼저 따르세요. 운동 중 통증이 생기면 바로 멈추세요.")
            .assertExists()
        composeRule.onNodeWithText("무릎 부담을 줄였어요.").assertExists()
        composeRule.onNodeWithText("이번 주 AI 추천이 3번 남았어요.").assertExists()
        composeRule.onNodeWithContentDescription("바벨 벤치프레스 빼기").assertExists()
        composeRule.onNodeWithContentDescription("바벨 벤치프레스 바꾸기").performScrollTo().performClick()
        assertEquals(listOf(0 to 0), swapped)
        composeRule.onNodeWithText("이걸로 시작 · 루틴 1개").assertIsEnabled()
    }
}
