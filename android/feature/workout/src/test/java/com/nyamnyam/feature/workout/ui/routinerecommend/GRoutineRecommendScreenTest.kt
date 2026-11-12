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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import java.time.LocalDate

/** 시안 화면 설계 2 W43·W44·W46·W47·W49. 플랜 S15P31E101-490의 T19·T20 */
@RunWith(RobolectricTestRunner::class)
class GRoutineRecommendScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** W43. 머리말, 기본 방식 안내, AI 줄, 종목 칩만 보이는 카드, 체크(checkbox), "고른 루틴 N개 저장". 칩이 아래 단추에 가리지 않는 폰 크기다 */
    @Test
    @Config(qualifiers = "w393dp-h852dp")
    fun w43Layout() {
        val toggled = mutableListOf<Int>()
        val clicked = mutableListOf<Pair<Int, Int>>()
        show(
            loaded(
                listOf(
                    routine("FULL_A", "전신 A", "스쿼트", "러닝머신" to BodyPart.CARDIO),
                    routine("FULL_B", "전신 B", "루마니안 데드리프트"),
                    routine("FULL_C", "전신 C", "레그 프레스", selected = false),
                ),
            ),
            RoutineRecommendActions(onToggleRoutine = { toggled += it }, onExerciseClick = { r, e -> clicked += r to e }),
        )

        composeRule.onNodeWithText("주 3회에 맞춘\n루틴 3개예요").assertExists()
        composeRule.onNodeWithText("한 주에 하나씩 나눠서 해요").assertExists()
        composeRule.onNodeWithText("전신").assertIsSelected()
        composeRule.onNodeWithText("주 3회 이하는\n전신이 기본이에요").assertExists()
        composeRule.onNodeWithText("이번 주 3번 남음").assertExists()
        composeRule.onNodeWithText("종목을 누르면 바꾸거나 빼요").assertExists()
        // 세트·횟수는 보이지 않고 종목 칩만 있다. 유산소 자리는 작은 "유산소"가 붙는다
        composeRule.onNodeWithText("유산소", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription("러닝머신").performClick()
        assertEquals(listOf(0 to 1), clicked)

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
        composeRule.onNodeWithText("고른 루틴 2개 저장").assertIsEnabled()
    }

    @Test
    fun saveDisabledWhenNothingSelected() {
        show(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트", selected = false))))
        composeRule.onNodeWithText("저장할 루틴을 골라 주세요").assertIsNotEnabled()
    }

    /** W49. 이번 주 횟수를 다 쓰면 AI 줄을 막고 다시 받을 날을 적는다. 규칙 추천 저장은 그대로다 */
    @Test
    fun w49Exhausted() {
        show(
            loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트")))
                .copy(aiCard = AiCardState.Exhausted(LocalDate.of(2026, 11, 2))),
        )
        composeRule.onNodeWithText("AI 추천을 이번 주에 다 받았어요").assertExists()
        composeRule.onNodeWithText("11월 2일(월)부터 다시 받을 수 있어요").assertExists()
        composeRule.onNodeWithText("고른 루틴 1개 저장").assertIsEnabled()
    }

    /** W44. 시트에서 바꾸기·빼기. 빼면 몇 종목이 되는지 적는다 */
    @Test
    fun w44Sheet() {
        val swapped = mutableListOf<Pair<Int, Int>>()
        val removed = mutableListOf<Pair<Int, Int>>()
        show(
            loaded(listOf(routine("FULL_A", "전신 A", "스쿼트", "랫 풀다운" to BodyPart.BACK)))
                .copy(exerciseSheet = ExerciseSheetTarget(0, 1)),
            RoutineRecommendActions(onSwapExercise = { r, e -> swapped += r to e }, onRemoveExercise = { r, e -> removed += r to e }),
        )
        composeRule.onNodeWithText("전신 A · 2번째 종목").assertExists()
        composeRule.onNodeWithText("처음엔 같은 부위(등) 운동을 보여 줘요").assertExists()
        composeRule.onNodeWithText("전신 A는 1종목이 돼요").assertExists()
        composeRule.onNodeWithText("세트와 횟수는 저장할 때 꾸기가 정해요").assertExists()
        composeRule.onNodeWithText("다른 종목으로 바꾸기").performClick()
        composeRule.onNodeWithText("이 루틴에서 빼기").performClick()
        assertEquals(listOf(0 to 1), swapped)
        assertEquals(listOf(0 to 1), removed)
    }

    /** W46. 루틴마다 "세부 설정", 일정은 따로 정한다는 안내, "내 루틴 보기" */
    @Test
    fun w46Saved() {
        val opened = mutableListOf<Long>()
        var schedule = 0
        var routines = 0
        show(
            loaded(emptyList()).copy(
                saved = listOf(SavedRoutineUi(11, "전신 A", 7, zeroWeight = true), SavedRoutineUi(12, "전신 B", 6, zeroWeight = false)),
            ),
            RoutineRecommendActions(onOpenRoutine = { opened += it }, onOpenSchedule = { schedule++ }, onOpenRoutines = { routines++ }),
        )
        composeRule.onNodeWithText("루틴 2개를\n내 루틴에 저장했어요").assertExists()
        composeRule.onNodeWithText("7종목 · 무게 0kg").assertExists()
        composeRule.onNodeWithText("6종목").assertExists()
        composeRule.onNodeWithContentDescription("전신 B 세부 설정").performClick()
        composeRule.onNodeWithText("일정 잡기").performClick()
        composeRule.onNodeWithText("내 루틴 보기").performClick()
        assertEquals(listOf(12L), opened)
        assertEquals(1, schedule)
        assertEquals(1, routines)
    }

    /** W47·T20. 불러오지 못하면 다시 시도와 루틴 직접 만들기를 둔다 */
    @Test
    fun w47LoadFailed() {
        var created = 0
        show(
            RoutineRecommendUiState(
                timesPerWeek = 3,
                requestedStyle = WorkoutStyle.FULL_BODY,
                isLoading = false,
                loadError = RecommendLoadError.FAILED,
            ),
            RoutineRecommendActions(onCreateRoutine = { created++ }),
        )
        composeRule.onNodeWithText("추천을 불러오지 못했어요").assertExists()
        composeRule.onNodeWithText("연결을 확인하고 다시 시도해 주세요.\n루틴은 직접 만들 수도 있어요.").assertExists()
        composeRule.onNodeWithText("루틴 직접 만들기").performClick()
        assertEquals(1, created)
    }

    /** W47 주석. 저장 실패도 같은 배치에 제목만 다르고, 하나도 저장되지 않았다고 적는다 */
    @Test
    fun saveFailedScreen() {
        var saved = 0
        show(
            loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))).copy(notice = RecommendNotice.SAVE_FAILED),
            RoutineRecommendActions(onSave = { saved++ }),
        )
        composeRule.onNodeWithText("루틴을 저장하지 못했어요").assertExists()
        composeRule.onNodeWithText("고른 루틴은 하나도 저장되지 않았어요.", substring = true).assertExists()
        composeRule.onNodeWithText("다시 시도").performClick()
        assertEquals(1, saved)
    }

    /**
     * 플랜 S15P31E101-645 T14(리뷰 F3). 360dp·글자 배율 1.3에서 저장 버튼이 아래 줄 폭 전체(화면 − 좌우 18×2)를 쓴다.
     * Robolectric은 글자 폭을 실제 글꼴로 재지 않으므로 잘림 대신 버튼이 폭 전체를 쓰는지 확인한다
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
                        actions = RoutineRecommendActions(),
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
        actions: RoutineRecommendActions = RoutineRecommendActions(),
    ) {
        composeRule.setContent {
            GTheme { GRoutineRecommendScreen(uiState = state, actions = actions) }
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
            aiCard = AiCardState.Available(3),
        )

    private fun routine(
        key: String,
        name: String,
        first: String,
        second: Pair<String, BodyPart>? = null,
        selected: Boolean = true,
    ) = RoutineChoiceUi(
        key = key,
        name = name,
        timesPerWeek = 1,
        exercises =
            listOfNotNull(
                ExerciseChoiceUi(RecommendedExercise(1, 1, first, BodyPart.LOWER_BODY)),
                second?.let { (exercise, part) -> ExerciseChoiceUi(RecommendedExercise(2, 2, exercise, part)) },
            ),
        selected = selected,
    )
}
