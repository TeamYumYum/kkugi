package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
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

/** 플랜 S15P31E101-491 T25. Route와 같이 [GTheme]로 감싼 [GRoutineEditorScreen]의 "최근 기록 불러오기"가 콜백을 한 번 부른다 */
@RunWith(RobolectricTestRunner::class)
class GRoutineEditorScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadRecentButtonCallsBack() {
        var loaded = 0
        val state =
            RoutineEditorUiState(
                isNew = false,
                routineId = 5,
                isLoading = false,
                draft =
                    RoutineDraft(
                        name = "상체 A",
                        exercises =
                            listOf(
                                RoutineExerciseDraft(
                                    51,
                                    42,
                                    RecordType.WEIGHT_REPS,
                                    WeightType.EXTERNAL,
                                    "90",
                                    listOf(SetTargetDraft("60", "8")),
                                ),
                            ),
                    ),
            )
        composeRule.setContent {
            GTheme {
                GRoutineEditorScreen(
                    uiState = state,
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
                    onLoadRecent = { loaded++ },
                )
            }
        }

        composeRule.onNodeWithText("최근 기록 불러오기").performClick()

        assertEquals(1, loaded)
    }
}
