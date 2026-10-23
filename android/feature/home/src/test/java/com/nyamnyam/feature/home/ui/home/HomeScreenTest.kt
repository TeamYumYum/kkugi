package com.nyamnyam.feature.home.ui.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.streaksAt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 플랜 S15P31E101-197 T1·T2. 무상태 [HomeScreen]을 Robolectric으로 JVM에서 그려 누르고 낭독 의미를 확인한다.
 * 화면 문구와 낭독 문구는 [HomeTexts] 상수로 찾고, 테스트 전용 태그를 생산 코드에 두지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** 오프라인 촬영 버튼을 누르면 콜백이 불린다. 안쪽 비활성 버튼이 터치를 가로채던 결함(S15P31E101-212)의 회귀를 막는다 */
    @Test
    fun offlineCaptureCallsOnCapture() {
        var captured = 0
        setHome(
            HomeUiState(
                streaks = streaksAt(dietDays = 3, workoutWeeks = 1, loadedAt = "2026-10-21T03:05:00Z"),
                calorie = calorieOf(intakeKcal = 300),
                isOffline = true,
            ),
            HomeActions(onCapture = { captured++ }),
        )

        val capture = composeRule.onNode(hasContentDescription(HomeTexts.CAPTURE) and hasClickAction())
        capture.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, HomeTexts.CAPTURE_UNAVAILABLE_STATE))
        capture.performClick()

        assertEquals(1, captured)
    }

    /**
     * 목표가 아직 준비되지 않으면 "계산 중" 배지와 안내를 보이고, 칼로리 영역은 목표를 계산 중이라고 한 문장으로 읽힌다(S15P31E101-208 D5).
     * 숫자 칸의 글자가 따로 드러나지 않는지도 본다. 하위 의미를 지우지 않으면 화면 낭독기가 같은 내용을 조각으로 다시 읽는다(리뷰 R2 F2)
     */
    @Test
    fun goalNotReadyShowsCalculating() {
        val calorie = calorieOf(intakeKcal = 300).copy(goalReady = false, targetKcal = null, remainingKcal = null)
        setHome(HomeUiState(calorie = calorie), HomeActions())

        composeRule.onNodeWithText(HomeTexts.CALORIE_CALCULATING).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(HomeTexts.calorieDescription(calorie)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(HomeTexts.CALORIE_EATEN).assertCountEquals(0)
        composeRule.onNodeWithText(HomeTexts.CALORIE_PREPARING_NOTICE).performScrollTo().assertIsDisplayed()
    }

    private fun setHome(
        uiState: HomeUiState,
        actions: HomeActions,
    ) {
        composeRule.setContent {
            KkugiTheme {
                HomeScreen(uiState = uiState, actions = actions)
            }
        }
    }
}
