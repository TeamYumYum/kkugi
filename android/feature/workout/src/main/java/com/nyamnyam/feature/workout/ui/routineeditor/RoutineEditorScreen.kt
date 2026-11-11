package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonSize
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GNumberedHeading
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.estimatedMinutes

/**
 * W3 루틴 편집(시안 G, S15P31E101-645). 상태와 콜백만 받는다(규칙 screen-no-viewmodel-param).
 * 목록은 이름, 행 카드(운동 일정·최근 기록 불러오기·예상 시간), 번호 붙은 종목 목록, "종목 추가"로 구성한다.
 * 반복 요일과 루틴 단위 휴식은 저장할 칸이 없어 숨긴다(S15P31E101-646). 종목을 누르면 [RoutineEditorUiState.openedExerciseIndex]의
 * 종목 상세가 열리고, 상세에서 휴식과 세트 목표를 고친다. 세트 칸은 기록 방식에 맞는 것만 보인다(D24). 제공 중단 종목도 고칠 수 있다(D33).
 *
 * @param onBack 상세가 열려 있으면 상세를 닫는다. Route가 열린 상태를 보고 정한다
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
    onOpenSchedule: () -> Unit = {},
    onLoadRecent: () -> Unit = {},
    onOpenExercise: (Int) -> Unit = {},
) {
    val busy = uiState.isSaving || uiState.isDeleting || uiState.isLoadingRecent
    val editable = !uiState.isLoading && !uiState.loadFailed && !busy
    val opened = uiState.openedExerciseIndex?.takeIf { it in uiState.draft.exercises.indices && !uiState.isLoading && !uiState.loadFailed }
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        if (opened != null) {
            ExerciseDetail(
                exerciseIndex = opened,
                exercise = uiState.draft.exercises[opened],
                catalogExercise = uiState.catalog[uiState.draft.exercises[opened].exerciseId],
                uiState = uiState,
                editable = editable,
                onClose = onBack,
                onRestChanged = onRestChanged,
                onTargetChanged = onTargetChanged,
                onAddSet = onAddSet,
                onCopySet = onCopySet,
                onRemoveSet = onRemoveSet,
                onRemoveExercise = onRemoveExercise,
            )
        } else {
            RoutineOverview(
                uiState = uiState,
                editable = editable,
                onBack = onBack,
                onNameChanged = onNameChanged,
                onAddExercise = onAddExercise,
                onSave = onSave,
                onDeleteRequested = onDeleteRequested,
                onRetryLoad = onRetryLoad,
                onStartRoutine = onStartRoutine,
                onOpenSchedule = onOpenSchedule,
                onLoadRecent = onLoadRecent,
                onOpenExercise = onOpenExercise,
            )
        }
    }
    if (uiState.showDeleteDialog) {
        GConfirmDialog(
            title = stringResource(R.string.routine_delete_title),
            message = stringResource(R.string.routine_delete_description),
            confirmLabel = stringResource(R.string.routine_delete),
            onConfirm = onDeleteConfirmed,
            dismissLabel = stringResource(R.string.routine_delete_cancel),
            onDismiss = onDeleteDismissed,
        )
    }
}

@Composable
private fun ColumnScope.RoutineOverview(
    uiState: RoutineEditorUiState,
    editable: Boolean,
    onBack: () -> Unit,
    onNameChanged: (String) -> Unit,
    onAddExercise: () -> Unit,
    onSave: () -> Unit,
    onDeleteRequested: () -> Unit,
    onRetryLoad: () -> Unit,
    onStartRoutine: ((Long) -> Unit)?,
    onOpenSchedule: () -> Unit,
    onLoadRecent: () -> Unit,
    onOpenExercise: (Int) -> Unit,
) {
    val spacing = GTheme.spacing
    val exercises = uiState.draft.exercises
    GAppBar(
        title = stringResource(if (uiState.isNew) R.string.routine_editor_title_new else R.string.routine_editor_title_edit),
        onBack = onBack,
        action = {
            if (!uiState.loadFailed) TextAction(stringResource(R.string.routine_save), editable, onSave)
        },
    )
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.gap),
        contentPadding = PaddingValues(top = spacing.small, bottom = spacing.gutter),
    ) {
        notice(uiState)
        if (uiState.isLoading) {
            item(key = "loading") { Hint(stringResource(R.string.routine_loading)) }
            return@LazyColumn
        }
        if (uiState.loadFailed) {
            // 기존 루틴을 읽지 못했다. 빈 초안으로 전체 교체하지 않도록 편집·저장 대신 재시도만 둔다(리뷰 D)
            item(key = "retry") {
                GButton(
                    text = stringResource(R.string.routine_retry_load),
                    onClick = onRetryLoad,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
                    tone = GButtonTone.Outline,
                )
            }
            return@LazyColumn
        }
        item(key = "name") {
            GTextField(
                value = uiState.draft.name,
                onValueChange = onNameChanged,
                label = stringResource(R.string.routine_name_label),
                placeholder = stringResource(R.string.routine_name_placeholder),
                labelVisible = false,
                isError = uiState.error(DraftField.NAME),
                supportingText = if (uiState.error(DraftField.NAME)) stringResource(R.string.routine_name_error) else null,
                enabled = editable,
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
            )
        }
        item(key = "rows") {
            LvCard {
                // 반복 요일과 루틴 단위 휴식 행은 저장할 칸이 없어 숨긴다(S15P31E101-646). 날짜별 일정은 운동 일정에서 고른다
                LvRow(stringResource(R.string.schedule_open), divided = false, onClick = onOpenSchedule)
                // 최근 기록으로 초안만 채운다. 저장은 저장 버튼으로 한다(D51, S15P31E101-491)
                LvRow(stringResource(R.string.routine_load_recent), divided = true, onClick = onLoadRecent, enabled = editable)
                val minutes = uiState.draft.estimatedMinutes()
                LvRow(
                    stringResource(R.string.routine_estimate_label),
                    divided = true,
                    value =
                        when {
                            minutes > 0 -> stringResource(R.string.routine_estimate_value, minutes)
                            // 종목은 있는데 세트를 모두 지웠으면 세트를 더하라고 안내한다(리뷰 F6)
                            exercises.isNotEmpty() -> stringResource(R.string.routine_estimate_no_sets)
                            else -> stringResource(R.string.routine_estimate_none)
                        },
                )
            }
        }
        item(key = "heading") {
            GNumberedHeading(
                number = stringResource(R.string.routine_section_exercises),
                title = stringResource(R.string.routine_section_count, exercises.size),
                trailing = stringResource(R.string.routine_section_sets, exercises.sumOf { it.targets.size }),
                modifier = Modifier.padding(horizontal = spacing.gutter),
            )
        }
        if (exercises.isNotEmpty()) {
            item(key = "exercises") {
                LvCard {
                    exercises.forEachIndexed { index, exercise ->
                        ExerciseRow(
                            index = index,
                            exercise = exercise,
                            catalogExercise = uiState.catalog[exercise.exerciseId],
                            hasError = uiState.errors.any { it.exerciseIndex == index },
                            enabled = !uiState.isLoading,
                            onClick = { onOpenExercise(index) },
                        )
                    }
                }
            }
        }
        if (uiState.error(DraftField.EXERCISES)) {
            item(key = "exercisesError") { ErrorText(stringResource(R.string.routine_exercises_error)) }
        }
        if (!uiState.isNew) {
            item(key = "delete") {
                GText(
                    stringResource(R.string.routine_delete_action),
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.gutter)
                        .clickable(enabled = editable, role = Role.Button, onClick = onDeleteRequested)
                        .heightIn(min = spacing.touchTarget)
                        .padding(vertical = spacing.gap),
                    style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                    color = if (editable) GTheme.colors.danger else GTheme.colors.muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
    if (!uiState.loadFailed && !uiState.isLoading) {
        GFootBar {
            GButton(
                text = stringResource(R.string.routine_add_exercise),
                onClick = onAddExercise,
                enabled = editable,
                tone = GButtonTone.Neutral,
                leadingIcon = { GIcon("plus", null, size = 18.dp) },
            )
            val routineId = uiState.routineId
            if (onStartRoutine != null && routineId != null) {
                GButton(
                    text = stringResource(R.string.routine_start),
                    onClick = { onStartRoutine(routineId) },
                    enabled = editable,
                    tone = GButtonTone.Dark,
                )
            }
        }
    }
}

/** `.lv` 종목 줄: 번호(11px 800 진한 파랑), 이름(600)과 요약(11.5px 흐림), 오른쪽 꺾쇠. 누르면 종목 상세를 연다 */
@Composable
private fun ExerciseRow(
    index: Int,
    exercise: RoutineExerciseDraft,
    catalogExercise: Exercise?,
    hasError: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val name = catalogExercise?.nameKo ?: stringResource(R.string.routine_exercise_discontinued)
    LvLine(
        divided = index > 0,
        onClick = onClick,
        enabled = enabled,
        onClickLabel = stringResource(R.string.routine_open_exercise, name),
    ) {
        GText(
            stringResource(R.string.routine_exercise_number, index + 1),
            Modifier.width(18.dp),
            style = GTheme.typography.caption.copy(fontWeight = FontWeight.ExtraBold),
            color = colors.primaryInk,
        )
        Column(Modifier.weight(1f)) {
            GText(
                name,
                style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                color = if (catalogExercise == null) colors.muted else colors.text,
            )
            GText(
                if (hasError) stringResource(R.string.routine_summary_error) else exerciseSummary(exercise),
                style = GTheme.typography.lbl,
                color = if (hasError) colors.danger else colors.muted,
            )
        }
        GIcon("chev", null, tint = colors.disabled, size = 13.dp)
    }
}

