package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

    /** C-2: 비어 있는 경력은 위 카드에 칩으로 펼치고, 고른 뒤에는 요약 줄로 들어간다 */
    @Test
    fun emptyFirstMovesAnsweredIntoSummary() {
        show(SurveyLayout.EMPTY_FIRST)
        composeRule.onNodeWithText("처음").assertExists()
    }

    @Test
    fun emptyFirstAnsweredShowsSummaryRow() {
        show(SurveyLayout.EMPTY_FIRST, experience = Experience.NONE)

        composeRule.onNodeWithText("2년 이상").assertDoesNotExist()
        composeRule.onNodeWithText("운동 경력").assertExists()
        composeRule.onNodeWithText("처음").assertExists()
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
