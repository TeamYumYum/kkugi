package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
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
 * 리뷰 B·C. 무상태 [RoutineEditorScreen]을 Robolectric으로 그려 시작 버튼과 중량 의미 라벨을 확인한다.
 * 테스트마다 setContent는 한 번이고, 종목 카드는 LazyColumn이라 화면 아래 카드는 그려지지 않으므로 종목 하나씩 본다.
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

    @Test
    fun externalWeightShowsPlainUnit() = assertWeightUnit(WeightType.EXTERNAL, "kg")

    @Test
    fun additionalWeightShowsAdditionalUnit() = assertWeightUnit(WeightType.ADDITIONAL, "추가 kg")

    @Test
    fun assistanceWeightShowsAssistanceUnit() = assertWeightUnit(WeightType.ASSISTANCE, "보조 kg")

    private fun assertWeightUnit(
        weightType: WeightType,
        unit: String,
    ) {
        setEditor(state(routineId = 5, exercises = listOf(exerciseDraft(weightType))), onStartRoutine = null)

        composeRule.onAllNodesWithText(unit, useUnmergedTree = true).assertCountEquals(1)
    }

    private fun setEditor(
        uiState: RoutineEditorUiState,
        onStartRoutine: ((Long) -> Unit)?,
    ) {
        composeRule.setContent {
            KkugiTheme {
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
            ),
        draft = RoutineDraft(name = "상체 A", exercises = exercises),
    )

    private fun exerciseDraft(weightType: WeightType) =
        RoutineExerciseDraft(51, 42, RecordType.WEIGHT_REPS, weightType, "90", listOf(SetTargetDraft("60", "8")))
}
