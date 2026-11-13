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
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** 시안 화면 설계 2 W48a(안 A)·W50·W51과 409 안내. 플랜 S15P31E101-575의 T12 */
@RunWith(RobolectricTestRunner::class)
class AiRoutineSurveyScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** W48a-1. 필수·선택 표시, 가져온 값 안내, 막힌 부위와 그 이유, 글자 수 */
    @Test
    fun `필수_표시와_막힌_칩과_글자_수`() {
        show(
            AiRoutineSurveyUiState(
                input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.CUSTOM, goalNote = "허리", focus = setOf(BodyPart.LOWER_BODY)),
                weeklyTimes = 3,
                profileGoal = AiGoal.WEIGHT_LOSS,
                remainingCount = 3,
            ),
        )

        composeRule.onNodeWithText("이번 주 3번 남음").assertExists()
        composeRule.onNodeWithContentDescription("목표, 필수").assertExists()
        composeRule.onNodeWithText("주간 목표에서 가져왔어요").assertExists()
        // 목표를 바꿨으므로 건강 목표에서 가져왔다는 말은 없다
        composeRule.onNodeWithText("건강 목표에서 가져왔어요").assertDoesNotExist()
        composeRule.onNodeWithText("집중할 부위").assertExists()

        composeRule
            .onNodeWithText("3회")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsSelected()
        composeRule.onNodeWithText("4회").assertIsNotSelected()

        // 집중 하체를 골랐으므로 빼고 싶은 부위의 하체는 막힌다. 집중이 먼저, 빼기가 나중에 그려진다
        val lower = composeRule.onAllNodesWithText("하체")
        lower[0].assertIsSelected().assertIsEnabled()
        lower[1].assertIsNotEnabled()
        composeRule.onAllNodesWithText("상체 전체")[1].assertIsEnabled()
        composeRule.onNodeWithText("하체는 집중할 부위로 골라서 뺄 수 없어요").assertExists()

        composeRule.onNodeWithText("2 / 30자").assertExists()
        composeRule.onNodeWithText("0 / 200자").assertExists()
    }

    /** W48a-1·2. 막힌 이유는 단추 위에 적고, 열리면 남은 횟수와 줄어드는 때를 적는다 */
    @Test
    fun `제출_버튼_상태`() {
        val input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.WEIGHT_LOSS)
        show(AiRoutineSurveyUiState(input = input, remainingCount = 3))
        composeRule.onNodeWithText("운동 경력을 골라야 추천받을 수 있어요").assertExists()
        composeRule.onNodeWithText("추천받기").assertIsNotEnabled()

        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.FROM_6_MONTHS_TO_2_YEARS), remainingCount = 3))
        composeRule.onNodeWithText("추천을 받으면 이번 주 남은 횟수가 1번 줄어요").assertExists()
        composeRule.onNodeWithText("추천받기(이번 주 3번 남음)").assertIsEnabled()

        update(
            AiRoutineSurveyUiState(
                input = input.copy(experience = Experience.NONE),
                remainingCount = 0,
                limitReached = true,
                resetsOn = LocalDate.of(2026, 11, 16),
            ),
        )
        composeRule.onNodeWithText("이번 주 횟수를 다 썼어요. 11월 16일(월)부터 다시 받을 수 있어요").assertExists()
        composeRule.onNodeWithText("추천받기").assertIsNotEnabled()

        // 서버가 400으로 거절했으면 다시 시도 대신 설문을 고치라고 한다(리뷰 F5)
        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.NONE), invalid = true))
        composeRule.onNodeWithText("설문을 다시 확인해 주세요.", substring = true).assertExists()

        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.NONE, discomfort = setOf(DiscomfortArea.CUSTOM))))
        composeRule.onNodeWithText("불편한 곳을 직접 적어야 추천받을 수 있어요").assertExists()
    }

    /** W50·W51·409 */
    @Test
    fun `기다림과_실패`() {
        val input =
            AiSurveyInput(
                timesPerWeek = 3,
                goal = AiGoal.WEIGHT_LOSS,
                focus = setOf(BodyPart.CHEST),
                discomfort = setOf(DiscomfortArea.KNEE),
            )
        show(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.SUBMITTING))
        composeRule.onNodeWithText("꾸기가 루틴을 짜고 있어요").assertExists()
        composeRule.onNodeWithContentDescription("노트북을 보는 꾸기").assertExists()
        composeRule.onNodeWithText("길면 1분쯤 걸려요").assertExists()
        // 고른 내용은 항목마다 따로 그린다("무릎 불/편"처럼 항목 안에서 줄이 갈리지 않게)
        listOf("주 3회 · ", "체중 감량 · ", "45~60분 · ", "집중 가슴 · ", "무릎 불편").forEach { composeRule.onNodeWithText(it).assertExists() }

        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED, remainingCount = 3))
        composeRule.onNodeWithText("이번엔 루틴을 짜지 못했어요").assertExists()
        composeRule.onNodeWithText("이번 주 횟수는 그대로예요(3번 남음).\n다시 받거나, 규칙 추천을 쓸 수 있어요.").assertExists()
        composeRule.onNodeWithText("규칙 추천 보기").assertIsEnabled()
        composeRule.onNodeWithText("루틴 직접 만들기").assertExists()

        // 만들어졌는지 모르면 횟수 이야기를 하지 않는다(리뷰 F1)
        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED, failure = SurveyFailure.UNCONFIRMED))
        composeRule.onNodeWithText("추천을 받았는지 확인하지 못했어요").assertExists()
        composeRule.onNodeWithText("이번 주 횟수는 그대로예요", substring = true).assertDoesNotExist()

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
            GTheme { GAiRoutineSurveyScreen(uiState = state.value, actions = AiRoutineSurveyActions()) }
        }
    }
}
