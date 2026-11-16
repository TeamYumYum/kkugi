package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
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

/** 시안 화면 설계 2 W43·W44·W47·W49. 플랜 S15P31E101-490의 T19·T20 */
@RunWith(RobolectricTestRunner::class)
class GRoutineRecommendScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * W43. 머리말 "가져올 루틴을 골라요", AI 줄, 전신·분할 두 묶음(주 3회라 전신이 앞이고 "추천"), 종목 칩만 보이는 카드.
     * 카드 전체가 checkbox이고, 아래 단추는 고른 수만큼 "루틴 N개 가져오기"다. 칩이 아래 단추에 가리지 않는 폰 크기다
     */
    @Test
    @Config(qualifiers = "w393dp-h852dp")
    fun w43Layout() {
        val toggled = mutableListOf<Int>()
        val clicked = mutableListOf<Pair<Int, Int>>()
        show(
            loaded(
                listOf(
                    routine("FULL_A", "전신 A", "스쿼트", "러닝머신" to BodyPart.CARDIO, selected = true),
                    routine("FULL_B", "전신 B", "루마니안 데드리프트"),
                    routine("UPPER_A", "상체 A", "벤치프레스", style = WorkoutStyle.SPLIT),
                ),
            ),
            RoutineRecommendActions(onToggleRoutine = { toggled += it }, onExerciseClick = { r, e -> clicked += r to e }),
        )

        composeRule.onNodeWithText("가져올 루틴을 골라요").assertExists()
        composeRule.onNodeWithText("이번 주 3번 남음").assertExists()
        composeRule.onNodeWithText("전신 루틴", substring = true).assertExists()
        composeRule.onNodeWithText("추천", useUnmergedTree = true).assertExists()
        // 설명 문장은 늘 보이지 않는다. 방식 칩과 기본값 안내도 없다
        composeRule.onNodeWithText("종목을 누르면 다른 종목으로 바꾸거나 뺄 수 있어요").assertDoesNotExist()
        composeRule.onNodeWithText("전신").assertDoesNotExist()
        // 세트·횟수는 보이지 않고 종목 칩만 있다. 유산소 자리는 작은 "유산소"가 붙는다
        composeRule.onNodeWithText("유산소", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription("러닝머신").performClick()
        assertEquals(listOf(0 to 1), clicked)

        composeRule
            .onNode(isToggleable() and hasText("전신 A"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOn()
        composeRule.onNode(isToggleable() and hasText("전신 B")).assertIsOff().performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("상체 A"))
        composeRule.onNodeWithText("분할 루틴").assertExists()
        composeRule.onNode(isToggleable() and hasText("상체 A")).assertIsOff().performClick()
        assertEquals(listOf(1, 2), toggled)
        composeRule.onNodeWithText("루틴 1개 가져오기").assertIsEnabled()
    }

    /** 도움말 단추를 누르면 종목을 바꾸거나 뺄 수 있다는 말풍선이 뜬다 */
    @Test
    fun helpTipOpens() {
        show(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))))
        composeRule.onNodeWithContentDescription("도움말").performClick()
        composeRule.onNodeWithText("종목을 누르면 다른 종목으로 바꾸거나 뺄 수 있어요").assertExists()
    }

    @Test
    fun importDisabledWhenNothingSelected() {
        show(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))))
        composeRule.onNodeWithText("루틴 가져오기").assertIsNotEnabled()
    }

    /** 한 묶음만 받지 못하면 그 묶음 자리에 "불러오지 못했어요"와 다시 시도를 둔다. 다른 묶음은 그대로다 */
    @Test
    fun failedSectionRetries() {
        val retried = mutableListOf<WorkoutStyle>()
        show(
            loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))).copy(
                sections =
                    listOf(
                        RecommendSection(WorkoutStyle.FULL_BODY, SectionStatus.LOADED),
                        RecommendSection(WorkoutStyle.SPLIT, SectionStatus.FAILED),
                    ),
            ),
            RoutineRecommendActions(onRetrySection = { retried += it }),
        )
        composeRule.onNodeWithText("분할 루틴").assertExists()
        composeRule.onNodeWithText("불러오지 못했어요").assertExists()
        composeRule.onNodeWithText("다시 시도").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(WorkoutStyle.SPLIT), retried)
    }

    /** 보일 루틴이 없는 묶음(서버가 같은 묶음을 줌)은 이름째 숨긴다 */
    @Test
    fun emptySectionHidden() {
        show(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))))
        composeRule.onNodeWithText("분할 루틴").assertDoesNotExist()
    }

    /** W49. 이번 주 횟수를 다 쓰면 AI 줄을 막고 다시 받을 날을 적는다. 규칙 추천 가져오기는 그대로다 */
    @Test
    fun w49Exhausted() {
        show(
            loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트", selected = true)))
                .copy(aiCard = AiCardState.Exhausted(LocalDate.of(2026, 11, 2))),
        )
        composeRule.onNodeWithText("AI 추천을 이번 주에 다 받았어요").assertExists()
        composeRule.onNodeWithText("11월 2일(월)부터 다시 받을 수 있어요").assertExists()
        composeRule.onNodeWithText("루틴 1개 가져오기").assertIsEnabled()
    }

    /** W44. 시트에서 바꾸기·빼기. 빼면 몇 종목이 되는지 적는다. 세트·횟수 안내 문장은 없다 */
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
        composeRule.onNodeWithText("전신 A는 1종목이 돼요").assertExists()
        composeRule.onNodeWithText("세트와 횟수는 저장할 때 꾸기가 정해요").assertDoesNotExist()
        composeRule.onNodeWithText("처음엔 같은 부위", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("다른 종목으로 바꾸기").performClick()
        composeRule.onNodeWithText("이 루틴에서 빼기").performClick()
        assertEquals(listOf(0 to 1), swapped)
        assertEquals(listOf(0 to 1), removed)
    }

    /** W47·T20. 두 묶음 모두 불러오지 못하면 다시 시도와 루틴 직접 만들기를 둔다 */
    @Test
    fun w47LoadFailed() {
        var created = 0
        show(
            RoutineRecommendUiState(
                timesPerWeek = 3,
                sections = WorkoutStyle.entries.map { RecommendSection(it, SectionStatus.FAILED) },
            ),
            RoutineRecommendActions(onCreateRoutine = { created++ }),
        )
        composeRule.onNodeWithText("추천을 불러오지 못했어요").assertExists()
        composeRule.onNodeWithText("연결을 확인하고 다시 시도해 주세요.\n루틴은 직접 만들 수도 있어요.").assertExists()
        composeRule.onNodeWithText("루틴 직접 만들기").performClick()
        assertEquals(1, created)
    }

    /** W47 주석. 저장 실패도 같은 배치에 제목만 다르고, 하나도 가져오지 않았다고 적는다 */
    @Test
    fun saveFailedScreen() {
        var saved = 0
        show(
            loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트", selected = true))).copy(notice = RecommendNotice.SAVE_FAILED),
            RoutineRecommendActions(onSave = { saved++ }),
        )
        composeRule.onNodeWithText("루틴을 가져오지 못했어요").assertExists()
        composeRule.onNodeWithText("고른 루틴은 하나도 가져오지 않았어요.", substring = true).assertExists()
        composeRule.onNodeWithText("다시 시도").performClick()
        assertEquals(1, saved)
    }

    /**
     * 플랜 S15P31E101-645 T14(리뷰 F3). 360dp·글자 배율 1.3에서 가져오기 단추가 아래 줄 폭 전체(화면 − 좌우 18×2)를 쓴다.
     * Robolectric은 글자 폭을 실제 글꼴로 재지 않으므로 잘림 대신 단추가 폭 전체를 쓰는지 확인한다
     */
    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun importButtonUsesFullWidthAtLargeFont() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                GTheme {
                    GRoutineRecommendScreen(
                        uiState = loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))),
                        actions = RoutineRecommendActions(),
                    )
                }
            }
        }
        // 경계는 GTheme 배율 안의 단위로 나오므로 같은 단위인 목록(화면 폭 전체)과 비교한다
        val list = composeRule.onNode(hasScrollAction()).getBoundsInRoot()
        val button = composeRule.onNodeWithText("루틴 가져오기").getBoundsInRoot()
        assertTrue(button.width >= list.width - 18.dp * 2 - 1.dp)
    }

    /** S15P31E101-738 T9. 위 막대 오른쪽 "다른 종목 보기"는 설명이 있는 단추이고 누르면 콜백이 불린다. 저장 중에는 막힌다 */
    @Test
    fun shuffleActionInAppBar() {
        var shuffled = 0
        var state by mutableStateOf(loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))))
        composeRule.setContent {
            GTheme { GRoutineRecommendScreen(uiState = state, actions = RoutineRecommendActions(onShuffle = { shuffled++ })) }
        }

        composeRule
            .onNodeWithContentDescription("모든 루틴의 종목을 같은 부위의 다른 종목으로 바꾸기")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertIsEnabled()
        composeRule.onNodeWithText("다른 종목 보기").performClick()
        assertEquals(1, shuffled)

        state = state.copy(isSaving = true)
        composeRule.onNodeWithText("다른 종목 보기").assertIsNotEnabled()
    }

    /** T10. 바꾼 결과를 짧은 알림으로 띄우고 소비 콜백을 부른다 */
    @Test
    fun shuffleNoticeShowsToast() {
        var shown = 0
        show(
            loaded(listOf(routine("FULL_A", "전신 A", "바벨 스쿼트"))).copy(shuffleNotice = ShuffleNotice.CATALOG_FAILED),
            RoutineRecommendActions(onShuffleNoticeShown = { shown++ }),
        )
        composeRule.onNodeWithText("종목 목록을 불러오지 못했어요. 잠시 뒤 다시 눌러 주세요.").assertExists()
        assertEquals(1, shown)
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
            healthGoal = HealthGoal.LOSE,
            routines = routines,
            sections = WorkoutStyle.entries.map { RecommendSection(it, SectionStatus.LOADED) },
            aiCard = AiCardState.Available(3),
        )

    private fun routine(
        key: String,
        name: String,
        first: String,
        second: Pair<String, BodyPart>? = null,
        selected: Boolean = false,
        style: WorkoutStyle = WorkoutStyle.FULL_BODY,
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
        style = style,
    )
}
