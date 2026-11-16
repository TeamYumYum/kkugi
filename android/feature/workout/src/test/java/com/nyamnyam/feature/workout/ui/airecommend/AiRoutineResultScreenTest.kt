package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/** 시안 화면 설계 2 W52. 플랜 S15P31E101-575의 T13 */
@RunWith(RobolectricTestRunner::class)
class AiRoutineResultScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `의료_안내와_말풍선과_종목_칩`() {
        val clicked = mutableListOf<Pair<Int, Int>>()
        var retake = 0
        composeRule.setContent {
            GTheme {
                GAiRoutineResultScreen(
                    uiState =
                        AiRoutineResultUiState(
                            routines =
                                listOf(
                                    RoutineChoiceUi(
                                        key = "AI_1",
                                        name = "상체 A",
                                        timesPerWeek = 2,
                                        exercises =
                                            listOf(ExerciseChoiceUi(original = RecommendedExercise(1, 42, "벤치프레스", BodyPart.CHEST))),
                                        selected = true,
                                    ),
                                ),
                            isLoading = false,
                            needsMedicalNotice = true,
                            comment = "무릎 부담을 줄였어요.",
                            remainingCount = 2,
                        ),
                    actions =
                        AiRoutineResultActions(
                            onExerciseClick = { r, e -> clicked += r to e },
                            onRetakeSurvey = { retake++ },
                        ),
                )
            }
        }

        composeRule.onNodeWithText("불편한 곳이 있다면 운동하기 전에 의료진의 지시를 먼저 따라 주세요.").assertExists()
        composeRule.onNodeWithText("무릎 부담을 줄였어요.").assertExists()
        composeRule.onNodeWithText("이번 주 AI 추천 2번 남음").assertExists()
        // 규칙 추천과 같은 머리말이고, 종목을 바꾸거나 뺄 수 있다는 안내는 도움말에만 있다
        composeRule.onNodeWithText("가져올 루틴을 골라요").assertExists()
        composeRule.onNodeWithText("종목을 누르면 다른 종목으로 바꾸거나 뺄 수 있어요").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("벤치프레스").performClick()
        assertEquals(listOf(0 to 0), clicked)
        composeRule.onNodeWithText("다시 받기").performClick()
        assertEquals(1, retake)
        composeRule.onNodeWithText("루틴 1개 가져오기").assertIsEnabled()
    }

    /** 플랜 S15P31E101-733 T9. 뒤로와 "다시 받기"의 확인 창 문구와 두 단추 */
    @Test
    fun `나가기_확인_창`() {
        var reason by mutableStateOf(AiResultLeave.BACK)
        var confirmed = 0
        var dismissed = 0
        composeRule.setContent {
            GTheme {
                GAiRoutineResultScreen(
                    uiState = resultState().copy(leaveConfirm = reason),
                    actions = AiRoutineResultActions(onLeaveConfirm = { confirmed++ }, onLeaveDismiss = { dismissed++ }),
                )
            }
        }

        composeRule.onNodeWithText("추천 결과에서 나갈까요?").assertExists()
        composeRule.onNodeWithText("나가면 이 결과는 다시 볼 수 없어요. 이번 주 횟수는 돌아오지 않아요.").assertExists()
        composeRule.onNodeWithText("나가기").performClick()
        composeRule.onNodeWithText("계속 보기").performClick()
        assertEquals(1, confirmed)
        assertEquals(1, dismissed)

        reason = AiResultLeave.RETAKE
        composeRule.onNodeWithText("설문을 고쳐 다시 받을까요?").assertExists()
        composeRule.onNodeWithText("지금 결과는 사라지고, 다시 받으면 이번 주 횟수가 1번 더 줄어요.").assertExists()
        composeRule.onNodeWithText("설문 고치기").performClick()
        assertEquals(2, confirmed)
    }

    private fun resultState() =
        AiRoutineResultUiState(
            routines =
                listOf(
                    RoutineChoiceUi(
                        key = "AI_1",
                        name = "상체 A",
                        timesPerWeek = 2,
                        exercises = listOf(ExerciseChoiceUi(original = RecommendedExercise(1, 42, "벤치프레스", BodyPart.CHEST))),
                    ),
                ),
            isLoading = false,
        )
}
