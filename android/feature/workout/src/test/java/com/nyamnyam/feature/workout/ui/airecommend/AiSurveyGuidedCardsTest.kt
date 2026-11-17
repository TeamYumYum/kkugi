package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.Experience
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI 설문 안내 카드([GuidedCards])의 강조 이동, 접힘, 다시 펼치기. 테스트마다 setContent는 한 번이다 */
@RunWith(RobolectricTestRunner::class)
class AiSurveyGuidedCardsTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** 안내 카드: 경력을 고르면 접히고 강조가 일정으로, "다음"을 누르면 목표로 넘어간다. 목표의 "다음"이면 선택 카드는 열지 않고 모두 접힌다 */
    @Test
    fun guidedMovesFocusThroughCards() {
        composeRule.setContent {
            var input by remember { mutableStateOf(AiSurveyInput(timesPerWeek = 3, goal = AiGoal.STRENGTH)) }
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState = AiRoutineSurveyUiState(input = input, remainingCount = 5),
                    actions = AiRoutineSurveyActions(onExperienceSelected = { input = input.copy(experience = it) }),
                )
            }
        }

        composeRule.onNodeWithText("30분 이하").assertDoesNotExist()
        composeRule.onNodeWithText("처음").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("30분 이하").assertExists()
        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()

        composeRule.onNodeWithText("다음").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("30분 이하").assertDoesNotExist()
        composeRule.onNodeWithText("체중 감량").assertExists()

        // 목표에서 "다음"을 누르면 선택 카드로 넘어가지 않고 모두 접힌다
        composeRule.onNodeWithText("다음").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("체중 감량").assertDoesNotExist()
        composeRule.onNodeWithText("집중할 부위").assertDoesNotExist()
        composeRule.onNodeWithText("다음").assertDoesNotExist()
        composeRule.onNodeWithText("추천받기(이번 주 5번 남음)").assertIsEnabled()
    }

    /** 안내 카드: 접힌 카드를 누르면 그 카드가 다시 펼쳐진다 */
    @Test
    fun guidedReopensTappedCard() {
        show()

        composeRule.onNodeWithText("운동 목표").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("체중 감량").assertExists()
        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()
    }

    /** 안내 카드: 더 자세히 알려 주기는 항목 줄만 보이고, 누른 줄 아래에만 칩이 펼쳐진다. 다른 줄을 누르면 앞 줄은 접힌다 */
    @Test
    fun guidedMoreCardOpensOneRowAtATime() {
        show(experience = Experience.NONE)
        composeRule.onNodeWithText("더 자세히 알려 주기").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)

        composeRule.onNodeWithText("가슴").assertDoesNotExist()
        composeRule.onNodeWithText("집중할 부위").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onAllNodesWithText("가슴").assertCountEquals(1)
        composeRule.onNodeWithText("선택 안 함").assertDoesNotExist()

        composeRule.onNodeWithText("통증이나 불편한 곳").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("가슴").assertDoesNotExist()
        composeRule.onNodeWithText("무릎").assertExists()
    }

    /** 제출했다가 실패해 설문으로 돌아와도 지난 카드와 펼친 카드가 남는다(리뷰 F1) */
    @Test
    fun progressSurvivesFailureAndReturn() {
        val state =
            androidx.compose.runtime.mutableStateOf(
                AiRoutineSurveyUiState(input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.STRENGTH), remainingCount = 5),
            )
        composeRule.setContent {
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState = state.value,
                    actions =
                        AiRoutineSurveyActions(
                            onExperienceSelected = { state.value = state.value.copy(input = state.value.input.copy(experience = it)) },
                        ),
                )
            }
        }
        composeRule.onNodeWithText("처음").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("30분 이하").assertExists()

        composeRule.runOnIdle { state.value = state.value.copy(phase = SurveyPhase.FAILED) }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle { state.value = state.value.copy(phase = SurveyPhase.EDITING) }
        composeRule.mainClock.advanceTimeBy(1_000)

        composeRule.onNodeWithText("30분 이하").assertExists()
        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()
    }

    /** 경력은 있고 건강 목표가 없으면 처음 강조는 운동 목표다 */
    @Test
    fun firstFocusIsGoalWhenOnlyGoalMissing() {
        composeRule.setContent {
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState = AiRoutineSurveyUiState(input = AiSurveyInput(timesPerWeek = 3, experience = Experience.NONE)),
                    actions = AiRoutineSurveyActions(),
                )
            }
        }

        composeRule.onNodeWithText("체중 감량").assertExists()
        composeRule.onNodeWithText("30분 이하").assertDoesNotExist()
    }

    /** 목표를 "직접 입력"으로 골랐는데 메모가 비면 "다음"을 막는다 */
    @Test
    fun goalNextDisabledWhenCustomNoteBlank() {
        composeRule.setContent {
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState =
                        AiRoutineSurveyUiState(
                            input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.CUSTOM, goalNote = " ", experience = Experience.NONE),
                        ),
                    actions = AiRoutineSurveyActions(),
                )
            }
        }
        composeRule.onNodeWithText("운동 목표").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)

        composeRule.onNodeWithText("다음").assertIsNotEnabled()
    }

    private fun show(
        experience: Experience? = null,
        actions: AiRoutineSurveyActions = AiRoutineSurveyActions(),
    ) {
        composeRule.setContent {
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState =
                        AiRoutineSurveyUiState(
                            input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.STRENGTH, experience = experience),
                            weeklyTimes = 3,
                            profileGoal = AiGoal.STRENGTH,
                            remainingCount = 5,
                        ),
                    actions = actions,
                )
            }
        }
    }
}
