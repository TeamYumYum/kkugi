package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.FakeWeeklyReportRepository
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.Nutrient
import com.nyamnyam.feature.coaching.data.model.WeeklyReportNutrients
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeightTrend
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/** 플랜 S15P31E101-461 T5·T6·T21·T22. 무상태 [GWeeklyReportScreen]을 Robolectric으로 그린다 */
@RunWith(RobolectricTestRunner::class)
class WeeklyReportScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(state: WeeklyReportUiState) {
        composeRule.setContent {
            GTheme {
                GWeeklyReportScreen(uiState = state, onBack = {}, onRetry = {})
            }
        }
    }

    /** T5 */
    @Test
    fun showsNoRecordText() {
        val report =
            FakeWeeklyReportRepository
                .report()
                .copy(weight = WeeklyReportWeight(null, null, null, WeightTrend.NO_RECORD))
                .toContent()
        show(WeeklyReportUiState.Loaded(report))

        composeRule.onNodeWithText(WeeklyReportTexts.NO_RECORD).performScrollTo().assertExists()
        // 다른 섹션은 서버 값을 그대로 보인다
        composeRule.onNodeWithText("4 / 7일").assertExists()
        composeRule.onNodeWithText("3/4").performScrollTo().assertExists()
    }

    /** T6 */
    @Test
    fun onboardingWeek_showsPeriod() {
        val week = LocalDate.of(2026, 11, 9)
        val report = FakeWeeklyReportRepository.report(week = week, periodStart = LocalDate.of(2026, 11, 12)).toContent()
        show(WeeklyReportUiState.Loaded(report))

        composeRule.onNodeWithText(WeeklyReportTexts.TITLE).assertExists()
        composeRule.onNodeWithText("11월 12일 - 11월 15일").assertExists()
        composeRule.onNodeWithText("4일 · 첫 주").assertExists()
        composeRule.onAllNodesWithText(WeeklyReportTexts.NO_RECORD).assertCountEquals(0)
    }

    /** T21. 코멘트를 맨 위 말풍선에, 서버 라벨을 칩 문구로, 영양소 달성률은 정수로 버려 보인다(2026-11-03 화면 결정, 리뷰 X2·X3) */
    @Test
    fun showsCommentTagsAndRoundedRates() {
        val report =
            FakeWeeklyReportRepository
                .report()
                .copy(nutrients = WeeklyReportNutrients(BigDecimal("96.2"), BigDecimal("89.5"), BigDecimal("104.4"), Nutrient.PROTEIN))
                .toContent(HealthGoal.LOSE)
        show(WeeklyReportUiState.Loaded(report))

        composeRule.onNodeWithText("이번 주에도 식단을 꾸준히 기록했어요.").assertExists()
        composeRule.onNodeWithText("절반쯤 지켰어요").assertExists()
        composeRule.onNodeWithText("평균 섭취 1,820kcal").assertExists()
        composeRule.onNodeWithText("단백질이 부족했어요").performScrollTo().assertExists()
        composeRule.onNodeWithText("96%").performScrollTo().assertExists()
        // 89.5%는 90% 미만 판정과 어긋나지 않게 "89%"로 보인다
        composeRule.onNodeWithText("89%").performScrollTo().assertExists()
        composeRule.onNodeWithText("104%").performScrollTo().assertExists()
        composeRule.onNodeWithText("아쉽게 놓쳤어요").performScrollTo().assertExists()
        composeRule.onNodeWithText("0.5kg 줄었어요").performScrollTo().assertExists()
        composeRule.onNodeWithText("72.4kg에서").performScrollTo().assertExists()
        // 감량 목표에 맞는 체중 변화는 색과 함께 화면 읽기 문구로도 알린다
        composeRule
            .onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, WeeklyReportTexts.WEIGHT_ON_TRACK))
            .assertExists()
    }

    /** T22. 불러오기 실패는 G 오류 화면으로 보이고 다시 시도를 부른다(리뷰 X7·X9) */
    @Test
    fun errorState_retries() {
        var retried = 0
        composeRule.setContent {
            GTheme { GWeeklyReportScreen(uiState = WeeklyReportUiState.Error, onBack = {}, onRetry = { retried++ }) }
        }

        composeRule.onNodeWithText(WeeklyReportTexts.ERROR).assertExists()
        composeRule.onNodeWithText(WeeklyReportTexts.ERROR_HINT).assertExists()
        composeRule.onNodeWithText("다시 시도").performClick()
        assertEquals(1, retried)
    }

    /** T22. 리포트가 없으면 G 빈 화면으로 보인다(리뷰 X7) */
    @Test
    fun emptyState() {
        show(WeeklyReportUiState.Empty)

        composeRule.onNodeWithText(WeeklyReportTexts.EMPTY).assertExists()
        composeRule.onNodeWithText(WeeklyReportTexts.EMPTY_HINT).assertExists()
    }

    /** 525 T9. 이전 화살표만 누를 수 있고, 다음 화살표는 꺼져 있으며, 둘 다 화면 읽기 설명이 있다 */
    @Test
    fun arrows() {
        var previous = 0
        var next = 0
        val week = LocalDate.of(2026, 11, 9)
        composeRule.setContent {
            GTheme {
                GWeeklyReportScreen(
                    uiState = WeeklyReportUiState.Loaded(FakeWeeklyReportRepository.report(week).toContent()),
                    onBack = {},
                    onRetry = {},
                    navigation = WeekNavigation(week, previous = week.minusWeeks(1), next = null),
                    onPrevious = { previous++ },
                    onNext = { next++ },
                )
            }
        }

        composeRule.onNodeWithText(WeeklyReportTexts.weekLabel(week)).assertExists()
        composeRule.onNodeWithContentDescription(WeeklyReportTexts.PREVIOUS_WEEK).assertIsEnabled().performClick()
        composeRule.onNodeWithContentDescription(WeeklyReportTexts.NEXT_WEEK).assertIsNotEnabled().performClick()
        assertEquals(1, previous)
        assertEquals(0, next)
    }
}
