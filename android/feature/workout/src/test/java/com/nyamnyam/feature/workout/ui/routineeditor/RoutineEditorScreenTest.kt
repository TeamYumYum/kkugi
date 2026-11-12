package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 무상태 [RoutineEditorScreen]을 [GTheme]로 감싸 Robolectric으로 그린다. 리뷰 B·C와 S15P31E101-491 T25의 테스트를
 * 시안 G 화면으로 옮겼고(S15P31E101-645), 같은 플랜의 T7·T8을 더했다. 테스트마다 setContent는 한 번이다.
 */
@RunWith(RobolectricTestRunner::class)
class RoutineEditorScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun startButtonHiddenWithoutCallback() {
        setEditor(state(routineId = 5), onStartRoutine = null)

        composeRule.onAllNodesWithText("이 루틴으로 시작").assertCountEquals(0)
    }

    @Test
    fun startButtonPassesRoutineId() {
        var started: Long? = null
        setEditor(state(routineId = 5), onStartRoutine = { started = it })

        composeRule.onNodeWithText("이 루틴으로 시작").performClick()

        assertEquals(5L, started)
    }

    @Test
    fun startButtonHiddenForNewRoutine() {
        setEditor(state(routineId = null), onStartRoutine = {})

        composeRule.onAllNodesWithText("이 루틴으로 시작").assertCountEquals(0)
    }

    /** 리뷰 C. 중량 의미는 종목 상세의 단위로 구분한다 */
    @Test
    fun externalWeightShowsPlainUnit() = assertWeightUnit(WeightType.EXTERNAL, "kg")

    @Test
    fun additionalWeightShowsAdditionalUnit() = assertWeightUnit(WeightType.ADDITIONAL, "추가 kg")

    @Test
    fun assistanceWeightShowsAssistanceUnit() = assertWeightUnit(WeightType.ASSISTANCE, "보조 kg")

    /** 플랜 S15P31E101-491 T25. "최근 기록 불러오기"가 콜백을 한 번 부른다 */
    @Test
    fun loadRecentButtonCallsBack() {
        var loaded = 0
        setEditor(state(routineId = 5), onStartRoutine = null, onLoadRecent = { loaded++ })

        composeRule.onNodeWithText("최근 기록 불러오기").performClick()

        assertEquals(1, loaded)
    }

    /** 플랜 S15P31E101-645 T7. 번호 붙은 종목과 요약, 예상 시간을 보이고 반복 요일·루틴 단위 휴식은 숨긴다 */
    @Test
    fun listShowsNumberedExercisesAndEstimate() {
        val exercises =
            listOf(
                exerciseDraft(WeightType.EXTERNAL, sets = 3),
                RoutineExerciseDraft(52, 7, RecordType.DURATION, WeightType.NONE, "30", listOf(SetTargetDraft(durationSeconds = "45"))),
            )
        setEditor(state(routineId = 5, exercises = exercises), onStartRoutine = null)

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("02"))
        composeRule.onNodeWithText("01").assertExists()
        composeRule.onNodeWithText("02").assertExists()
        composeRule.onNodeWithText("바벨 벤치프레스").assertExists()
        composeRule.onNodeWithText("3세트 · 60kg × 8회").assertExists()
        composeRule.onNodeWithText("1세트 · 45초").assertExists()
        composeRule.onNodeWithText("예상 시간").assertExists()
        // 3 × (40 + 90) + 1 × (40 + 30) = 460초 → 7.7분 → 10분
        composeRule.onNodeWithText("약 10분").assertExists()
        composeRule.onNodeWithText("반복 요일").assertDoesNotExist()
        composeRule.onNodeWithText("세트 사이 휴식").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("세트 사이 휴식").assertDoesNotExist()
    }

    /** 플랜 S15P31E101-645 T8. 종목 줄을 누르면 그 순번으로 상세를 연다 */
    @Test
    fun tappingExerciseOpensDetail() {
        val opened = mutableListOf<Int>()
        setEditor(state(routineId = 5), onStartRoutine = null, onOpenExercise = { opened += it })

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("바벨 벤치프레스"))
        composeRule.onNodeWithText("바벨 벤치프레스").performClick()

        assertEquals(listOf(0), opened)
    }

    /** 플랜 S15P31E101-645 T15(리뷰 F4). 오류가 있는 종목은 목록 줄에 단서를 보이고, 상세에서는 그 칸의 오류 문구를 보인다 */
    @Test
    fun exerciseErrorShowsInListRow() {
        setEditor(state(routineId = 5).copy(errors = listOf(DraftError(DraftField.REPS, 0, 0))), onStartRoutine = null)

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("입력을 확인해 주세요"))
        composeRule.onNodeWithText("입력을 확인해 주세요").assertExists()
        composeRule.onNodeWithText("1세트 · 60kg × 8회").assertDoesNotExist()
    }

    @Test
    fun exerciseErrorShowsFieldMessageInDetail() {
        setEditor(
            state(routineId = 5).copy(errors = listOf(DraftError(DraftField.REPS, 0, 0)), openedExerciseIndex = 0),
            onStartRoutine = null,
        )

        composeRule.onNodeWithText("1부터 999회 사이 정수예요.").assertExists()
        composeRule.onNodeWithText("0부터 1000kg, 소수 둘째 자리까지예요.").assertDoesNotExist()
    }

    /** 플랜 S15P31E101-645 T16(리뷰 F6). 종목은 있는데 세트가 없으면 세트를 더하라고 안내한다 */
    @Test
    fun estimateAsksForSetsWhenExerciseHasNone() {
        val empty = RoutineExerciseDraft(51, 42, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, "90", emptyList())
        setEditor(state(routineId = 5, exercises = listOf(empty)), onStartRoutine = null)

        composeRule.onNodeWithText("세트를 추가하면 계산해요").assertExists()
        composeRule.onNodeWithText("종목을 추가하면 계산해요").assertDoesNotExist()
    }

    private fun assertWeightUnit(
        weightType: WeightType,
        unit: String,
    ) {
        setEditor(
            state(routineId = 5, exercises = listOf(exerciseDraft(weightType))).copy(openedExerciseIndex = 0),
            onStartRoutine = null,
        )

        composeRule.onNodeWithContentDescription("세트 사이 휴식").assertExists()
        composeRule.onAllNodesWithText(unit, useUnmergedTree = true).assertCountEquals(1)
    }

    private fun setEditor(
        uiState: RoutineEditorUiState,
        onStartRoutine: ((Long) -> Unit)?,
        onLoadRecent: () -> Unit = {},
        onOpenExercise: (Int) -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                RoutineEditorScreen(
                    uiState = uiState,
                    onBack = {},
                    onNameChanged = {},
                    onRestChanged = { _, _ -> },
                    onTargetChanged = { _, _, _, _ -> },
                    onAddSet = {},
                    onCopySet = { _, _ -> },
                    onRemoveSet = { _, _ -> },
                    onRemoveExercise = {},
                    onAddExercise = {},
                    onSave = {},
                    onDeleteRequested = {},
                    onDeleteDismissed = {},
                    onDeleteConfirmed = {},
                    onRetryLoad = {},
                    onStartRoutine = onStartRoutine,
                    onLoadRecent = onLoadRecent,
                    onOpenExercise = onOpenExercise,
                )
            }
        }
    }

    private fun state(
        routineId: Long?,
        exercises: List<RoutineExerciseDraft> = listOf(exerciseDraft(WeightType.EXTERNAL)),
    ) = RoutineEditorUiState(
        isNew = routineId == null,
        routineId = routineId,
        isLoading = false,
        catalog =
            mapOf(
                42L to
                    Exercise(42, "바벨 벤치프레스", "Bench Press", BodyPart.CHEST, Equipment.BARBELL, RecordType.WEIGHT_REPS, WeightType.EXTERNAL),
                7L to Exercise(7, "플랭크", "Plank", BodyPart.CORE, Equipment.BODYWEIGHT, RecordType.DURATION, WeightType.NONE),
            ),
        draft = RoutineDraft(name = "상체 A", exercises = exercises),
    )

    private fun exerciseDraft(
        weightType: WeightType,
        sets: Int = 1,
    ) = RoutineExerciseDraft(51, 42, RecordType.WEIGHT_REPS, weightType, "90", List(sets) { SetTargetDraft("60", "8") })
}
