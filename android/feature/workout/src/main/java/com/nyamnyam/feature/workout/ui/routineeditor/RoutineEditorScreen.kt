package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiIconButton
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.component.KkugiTextFieldSize
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType

/**
 * 상태와 콜백만 받는 무상태 편집 화면(규칙 screen-no-viewmodel-param).
 * 세트 목표는 종목의 기록 방식에 맞는 칸만 보인다(D24). 제공 중단 종목은 라벨로 표시하고 편집은 허용한다(D33).
 */
@Composable
fun RoutineEditorScreen(
    uiState: RoutineEditorUiState,
    onBack: () -> Unit,
    onNameChanged: (String) -> Unit,
    onRestChanged: (Int, String) -> Unit,
    onTargetChanged: (Int, Int, DraftField, String) -> Unit,
    onAddSet: (Int) -> Unit,
    onCopySet: (Int, Int) -> Unit,
    onRemoveSet: (Int, Int) -> Unit,
    onRemoveExercise: (Int) -> Unit,
    onAddExercise: () -> Unit,
    onSave: () -> Unit,
    onDeleteRequested: () -> Unit,
    onDeleteDismissed: () -> Unit,
    onDeleteConfirmed: () -> Unit,
    onRetryLoad: () -> Unit,
    modifier: Modifier = Modifier,
    onStartRoutine: ((Long) -> Unit)? = null,
) {
    val spacing = KkugiTheme.spacing
    val busy = uiState.isSaving || uiState.isDeleting
    val editable = !uiState.isLoading && !uiState.loadFailed && !busy
    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KkugiAppBar(
            title = stringResource(if (uiState.isNew) R.string.routine_editor_title_new else R.string.routine_editor_title_edit),
            onBack = onBack,
            actions = {
                if (!uiState.isNew && editable) {
                    KkugiAppBarTextAction(text = stringResource(R.string.routine_delete), onClick = onDeleteRequested)
                }
            },
        )
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.x3)) {
            uiState.notice?.let { notice ->
                item {
                    KkugiCallout(
                        text = stringResource(notice.message()),
                        tone = if (notice == RoutineEditorNotice.CONNECTION) KkugiCalloutTone.Informative else KkugiCalloutTone.Warning,
                        modifier = Modifier.padding(horizontal = spacing.globalGutter),
                    )
                }
            }
            if (uiState.isLoading) {
                item { Hint(stringResource(R.string.routine_loading)) }
                return@LazyColumn
            }
            if (uiState.loadFailed) {
                // 기존 루틴을 읽지 못했다. 빈 초안으로 전체 교체하지 않도록 편집·저장 대신 재시도만 둔다(리뷰 D)
                item {
                    KkugiButton(
                        text = stringResource(R.string.routine_retry_load),
                        onClick = onRetryLoad,
                        variant = KkugiButtonVariant.NeutralOutline,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter),
                    )
                }
                return@LazyColumn
            }
            item {
                KkugiTextField(
                    value = uiState.draft.name,
                    onValueChange = onNameChanged,
                    label = stringResource(R.string.routine_name_label),
                    placeholder = stringResource(R.string.routine_name_placeholder),
                    errorMessage = if (uiState.error(DraftField.NAME)) stringResource(R.string.routine_name_error) else null,
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter),
                )
            }
            itemsIndexed(uiState.draft.exercises) { exerciseIndex, exercise ->
                ExerciseCard(
                    exerciseIndex = exerciseIndex,
                    exercise = exercise,
                    catalogExercise = uiState.catalog[exercise.exerciseId],
                    uiState = uiState,
                    editable = editable,
                    onRestChanged = onRestChanged,
                    onTargetChanged = onTargetChanged,
                    onAddSet = onAddSet,
                    onCopySet = onCopySet,
                    onRemoveSet = onRemoveSet,
                    onRemoveExercise = onRemoveExercise,
                )
            }
            item {
                if (uiState.error(DraftField.EXERCISES)) ErrorText(stringResource(R.string.routine_exercises_error))
                KkugiButton(
                    text = stringResource(R.string.routine_add_exercise),
                    onClick = onAddExercise,
                    variant = KkugiButtonVariant.NeutralOutline,
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter),
                )
            }
        }
        if (!uiState.loadFailed) {
            KkugiBottomCta {
                val routineId = uiState.routineId
                if (onStartRoutine != null && routineId != null) {
                    KkugiButton(
                        text = stringResource(R.string.routine_start),
                        onClick = { onStartRoutine(routineId) },
                        variant = KkugiButtonVariant.NeutralWeak,
                        enabled = editable,
                        modifier = Modifier.weight(1f),
                    )
                }
                KkugiButton(
                    text = stringResource(R.string.routine_save),
                    onClick = onSave,
                    loading = uiState.isSaving,
                    enabled = editable,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    if (uiState.showDeleteDialog) {
        KkugiAlertDialog(
            title = stringResource(R.string.routine_delete_title),
            description = stringResource(R.string.routine_delete_description),
            onDismissRequest = onDeleteDismissed,
            confirmText = stringResource(R.string.routine_delete),
            onConfirm = onDeleteConfirmed,
        )
    }
}

@Composable
private fun ExerciseCard(
    exerciseIndex: Int,
    exercise: RoutineExerciseDraft,
    catalogExercise: Exercise?,
    uiState: RoutineEditorUiState,
    editable: Boolean,
    onRestChanged: (Int, String) -> Unit,
    onTargetChanged: (Int, Int, DraftField, String) -> Unit,
    onAddSet: (Int) -> Unit,
    onCopySet: (Int, Int) -> Unit,
    onRemoveSet: (Int, Int) -> Unit,
    onRemoveExercise: (Int) -> Unit,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter),
        verticalArrangement = Arrangement.spacedBy(spacing.x2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = catalogExercise?.nameKo ?: stringResource(R.string.routine_exercise_discontinued),
                    style = KkugiTheme.typography.t3,
                    color = if (catalogExercise == null) KkugiTheme.colors.fgNeutralMuted else KkugiTheme.colors.fgNeutral,
                )
                Text(
                    text =
                        catalogExercise?.let {
                            stringResource(
                                R.string.routine_exercise_detail,
                                bodyPartLabel(it.bodyPart),
                                equipmentLabel(it.equipment),
                            )
                        }
                            ?: stringResource(R.string.routine_exercise_discontinued_detail),
                    style = KkugiTheme.typography.t5,
                    color = KkugiTheme.colors.fgNeutralMuted,
                )
            }
            KkugiIconButton(
                icon = KkugiIcons.xmark,
                contentDescription = stringResource(R.string.routine_remove_exercise),
                onClick = { onRemoveExercise(exerciseIndex) },
                enabled = editable,
            )
        }
        KkugiTextField(
            value = exercise.restSeconds,
            onValueChange = { onRestChanged(exerciseIndex, it) },
            label = stringResource(R.string.routine_rest_label),
            unit = stringResource(R.string.routine_rest_unit),
            size = KkugiTextFieldSize.Medium,
            errorMessage = if (uiState.error(DraftField.REST, exerciseIndex)) stringResource(R.string.routine_rest_error) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = editable,
            modifier = Modifier.fillMaxWidth(),
        )
        if (uiState.error(DraftField.TARGETS, exerciseIndex)) ErrorText(stringResource(R.string.routine_targets_error))
        exercise.targets.forEachIndexed { setIndex, target ->
            SetRow(
                exerciseIndex = exerciseIndex,
                setIndex = setIndex,
                recordType = exercise.recordType,
                weightType = exercise.weightType,
                target = target,
                uiState = uiState,
                editable = editable,
                onTargetChanged = onTargetChanged,
                onCopySet = onCopySet,
                onRemoveSet = onRemoveSet,
            )
        }
        KkugiButton(
            text = stringResource(R.string.routine_set_add),
            onClick = { onAddSet(exerciseIndex) },
            size = KkugiButtonSize.Small,
            variant = KkugiButtonVariant.NeutralWeak,
            enabled = editable,
        )
    }
}

