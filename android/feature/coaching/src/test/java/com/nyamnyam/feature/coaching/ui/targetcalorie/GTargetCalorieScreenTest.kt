package com.nyamnyam.feature.coaching.ui.targetcalorie

import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.FakeTargetCalorieRepository.Companion.TARGET
import com.nyamnyam.feature.coaching.data.model.HoldReason
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** 플랜 S15P31E101-604 T3·T4. 무상태 [GTargetCalorieScreen]을 Robolectric으로 그린다 */
@RunWith(RobolectricTestRunner::class)
class GTargetCalorieScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 10)

    private fun actions(
        onRecalculate: () -> Unit = {},
        onSave: () -> Unit = {},
        onRetryLoad: () -> Unit = {},
        onOpenWeightRecords: (() -> Unit)? = null,
    ) = TargetCalorieActions(
        onBack = {},
        onRetryLoad = onRetryLoad,
        onInputChange = {},
        onSave = onSave,
        onRecalculate = onRecalculate,
        onOpenWeightRecords = onOpenWeightRecords,
    )

    private fun loaded(input: String = TARGET.targetKcal.toString()) =
        TargetCalorieUiState(status = TargetCalorieStatus.LOADED, target = TARGET, input = input)

    /** T3. 360dp 폭과 글자 배율 1.3에서 목표, 근거, 다시 계산, 저장에 스크롤로 닿는다(디자인 규격 7.3) */
    @Test
    fun loadedShowsGoalBasisAndActions() {
        var recalculated = 0
        var saved = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                GTheme {
                    GTargetCalorieScreen(
                        uiState = loaded(input = "1700"),
                        actions = actions(onRecalculate = { recalculated++ }, onSave = { saved++ }),
                        snackbarHostState = SnackbarHostState(),
                        modifier = Modifier.width(360.dp),
                        today = today,
                    )
                }
            }
        }

        composeRule.onNodeWithText(TargetCalorieTexts.GOAL_LABEL).assertIsDisplayed()
        composeRule.onNodeWithText("1,600 kcal").assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.AUTO_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("다음 자동 조정은 11월 16일 (월)이에요").assertIsDisplayed()
        // 근거 카드는 화면 읽기가 요약 한 문장으로 읽는다
        composeRule
            .onNodeWithContentDescription("지난 2주 평균 섭취 1,950 kcal (12일 기록). 체중 변화 주 -0.14kg. 하루 추정 소모 2,100 kcal")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC).performScrollTo().performClick()
        composeRule
            .onNodeWithText(TargetCalorieTexts.SAVE)
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, recalculated)
        assertEquals(1, saved)
    }

    /** T3. 지금 목표와 같은 값은 저장할 수 없고, 체중 콜백이 없으면 체중 줄을 그리지 않는다 */
    @Test
    fun sameValueCannotSaveAndNoWeightLinkWithoutCallback() {
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(uiState = loaded(), actions = actions(), snackbarHostState = SnackbarHostState(), today = today)
            }
        }

        composeRule.onNodeWithText(TargetCalorieTexts.SAVE).performScrollTo().assertIsNotEnabled()
        composeRule.onAllNodesWithText(TargetCalorieTexts.WEIGHT_LINK).assertCountEquals(0)
    }

    /** T4. 근거 아래 "체중 기록하기"를 누르면 콜백이 한 번 불린다 */
    @Test
    fun weightLinkOpensRecords() {
        var opened = 0
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(
                    uiState = loaded(),
                    actions = actions(onOpenWeightRecords = { opened++ }),
                    snackbarHostState = SnackbarHostState(),
                    today = today,
                )
            }
        }

        composeRule.onNodeWithText(TargetCalorieTexts.WEIGHT_LINK).performScrollTo().performClick()
        assertEquals(1, opened)
    }

    /** 직접 정한 목표면 자동 조정 표시 대신 추천값을 알리고, 다시 계산이 그 목표를 바꾼다는 경고를 보인다(REQ-COACH-14) */
    @Test
    fun manualTargetShowsRecommendedAndOverrideWarning() {
        val manual =
            TARGET.copy(
                targetKcal = 1700,
                manualTarget = true,
                basis = TARGET.basis?.copy(holdReason = HoldReason.NOT_ENOUGH_RECORDS),
            )
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(
                    uiState = TargetCalorieUiState(status = TargetCalorieStatus.LOADED, target = manual, input = "1700"),
                    actions = actions(),
                    snackbarHostState = SnackbarHostState(),
                    today = today,
                )
            }
        }

        composeRule.onAllNodesWithText(TargetCalorieTexts.AUTO_TAG).assertCountEquals(0)
        composeRule.onNodeWithText("직접 정한 목표예요. 추천값은 1,600 kcal예요").assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL).performScrollTo().assertIsDisplayed()
    }

    /** 프로필이 바뀌어 묻는 중이면 다시 계산 버튼은 맨 위 안내에 하나만 있다(REQ-COACH-17) */
    @Test
    fun recalcPendingShowsSingleRecalcButton() {
        var recalculated = 0
        var dismissed = 0
        val pending = TARGET.copy(manualTarget = true, recalcPending = true)
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(
                    uiState = TargetCalorieUiState(status = TargetCalorieStatus.LOADED, target = pending, input = "1600"),
                    actions = actions(onRecalculate = { recalculated++ }).copy(onDismissRecalc = { dismissed++ }),
                    snackbarHostState = SnackbarHostState(),
                    today = today,
                )
            }
        }

        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_PENDING_TITLE).assertIsDisplayed()
        composeRule.onAllNodesWithText(TargetCalorieTexts.RECALC).assertCountEquals(1)
        composeRule.onAllNodesWithText(TargetCalorieTexts.RECALC_TITLE).assertCountEquals(0)
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL).assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC).performClick()
        composeRule.onNodeWithText(TargetCalorieTexts.KEEP).performClick()
        assertEquals(1, recalculated)
        assertEquals(1, dismissed)
    }

    /** 처음 읽지 못하면 안내와 다시 시도를 보인다 */
    @Test
    fun loadFailureCanRetry() {
        var retried = 0
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(
                    uiState = TargetCalorieUiState(status = TargetCalorieStatus.LOAD_FAILED),
                    actions = actions(onRetryLoad = { retried++ }),
                    snackbarHostState = SnackbarHostState(),
                    today = today,
                )
            }
        }

        composeRule.onNodeWithText(TargetCalorieTexts.LOAD_FAILED).assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.RETRY).performClick()
        assertEquals(1, retried)
    }
}
