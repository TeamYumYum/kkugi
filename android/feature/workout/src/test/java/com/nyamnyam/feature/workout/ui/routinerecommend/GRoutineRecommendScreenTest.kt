package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 플랜 S15P31E101-490의 T19·T20, S15P31E101-645의 T13 */
@RunWith(RobolectricTestRunner::class)
class GRoutineRecommendScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** T19. 첫 루틴만 펼친다. 체크는 checkbox 역할과 이름을 가진다. 고른 루틴이 없으면 저장 버튼이 꺼진다 */
    @Test
    fun collapsedCardsAndSelection() {
        val toggled = mutableListOf<Int>()
        val state =
            loaded(
                listOf(
                    routine("FULL_A", "전신 A", "바벨 스쿼트"),
                    routine("FULL_B", "전신 B", "루마니안 데드리프트"),
                    routine("FULL_C", "전신 C", "레그 프레스", selected = false),
                ),
            )
        show(state, onToggle = { toggled += it })

        composeRule.onNodeWithText("바벨 스쿼트").assertExists()
        composeRule.onNodeWithText("루마니안 데드리프트").assertDoesNotExist()
        composeRule
            .onNodeWithContentDescription("전신 A 저장하기")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOn()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("전신 C 저장하기"))
        composeRule
            .onNodeWithContentDescription("전신 C 저장하기")
            .assertIsOff()
            .performClick()
        assertEquals(listOf(2), toggled)
        composeRule.onNodeWithText("루틴 2개 저장").assertExists()
    }

    @Test
    fun saveDisabledWhenNothingSelected() {
        show(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트", selected = false))))
        composeRule.onNodeWithText("저장할 루틴을 골라 주세요").assertIsNotEnabled()
    }

    /** T20. 불러오지 못하면 직접 루틴 만들기를 둔다 */
    @Test
    fun loadErrorOffersManualRoutine() {
        var created = 0
        show(
            RoutineRecommendUiState(
                timesPerWeek = 3,
                requestedStyle = WorkoutStyle.FULL_BODY,
                isLoading = false,
                loadError = RecommendLoadError.FAILED,
            ),
            onCreate = { created++ },
        )
        composeRule.onNodeWithText("추천을 불러오지 못했어요").assertExists()
        composeRule.onNodeWithText("직접 루틴 만들기").performScrollTo().performClick()
        assertEquals(1, created)
    }

    /**
     * 플랜 S15P31E101-645 T13. W2 키워드 칩, 번호 붙은 종목, "이 루틴 저장". 규칙 추천에는 "다시 추천"이 없다(리뷰 F2).
     * 무게 시작 안내도 남아 있다(리뷰 F8)
     */
    @Test
    fun w2Layout() {
        show(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))))

        composeRule.onNodeWithText("주 3회").assertExists()
        composeRule.onNodeWithText("체중 감량").assertExists()
        composeRule.onNodeWithText("1").assertExists()
        composeRule.onNodeWithText("하체").assertExists()
        composeRule.onNodeWithText("이 루틴 저장").assertIsEnabled()
        composeRule.onNodeWithText("다시 추천").assertDoesNotExist()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("10회를 겨우 할 수 있는 무게", substring = true))
        composeRule.onNodeWithText("10회를 겨우 할 수 있는 무게", substring = true).assertExists()
    }

    /**
     * 플랜 S15P31E101-645 T14(리뷰 F3). 360dp·글자 배율 1.3에서 저장 버튼이 아래 줄 폭 전체(360 − 좌우 18×2)를 쓴다.
     * Robolectric은 글자 폭을 실제 글꼴로 재지 않으므로 잘림 대신 버튼이 두 칸으로 나뉘지 않고 폭 전체를 쓰는지 확인한다
     */
    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun saveButtonUsesFullWidthAtLargeFont() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                GTheme {
                    GRoutineRecommendScreen(
                        uiState = loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트", selected = false))),
                        onBack = {},
                        onStyleSelected = {},
                        onExpand = {},
                        onToggleRoutine = {},
                        onSwapExercise = { _, _ -> },
                        onRemoveExercise = { _, _ -> },
                        onRestoreExercise = { _, _ -> },
                        onRetry = {},
                        onCreateRoutine = {},
                        onOpenRoutines = {},
                        onSave = {},
                        onOpenAiSurvey = {},
                        onAiRetry = {},
                    )
                }
            }
        }
        // 경계는 GTheme 배율 안의 단위로 나오므로 같은 단위인 목록(화면 폭 전체)과 비교한다
        val list = composeRule.onNode(hasScrollAction()).getBoundsInRoot()
        val button = composeRule.onNodeWithText("저장할 루틴을 골라 주세요").getBoundsInRoot()
        assertTrue(button.width >= list.width - 18.dp * 2 - 1.dp)
    }

    private fun show(
        state: RoutineRecommendUiState,
        onToggle: (Int) -> Unit = {},
        onCreate: () -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                GRoutineRecommendScreen(
                    uiState = state,
                    onBack = {},
                    onStyleSelected = {},
                    onExpand = {},
                    onToggleRoutine = onToggle,
                    onSwapExercise = { _, _ -> },
                    onRemoveExercise = { _, _ -> },
                    onRestoreExercise = { _, _ -> },
                    onRetry = {},
                    onCreateRoutine = onCreate,
                    onOpenRoutines = {},
                    onSave = {},
                    onOpenAiSurvey = {},
                    onAiRetry = {},
                )
            }
        }
    }

    private fun loaded(routines: List<RoutineChoiceUi>) =
        RoutineRecommendUiState(
            timesPerWeek = 3,
            requestedStyle = WorkoutStyle.FULL_BODY,
            appliedStyle = WorkoutStyle.FULL_BODY,
            healthGoal = HealthGoal.LOSE,
            routines = routines,
            isLoading = false,
        )

    private fun routine(
        key: String,
        name: String,
        first: String,
        selected: Boolean = true,
    ) = RoutineChoiceUi(
        key = key,
        name = name,
        timesPerWeek = 1,
        exercises = listOf(ExerciseChoiceUi(RecommendedExercise(1, 1, first, BodyPart.LOWER_BODY))),
        selected = selected,
    )
}
