package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.Experience
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI 설문 배치 비교([SurveyLayout])의 펼침·접힘과 단계 이동. 테스트마다 setContent는 한 번이다 */
@RunWith(RobolectricTestRunner::class)
class SurveyLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** B: 선택 항목은 접혀 있다가 "더 자세히 알려 주기"를 누르면 보인다 */
    @Test
    fun essentialsFirstHidesOptionalUntilOpened() {
        show(SurveyLayout.ESSENTIALS_FIRST)

        composeRule.onNodeWithText("운동 경력").assertExists()
        composeRule.onNodeWithText("집중할 부위").assertDoesNotExist()
        composeRule.onNodeWithText("더 자세히 알려 주기").performScrollTo().performClick()
        composeRule.onNodeWithText("집중할 부위").assertExists()
    }

    /** C: 채워진 항목은 요약 줄로 접혀 칩이 없고, 줄을 누르면 칩이 펼쳐진다. 비어 있는 운동 경력의 칩은 처음부터 보인다 */
    @Test
    fun summaryFirstExpandsRowOnTap() {
        show(SurveyLayout.SUMMARY_FIRST)

        composeRule.onNodeWithText("처음").assertExists()
        composeRule.onNodeWithText("체중 감량").assertDoesNotExist()
        composeRule.onNodeWithText("목표").performClick()
        composeRule.onNodeWithText("체중 감량").assertExists()
    }

    /** D: 필수를 채우기 전에는 "다음"이 꺼져 있다 */
    @Test
    fun stepsNeedRequiredBeforeNext() {
        show(SurveyLayout.STEPS)

        composeRule.onNodeWithText("다음").assertIsNotEnabled()
    }

    /** D: "다음"으로 2단계(선택 항목)에 가고, 뒤로 가기는 설문을 닫지 않고 1단계로 돌아온다 */
    @Test
    fun stepsMoveForwardAndBack() {
        var closed = false
        show(SurveyLayout.STEPS, experience = Experience.NONE, onBack = { closed = true })

        composeRule.onNodeWithText("다음").assertIsEnabled().performClick()
        composeRule.onNodeWithText("집중할 부위").assertExists()
        composeRule.onNodeWithText("추천받기 · 5번 남음").assertIsEnabled()
        composeRule.onNodeWithContentDescription("뒤로").performClick()

        composeRule.onNodeWithText("다음").assertExists()
        assert(!closed)
    }

    private fun show(
        layout: SurveyLayout,
        experience: Experience? = null,
        onBack: () -> Unit = {},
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
                    actions = AiRoutineSurveyActions(onBack = onBack),
                    layout = layout,
                )
            }
        }
    }
}