/** 종목 상세. 휴식, 세트마다 목표 칸과 복사·삭제, 세트 추가, 종목 빼기를 둔다. 아래 "완료"와 뒤로 가기는 목록으로 돌아간다 */
@Composable
private fun ColumnScope.ExerciseDetail(
    exerciseIndex: Int,
    exercise: RoutineExerciseDraft,
    catalogExercise: Exercise?,
    uiState: RoutineEditorUiState,
    editable: Boolean,
    onClose: () -> Unit,
    onRestChanged: (Int, String) -> Unit,
    onTargetChanged: (Int, Int, DraftField, String) -> Unit,
    onAddSet: (Int) -> Unit,
    onCopySet: (Int, Int) -> Unit,
    onRemoveSet: (Int, Int) -> Unit,
    onRemoveExercise: (Int) -> Unit,
) {
    val spacing = GTheme.spacing
    GAppBar(title = catalogExercise?.nameKo ?: stringResource(R.string.routine_exercise_discontinued), onBack = onClose)
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.gap),
        contentPadding = PaddingValues(top = spacing.small, bottom = spacing.gutter),
    ) {
        notice(uiState)
        item(key = "info") {
            Hint(
                catalogExercise?.let {
                    stringResource(R.string.routine_exercise_detail, bodyPartLabel(it.bodyPart), equipmentLabel(it.equipment))
                } ?: stringResource(R.string.routine_exercise_discontinued_detail),
            )
        }
        item(key = "rest") {
            val restError = uiState.error(DraftField.REST, exerciseIndex)
            GTextField(
                value = exercise.restSeconds,
                onValueChange = { onRestChanged(exerciseIndex, it) },
                label = stringResource(R.string.routine_exercise_rest_label),
                suffix = stringResource(R.string.routine_rest_unit),
                isError = restError,
                supportingText = if (restError) stringResource(R.string.routine_rest_error) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = editable,
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
            )
        }
        if (uiState.error(DraftField.TARGETS, exerciseIndex)) {
            item(key = "targetsError") { ErrorText(stringResource(R.string.routine_targets_error)) }
        }
        itemsIndexed(exercise.targets) { setIndex, target ->
            SetCard(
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
        item(key = "addSet") {
            GButton(
                text = stringResource(R.string.routine_set_add),
                onClick = { onAddSet(exerciseIndex) },
                enabled = editable,
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
                tone = GButtonTone.Line,
                leadingIcon = { GIcon("plus", null, size = 16.dp) },
                size = GButtonSize.Small,
            )
        }
        item(key = "remove") {
            GText(
                stringResource(R.string.routine_exercise_remove_action),
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.gutter)
                    .clickable(enabled = editable, role = Role.Button, onClick = { onRemoveExercise(exerciseIndex) })
                    .heightIn(min = spacing.touchTarget)
                    .padding(vertical = spacing.gap),
                style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                color = if (editable) GTheme.colors.danger else GTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
    GFootBar {
        GButton(text = stringResource(R.string.routine_exercise_done), onClick = onClose)
    }
}

@Composable
private fun SetCard(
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
    val spacing = GTheme.spacing
    val setNo = setIndex + 1
    GCard(Modifier.fillMaxWidth().padding(horizontal = spacing.gutter)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GText(
                stringResource(R.string.routine_set_label, setNo),
                Modifier.weight(1f),
                style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
            )
            TextAction(
                stringResource(R.string.routine_set_copy),
                editable,
                { onCopySet(exerciseIndex, setIndex) },
                description = stringResource(R.string.routine_set_copy_description, setNo),
            )
            GIconButton(
                "trash",
                stringResource(R.string.routine_set_remove_description, setNo),
                { onRemoveSet(exerciseIndex, setIndex) },
                Modifier.padding(start = spacing.small),
                tint = GTheme.colors.muted,
                enabled = editable,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.small), verticalAlignment = Alignment.Top) {
            if (recordType == RecordType.WEIGHT_REPS) {
                // 보존된 중량 의미를 단위로 구분한다. 맨몸 추가 중량과 보조 중량은 일반 중량과 뜻이 다르다(D25·D26, 리뷰 C)
                TargetField(
                    value = target.weightKg,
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
                    error =
                        if (uiState.error(
                                DraftField.REPS,
                                exerciseIndex,
                                setIndex,
                            )
                        ) {
                            stringResource(R.string.routine_reps_error)
                        } else {
                            null
                        },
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
                        if (uiState.error(DraftField.DURATION, exerciseIndex, setIndex)) {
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
        }
    }
}

/** 단위를 입력칸 오른쪽에 두고 접근성 이름으로도 쓴다 */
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
    GTextField(
        value = value,
        onValueChange = onValueChange,
        label = unit,
        modifier = modifier,
        suffix = unit,
        isError = error != null,
        supportingText = error,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        enabled = enabled,
        labelVisible = false,
    )
}

/** `.card` 안의 `.lv` 행 묶음. 좌우 14, 행 사이 구분선은 행이 그린다 */
@Composable
private fun LvCard(content: @Composable () -> Unit) {
    GCard(
        Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter),
        contentPadding = PaddingValues(horizontal = 14.dp),
        verticalSpacing = 0.dp,
    ) { content() }
}

/** `.lv`: 이름과 값이 마주 보는 행. [onClick]이 있으면 꺾쇠를 둔다 */
@Composable
private fun LvRow(
    label: String,
    divided: Boolean,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = GTheme.colors
    LvLine(divided = divided, onClick = onClick, enabled = enabled) {
        GText(label, Modifier.weight(1f), color = if (enabled) colors.text else colors.muted)
        if (value != null) GText(value, style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
        if (onClick != null) GIcon("chev", null, tint = colors.disabled, size = 13.dp) else Spacer(Modifier.width(13.dp))
    }
}

@Composable
private fun LvLine(
    divided: Boolean,
    onClick: (() -> Unit)?,
    enabled: Boolean,
    onClickLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val line = GTheme.colors.line
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { if (divided) drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .then(
                if (onClick != null) {
                    Modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                } else {
                    Modifier
                },
            ).heightIn(min = GTheme.spacing.touchTarget)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 앱바 오른쪽과 세트 줄의 글자 단추(진한 파랑 700) */
@Composable
private fun TextAction(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    GText(
        text,
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(horizontal = GTheme.spacing.small, vertical = GTheme.spacing.tiny),
        style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
        color = if (enabled) GTheme.colors.primaryInk else GTheme.colors.muted,
    )
}

private fun LazyListScope.notice(uiState: RoutineEditorUiState) {
    uiState.notice?.let { notice ->
        item(key = "notice") {
            GCallout(
                text = stringResource(notice.message()),
                modifier = Modifier.padding(horizontal = GTheme.spacing.gutter),
            )
        }
    }
}

/** "5세트 · 82.5kg × 8회". 첫 세트의 목표로 요약하고, 값이 비었으면 세트 수만 적는다 */
@Composable
private fun exerciseSummary(exercise: RoutineExerciseDraft): String {
    val sets = stringResource(R.string.routine_summary_sets, exercise.targets.size)
    val first = exercise.targets.firstOrNull() ?: return sets
    val reps = first.reps.takeIf { it.isNotBlank() }
    val detail =
        when (exercise.recordType) {
            RecordType.WEIGHT_REPS -> {
                val weight =
                    first.weightKg.takeIf { it.isNotBlank() }?.let {
                        when (exercise.weightType) {
                            WeightType.ADDITIONAL -> stringResource(R.string.routine_summary_weight_additional, it)
                            WeightType.ASSISTANCE -> stringResource(R.string.routine_summary_weight_assistance, it)
                            WeightType.EXTERNAL -> stringResource(R.string.routine_summary_weight, it)
                            WeightType.NONE -> stringResource(R.string.routine_summary_bodyweight)
                        }
                    }
                when {
                    weight != null && reps != null -> stringResource(R.string.routine_summary_weight_reps, weight, reps)
                    reps != null -> stringResource(R.string.routine_summary_reps, reps)
                    else -> weight
                }
            }
            RecordType.REPS -> reps?.let { stringResource(R.string.routine_summary_reps, it) }
            RecordType.DURATION ->
                first.durationSeconds.takeIf { it.isNotBlank() }?.let { stringResource(R.string.routine_summary_duration, it) }
        }
    return if (detail == null) sets else stringResource(R.string.routine_summary_join, sets, detail)
}

@Composable
private fun ErrorText(text: String) {
    GText(text, Modifier.padding(horizontal = GTheme.spacing.gutter), color = GTheme.colors.danger)
}

@Composable
private fun Hint(text: String) {
    GText(text, Modifier.padding(horizontal = GTheme.spacing.gutter), color = GTheme.colors.muted)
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
