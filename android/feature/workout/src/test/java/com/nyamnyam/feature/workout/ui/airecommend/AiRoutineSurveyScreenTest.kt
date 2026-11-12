package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Experience
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** 플랜 S15P31E101-575의 T12. 시계를 쓰는 애니메이션이 없어 기본 시계로 그린다 */
@RunWith(RobolectricTestRunner::class)
class AiRoutineSurveyScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `필수_표시와_비활성_칩과_글자_수`() {
        show(
            AiRoutineSurveyUiState(
                input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.CUSTOM, goalNote = "허리", focus = setOf(BodyPart.LOWER_BODY)),
            ),
        )

        composeRule.onNodeWithText("목표 *").assertExists()
        composeRule.onNodeWithContentDescription("목표, 필수").assertExists()
        composeRule.onNodeWithText("더 하고 싶은 부위").assertExists()
        composeRule.onNodeWithText("더 하고 싶은 부위 *").assertDoesNotExist()

        // 칩은 이름과 checkbox 역할을 가진다
        composeRule
            .onNodeWithText("3회")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsSelected()
        composeRule.onNodeWithText("4회").assertIsNotSelected()

        // 집중 하체를 골랐으므로 제외 하체는 비활성이다. 집중이 먼저, 제외가 나중에 그려진다
        val lower = composeRule.onAllNodesWithText("하체")
        lower[0].assertIsSelected().assertIsEnabled()
        lower[1].assertIsNotEnabled()
        composeRule.onAllNodesWithText("상체 전체")[1].assertIsEnabled()

        composeRule.onNodeWithText("2 / 30").assertExists()
        composeRule.onNodeWithText("0 / 200").assertExists()
    }

    @Test
    fun `제출_버튼_상태`() {
        val input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.WEIGHT_LOSS)
        show(AiRoutineSurveyUiState(input = input))
        composeRule.onNodeWithText("이 조건으로 추천받기").assertIsNotEnabled()

        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.NONE)))
        composeRule.onNodeWithText("이 조건으로 추천받기").assertIsEnabled()

        update(
            AiRoutineSurveyUiState(
                input = input.copy(experience = Experience.NONE),
                limitReached = true,
                resetsOn = LocalDate.of(2026, 11, 16),
            ),
        )
        composeRule.onNodeWithText("이번 주 AI 추천을 다 썼어요").assertExists()
        composeRule.onNodeWithText("11월 16일(월)부터 다시 받을 수 있어요", substring = true).assertExists()
        composeRule.onNodeWithText("이 조건으로 추천받기").assertIsNotEnabled()

        // 서버가 400으로 거절했으면 다시 시도 대신 설문을 고치라고 한다(리뷰 F5)
        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.NONE), invalid = true))
        composeRule.onNodeWithText("설문을 다시 확인해 주세요.", substring = true).assertExists()
    }

    @Test
    fun `만드는_중과_실패`() {
        val input = AiSurveyInput(timesPerWeek = 3)
        show(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.SUBMITTING))
        composeRule.onNodeWithText("꾸기가 루틴을 짜고 있어요").assertExists()
        composeRule.onNodeWithContentDescription("노트북을 보는 꾸기").assertExists()
        // 낭독기도 기다릴 시간을 듣는다(리뷰 F7)
        composeRule.onNodeWithText("보통 10초 안에 끝나요. 길면 1분까지 걸릴 수 있어요.").assertExists()

        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED))
        composeRule.onNodeWithText("이번 실패는 횟수에 들어가지 않아요. 잠시 뒤 다시 시도해 주세요.").assertExists()
        composeRule.onNodeWithText("규칙 추천으로 돌아가기").assertIsEnabled()

        // 만들어졌는지 모르면 횟수 이야기를 하지 않는다(리뷰 F1)
        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED, failure = SurveyFailure.UNCONFIRMED))
        composeRule.onNodeWithText("추천을 받지 못했어요").assertExists()
        composeRule.onNodeWithText("이번 실패는 횟수에 들어가지 않아요. 잠시 뒤 다시 시도해 주세요.").assertDoesNotExist()

        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED, failure = SurveyFailure.IN_PROGRESS))
        composeRule.onNodeWithText("이미 추천을 만들고 있어요").assertExists()
        composeRule.onNodeWithText("다시 확인").assertIsEnabled()
    }

    private val state = mutableStateOf(AiRoutineSurveyUiState(input = AiSurveyInput(timesPerWeek = 3)))

    /** 화면을 다시 띄우지 않고 상태만 바꾼다 */
    private fun update(next: AiRoutineSurveyUiState) {
        composeRule.runOnIdle { state.value = next }
        composeRule.waitForIdle()
    }

    private fun show(initial: AiRoutineSurveyUiState) {
        state.value = initial
        composeRule.setContent {
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState = state.value,
                    onBack = {},
                    onTimesSelected = {},
                    onStyleSelected = {},
                    onGoalSelected = {},
                    onGoalNoteChanged = {},
                    onPartToggled = { _, _ -> },
                    onUpperBodyToggled = {},
                    onPartsCleared = {},
                    onDiscomfortToggled = {},
                    onDiscomfortNoteChanged = {},
                    onSessionLengthSelected = {},
                    onExperienceSelected = {},
                    onFreeTextChanged = {},
                    onSubmit = {},
                    onRetry = {},
                )
            }
        }
    }
}
