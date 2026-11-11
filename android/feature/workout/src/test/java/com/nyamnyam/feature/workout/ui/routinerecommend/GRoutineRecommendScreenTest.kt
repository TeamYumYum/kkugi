package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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

    /** 플랜 S15P31E101-645 T13. W2 키워드 칩, 번호 붙은 종목, "이 루틴 저장", "다시 추천" */
    @Test
    fun w2Layout() {
        var retried = 0
        show(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))), onRetry = { retried++ })

        composeRule.onNodeWithText("주 3회").assertExists()
        composeRule.onNodeWithText("체중 감량").assertExists()
        composeRule.onNodeWithText("1").assertExists()
        composeRule.onNodeWithText("하체").assertExists()
        composeRule.onNodeWithText("이 루틴 저장").assertIsEnabled()
        composeRule.onNodeWithText("다시 추천").performClick()
        assertEquals(1, retried)
    }

    private fun show(
        state: RoutineRecommendUiState,
        onToggle: (Int) -> Unit = {},
        onCreate: () -> Unit = {},
        onRetry: () -> Unit = {},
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
                    onRetry = onRetry,
                    onCreateRoutine = onCreate,
                    onOpenRoutines = {},
                    onSave = {},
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
