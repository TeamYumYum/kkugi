package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.Experience
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI 설문 배치 비교([SurveyLayout])의 펼침·접힘과 시트. 테스트마다 setContent는 한 번이다 */
@RunWith(RobolectricTestRunner::class)
class SurveyLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** C: 채워진 항목은 요약 줄로 접혀 칩이 없고, 줄을 누르면 칩이 펼쳐진다. 선택 항목은 "더 자세히 알려 주기"를 눌러야 보인다 */
    @Test
    fun summaryFirstExpandsRowAndMore() {
        show(SurveyLayout.SUMMARY_FIRST)

        composeRule.onNodeWithText("처음").assertExists()
        composeRule.onNodeWithText("체중 감량").assertDoesNotExist()
        composeRule.onNodeWithText("목표").performClick()
        composeRule.onNodeWithText("체중 감량").assertExists()
        composeRule.onNodeWithText("집중할 부위").assertDoesNotExist()
        composeRule.onNodeWithText("더 자세히 알려 주기").performScrollTo().performClick()
        composeRule.onNodeWithText("집중할 부위").assertExists()
    }

    /** C-1: 값 알약을 누르면 그 항목의 칩이 열린다 */
    @Test
    fun summaryChipsOpenOnTap() {
        show(SurveyLayout.SUMMARY_CHIPS)

        composeRule.onNodeWithText("주 3회").assertExists()
        composeRule.onNodeWithText("7회").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("주당 운동 횟수, 주 3회").performClick()
        composeRule.onNodeWithText("7회").assertExists()
    }

    /** C-2: 비어 있던 경력은 위 강조 카드에서 고르고, 고른 뒤 잠시 있다가 체크와 값만 있는 한 줄로 접힌다. 누르면 다시 펼친다 */
    @Test
    fun emptyFirstCollapsesAfterPick() {
        composeRule.setContent {
            var input by remember { mutableStateOf(AiSurveyInput(timesPerWeek = 3, goal = AiGoal.STRENGTH)) }
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState = AiRoutineSurveyUiState(input = input, remainingCount = 5),
                    actions = AiRoutineSurveyActions(onExperienceSelected = { input = input.copy(experience = it) }),
                    layout = SurveyLayout.EMPTY_FIRST,
                )
            }
        }

        composeRule.onNodeWithText("6개월~2년").performClick()
        composeRule.onNodeWithText("2년 이상").assertExists()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()
        composeRule.onNodeWithText("6개월~2년").assertExists()

        composeRule.onNodeWithText("운동 경력").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("2년 이상").assertExists()
    }

    /** C-2: 처음부터 비어 있는 필수 항목이 없으면 강조 카드 없이 요약만 있다 */
    @Test
    fun emptyFirstWithoutMissingHasNoFocusCard() {
        show(SurveyLayout.EMPTY_FIRST, experience = Experience.NONE)

        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()
        composeRule.onNodeWithText("처음").assertExists()
    }

    /** 안내 카드: 경력을 고르면 접히고 강조가 일정으로, "다음"을 누르면 목표로 넘어간다. 목표의 "다음"이면 선택 카드는 열지 않고 모두 접힌다 */
    @Test
    fun guidedMovesFocusThroughCards() {
        composeRule.setContent {
            var input by remember { mutableStateOf(AiSurveyInput(timesPerWeek = 3, goal = AiGoal.STRENGTH)) }
            GTheme {
                GAiRoutineSurveyScreen(
                    uiState = AiRoutineSurveyUiState(input = input, remainingCount = 5),
                    actions = AiRoutineSurveyActions(onExperienceSelected = { input = input.copy(experience = it) }),
                    layout = SurveyLayout.GUIDED,
                )
            }
        }

        composeRule.onNodeWithText("7회").assertDoesNotExist()
        composeRule.onNodeWithText("처음").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("7회").assertExists()
        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()

        composeRule.onNodeWithText("다음").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("7회").assertDoesNotExist()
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
        show(SurveyLayout.GUIDED)

        composeRule.onNodeWithText("운동 목표").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("체중 감량").assertExists()
        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()
    }

    /** 안내 카드: 더 자세히 알려 주기는 항목 줄만 보이고, 누른 줄 아래에만 칩이 펼쳐진다. 다른 줄을 누르면 앞 줄은 접힌다 */
    @Test
    fun guidedMoreCardOpensOneRowAtATime() {
        show(SurveyLayout.GUIDED, experience = Experience.NONE)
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

    /** C-3: 비어 있는 경력 줄은 "골라 주세요"이고, 누르면 시트가 열려 고르는 즉시 값을 넘긴다 */
    @Test
    fun listSheetsPickInSheet() {
        val picked = mutableListOf<Experience>()
        show(SurveyLayout.LIST_SHEETS, actions = AiRoutineSurveyActions(onExperienceSelected = { picked += it }))

        composeRule.onNodeWithText("골라 주세요").performClick()
        composeRule.onNodeWithText("2년 이상").performClick()

        assertEquals(listOf(Experience.OVER_2_YEARS), picked)
    }

    private fun show(
        layout: SurveyLayout,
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
                    layout = layout,
                )
            }
        }
    }
}
