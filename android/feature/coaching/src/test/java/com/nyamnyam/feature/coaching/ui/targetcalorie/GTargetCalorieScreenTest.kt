package com.nyamnyam.feature.coaching.ui.targetcalorie

import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
            .onNodeWithContentDescription(
                "지난 2주 평균 섭취 1,950 kcal (12일 기록). 체중 변화 주 -0.14kg. 하루 추정 소모 2,100 kcal. " +
                    "추천 목표 1,600 kcal, 추정 소모보다 500 kcal 적어요",
            ).performScrollTo()
            .assertIsDisplayed()
        // 626 T3. 직접 정하기 범위가 왜 그 값인지 입력칸 아래에 보인다
        composeRule.onNodeWithText(TargetCalorieTexts.rangeReason(1600)).performScrollTo().assertIsDisplayed()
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
        composeRule.onNodeWithText("직접 정한 목표예요. 추천 목표는 1,600 kcal예요").assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL).performScrollTo().assertIsDisplayed()
    }

    /**
     * 프로필이 바뀌어 묻는 중이면 다시 계산 버튼은 맨 위 안내에 하나만 있다(REQ-COACH-17).
     * 626 T7. "목표 바꾸기" 절의 다시 계산 카드는 사라지지 않고, 맨 위에서 묻고 있다고 알린다
     */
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
        composeRule.onAllNodesWithText(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL).assertCountEquals(1)
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL).assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC).performClick()
        composeRule.onNodeWithText(TargetCalorieTexts.KEEP).performClick()
        assertEquals(1, recalculated)
        assertEquals(1, dismissed)
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_TITLE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_ASKED_ABOVE).performScrollTo().assertIsDisplayed()
    }

    /** 626 T7. 묻는 중이 아니면 맨 위를 가리키는 안내는 없고 다시 계산 버튼이 카드 안에 있다 */
    @Test
    fun recalcCardHasButtonWhenNotPending() {
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(uiState = loaded(), actions = actions(), snackbarHostState = SnackbarHostState(), today = today)
            }
        }

        composeRule.onAllNodesWithText(TargetCalorieTexts.RECALC_ASKED_ABOVE).assertCountEquals(0)
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC).performScrollTo().assertIsDisplayed()
    }

    /** S15P31E101-702. 기록이 없으면 다시 계산 버튼이 왜 있는지(기본 공식) 버튼 앞에서 알린다 */
    @Test
    fun recalcExplainsDefaultFormulaWhenNoRecords() {
        val noRecords = loaded().let { it.copy(target = it.target?.copy(basis = null)) }
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(uiState = noRecords, actions = actions(), snackbarHostState = SnackbarHostState(), today = today)
            }
        }

        composeRule.onNodeWithText(TargetCalorieTexts.RECALC_HINT_NO_RECORDS).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(TargetCalorieTexts.RECALC_HINT).assertCountEquals(0)
        composeRule.onNodeWithText(TargetCalorieTexts.RECALC).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun formulaRecalculationShowsNeutralHintAndBasis() {
        val formula = TARGET.basis!!.copy(avgIntakeKcal = null, loggedDays = null, weighIns = null, weightKgPerWeek = null)
        val recalculated = loaded().copy(target = TARGET.copy(basis = formula))
        composeRule.setContent {
            GTheme {
                GTargetCalorieScreen(uiState = recalculated, actions = actions(), snackbarHostState = SnackbarHostState(), today = today)
            }
        }

        composeRule
            .onNodeWithContentDescription("기록이 충분히 쌓이면 기록을 바탕으로 목표를 맞춰요.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule
            .onNodeWithText("기록이 충분하지 않으면 지금 프로필의 기본 공식으로 계산해요. 오늘 목표부터 바뀌어요.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** 626 T8. 앱바는 스크롤 영역 밖에 있다. 맨 아래 저장 버튼까지 내려도 뒤로 버튼과 제목이 보인다 */
    @Test
    fun appBarStaysWhenScrolled() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                GTheme {
                    GTargetCalorieScreen(
                        uiState = loaded(input = "1700"),
                        actions = actions(),
                        snackbarHostState = SnackbarHostState(),
                        modifier = Modifier.width(360.dp),
                        today = today,
                    )
                }
            }
        }

        composeRule.onNodeWithText(TargetCalorieTexts.SAVE).performScrollTo().assertIsDisplayed()
        // 맨 위 카드는 화면 밖으로 올라갔다. 스크롤이 실제로 일어났다는 뜻이다
        composeRule.onNodeWithText(TargetCalorieTexts.GOAL_LABEL).assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("뒤로").assertIsDisplayed()
        // 제목은 입력칸 라벨과 글자가 같다. 앞에 있는 것이 앱바 제목이다
        composeRule.onAllNodesWithText(TargetCalorieTexts.TITLE).onFirst().assertIsDisplayed()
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