@Composable
private fun SetRow(
    exerciseIndex: Int,
    setIndex: Int,
    recordType: RecordType,
    weightType: WeightType,
    target: SetTargetDraft,
    uiState: RoutineEditorUiState,
    editable: Boolean,
    onTargetChanged: (Int, Int, DraftField, String) -> Unit,
    onCopySet: (Int, Int) -> Unit,
    onRemoveSet: (Int, Int) -> Unit,
) {
    val spacing = KkugiTheme.spacing
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.x2)) {
        Text(text = stringResource(R.string.routine_set_label, setIndex + 1), style = KkugiTheme.typography.t5)
        if (recordType == RecordType.WEIGHT_REPS) {
            TargetField(
                value = target.weightKg,
                // 보존된 중량 의미를 라벨로 구분한다. 맨몸 추가 중량과 보조 중량은 일반 중량과 뜻이 다르다(D25·D26, 리뷰 C)
                unit =
                    stringResource(
                        when (weightType) {
                            WeightType.ADDITIONAL -> R.string.routine_weight_unit_additional
                            WeightType.ASSISTANCE -> R.string.routine_weight_unit_assistance
                            WeightType.EXTERNAL, WeightType.NONE -> R.string.routine_weight_unit
                        },
                    ),
                error =
                    if (uiState.error(
                            DraftField.WEIGHT,
                            exerciseIndex,
                            setIndex,
                        )
                    ) {
                        stringResource(R.string.routine_weight_error)
                    } else {
                        null
                    },
                keyboardType = KeyboardType.Decimal,
                enabled = editable,
                onValueChange = { onTargetChanged(exerciseIndex, setIndex, DraftField.WEIGHT, it) },
                modifier = Modifier.weight(1f),
            )
        }
        if (recordType != RecordType.DURATION) {
            TargetField(
                value = target.reps,
                unit = stringResource(R.string.routine_reps_unit),
                error = if (uiState.error(DraftField.REPS, exerciseIndex, setIndex)) stringResource(R.string.routine_reps_error) else null,
                keyboardType = KeyboardType.Number,
                enabled = editable,
                onValueChange = { onTargetChanged(exerciseIndex, setIndex, DraftField.REPS, it) },
                modifier = Modifier.weight(1f),
            )
        } else {
            TargetField(
                value = target.durationSeconds,
                unit = stringResource(R.string.routine_duration_unit),
                error =
                    if (uiState.error(
                            DraftField.DURATION,
                            exerciseIndex,
                            setIndex,
                        )
                    ) {
                        stringResource(R.string.routine_duration_error)
                    } else {
                        null
                    },
                keyboardType = KeyboardType.Number,
                enabled = editable,
                onValueChange = { onTargetChanged(exerciseIndex, setIndex, DraftField.DURATION, it) },
                modifier = Modifier.weight(1f),
            )
        }
        KkugiButton(
            text = stringResource(R.string.routine_set_copy),
            onClick = { onCopySet(exerciseIndex, setIndex) },
            size = KkugiButtonSize.XSmall,
            variant = KkugiButtonVariant.NeutralOutline,
            enabled = editable,
        )
        KkugiIconButton(
            icon = KkugiIcons.minus,
            contentDescription = stringResource(R.string.routine_set_remove),
            onClick = { onRemoveSet(exerciseIndex, setIndex) },
            size = KkugiButtonSize.Small,
            enabled = editable,
        )
    }
}

@Composable
private fun TargetField(
    value: String,
    unit: String,
    error: String?,
    keyboardType: KeyboardType,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    KkugiTextField(
        value = value,
        onValueChange = onValueChange,
        unit = unit,
        size = KkugiTextFieldSize.Medium,
        errorMessage = error,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        enabled = enabled,
        modifier = modifier,
    )
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text = text,
        style = KkugiTheme.typography.t5,
        color = KkugiTheme.colors.fgCritical,
        modifier = Modifier.padding(horizontal = KkugiTheme.spacing.globalGutter),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = KkugiTheme.typography.t5,
        color = KkugiTheme.colors.fgNeutralMuted,
        modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
    )
}

private fun RoutineEditorNotice.message(): Int =
    when (this) {
        RoutineEditorNotice.CONNECTION -> R.string.routine_notice_connection
        RoutineEditorNotice.REJECTED -> R.string.routine_notice_rejected
        RoutineEditorNotice.EXERCISE_UNAVAILABLE -> R.string.routine_notice_exercise_unavailable
        RoutineEditorNotice.EXERCISE_MISSING -> R.string.routine_notice_exercise_missing
        RoutineEditorNotice.LOAD_FAILED -> R.string.routine_notice_load_failed
        RoutineEditorNotice.SAVE_FAILED -> R.string.routine_notice_save_failed
        RoutineEditorNotice.RECENT_NONE -> R.string.routine_notice_recent_none
        RoutineEditorNotice.RECENT_FAILED -> R.string.routine_notice_recent_failed
        RoutineEditorNotice.RECENT_PHONE_ONLY -> R.string.routine_notice_recent_phone_only
    }

@Composable
private fun bodyPartLabel(bodyPart: BodyPart): String =
    stringResource(
        when (bodyPart) {
            BodyPart.LOWER_BODY -> R.string.exercise_body_lower
            BodyPart.BACK -> R.string.exercise_body_back
            BodyPart.CHEST -> R.string.exercise_body_chest
            BodyPart.SHOULDER -> R.string.exercise_body_shoulder
            BodyPart.ARM -> R.string.exercise_body_arm
            BodyPart.CORE -> R.string.exercise_body_core
            BodyPart.CARDIO -> R.string.exercise_body_cardio
        },
    )

@Composable
private fun equipmentLabel(equipment: Equipment): String =
    stringResource(
        when (equipment) {
            Equipment.BARBELL -> R.string.exercise_equipment_barbell
            Equipment.DUMBBELL -> R.string.exercise_equipment_dumbbell
            Equipment.CABLE -> R.string.exercise_equipment_cable
            Equipment.MACHINE -> R.string.exercise_equipment_machine
            Equipment.SMITH_MACHINE -> R.string.exercise_equipment_smith
            Equipment.PLATE -> R.string.exercise_equipment_plate
            Equipment.BODYWEIGHT -> R.string.exercise_equipment_bodyweight
        },
    )

@Preview(showBackground = true)
@Composable
private fun RoutineEditorPreview() {
    val bench = Exercise(42, "바벨 벤치프레스", "Bench Press", BodyPart.CHEST, Equipment.BARBELL, RecordType.WEIGHT_REPS, WeightType.EXTERNAL)
    KkugiTheme {
        RoutineEditorScreen(
            uiState =
                RoutineEditorUiState(
                    isNew = false,
                    routineId = 5,
                    isLoading = false,
                    catalog = mapOf(42L to bench),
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
                                    RoutineExerciseDraft(
                                        52,
                                        999,
                                        RecordType.DURATION,
                                        WeightType.NONE,
                                        "60",
                                        listOf(SetTargetDraft(durationSeconds = "45")),
                                    ),
                                ),
                        ),
                    notice = RoutineEditorNotice.CONNECTION,
                ),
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
            onStartRoutine = {},
        )
    }
}
