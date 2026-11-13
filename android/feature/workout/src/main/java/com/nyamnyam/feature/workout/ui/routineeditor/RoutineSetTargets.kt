package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GSheetGrip
import com.nyamnyam.designsystem.g.GSwipeRow
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GWheelPicker
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import kotlinx.coroutines.launch

/** W21 세트 목표 시트가 부르는 동작 묶음. [onClose]는 완료·덮개·뒤로 가기·아래로 끌기가 모두 부르며 초안은 그대로 둔다 */
internal class SetTargetActions(
    val onClose: () -> Unit,
    val onRestChanged: (Int, String) -> Unit,
    val onTargetChanged: (Int, Int, DraftField, String) -> Unit,
    val onAddSet: (Int) -> Unit,
    val onCopySet: (Int, Int) -> Unit,
    val onRemoveSet: (Int, Int) -> Unit,
    val onRemoveExercise: (Int) -> Unit,
)

/** 시트 높이: 화면의 80% */
internal const val SET_SHEET_HEIGHT_FRACTION = 0.8f

private const val SHEET_ANIMATION_MS = 350
private const val DISMISS_DRAG_FRACTION = 0.3f

/** [GSheet]과 같은 cubic-bezier(.2,.8,.2,1). 디자인 시스템의 값은 internal이라 같은 숫자를 둔다 */
private val SheetEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** 닫히는 동안에도 마지막으로 연 종목을 그리려고 붙잡아 둔다. 상태가 아니라 그리기용 기억이다 */
private class OpenedSnapshot {
    var index: Int = -1
    var exercise: RoutineExerciseDraft? = null
    var catalogExercise: Exercise? = null
}

/**
 * W21-1·2·3을 루틴 편집 위에 덮는 바텀시트. 높이는 화면의 80%이고 위 모서리·덮개·손잡이·열고 닫는 전환은 [GSheet]과 같다.
 * [GSheet]은 높이를 정할 수 없어(내용 높이만큼) 이 화면에서 같은 모양으로 그린다. 시트는 편집 화면과 같은 회색 바탕이라 흰 카드가 구분된다.
 * 덮개를 누르거나 손잡이 줄을 아래로 끌면 [SetTargetActions.onClose]를 부른다. 뒤로 가기는 Route가 같은 동작으로 묶는다.
 * 자판이 올라오면 시트 안쪽만 그만큼 줄어 "종목 빼기"·"완료"가 자판 위에 남고, 고르는 칸은 스크롤로 보인다.
 *
 * @param openedIndex 연 종목 순번. null이면 닫는다(닫히는 동안 마지막 종목을 그린다)
 * @param sheetHeight 시트 높이. 자판과 상관없는 화면 높이의 80%를 넘긴다
 */
@Composable
internal fun ExerciseSetTargetsSheet(
    openedIndex: Int?,
    uiState: RoutineEditorUiState,
    editable: Boolean,
    sheetHeight: Dp,
    actions: SetTargetActions,
    modifier: Modifier = Modifier,
) {
    val snapshot = remember { OpenedSnapshot() }
    if (openedIndex != null) {
        snapshot.index = openedIndex
        snapshot.exercise = uiState.draft.exercises[openedIndex]
        snapshot.catalogExercise = uiState.catalog[uiState.draft.exercises[openedIndex].exerciseId]
    }
    val visible = openedIndex != null
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val density = LocalDensity.current
    val heightPx = with(density) { sheetHeight.toPx() }
    // 열 때만 끌린 거리를 되돌린다. 닫을 때 되돌리면 끌어 내린 시트가 위로 튀었다가 내려간다
    LaunchedEffect(openedIndex) { if (openedIndex != null) drag.snapTo(0f) }
    val sheetState = remember { MutableTransitionState(false) }
    sheetState.targetState = visible
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(SHEET_ANIMATION_MS, easing = SheetEasing)),
            exit = fadeOut(tween(SHEET_ANIMATION_MS, easing = SheetEasing)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(GTheme.colors.scrim)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = stringResource(R.string.w_routine_sheet_close),
                        onClick = actions.onClose,
                    ),
            )
        }
        AnimatedVisibility(
            visibleState = sheetState,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(SHEET_ANIMATION_MS, easing = SheetEasing)) { it },
            exit = slideOutVertically(tween(SHEET_ANIMATION_MS, easing = SheetEasing)) { it },
        ) {
            val exercise = snapshot.exercise ?: return@AnimatedVisibility
            val shape = RoundedCornerShape(topStart = GTheme.radius.sheet, topEnd = GTheme.radius.sheet)
            val dragState = rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } }
            ExerciseSetTargets(
                exerciseIndex = snapshot.index,
                exercise = exercise,
                catalogExercise = snapshot.catalogExercise,
                uiState = uiState,
                editable = editable,
                actions = actions,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(sheetHeight)
                        .graphicsLayer { translationY = drag.value }
                        .clip(shape)
                        .background(GTheme.colors.background),
                headerModifier =
                    Modifier.draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = {
                            if (drag.value > heightPx * DISMISS_DRAG_FRACTION) {
                                actions.onClose()
                            } else {
                                drag.animateTo(0f, tween(SHEET_ANIMATION_MS, easing = SheetEasing))
                            }
                        },
                    ),
            )
        }
        if (!visible && sheetState.currentState) {
            // 닫히는 동안에는 시트와 바깥이 입력을 받지 않게 막는다. 막지 않으면 두 번 누른 "완료"가 편집 화면의 뒤로 가기가 되고
            // 두 번 누른 "종목 빼기"가 다음 종목까지 뺀다
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                },
            )
        }
    }
}

/**
 * W21-1·2·3 종목 세트 목표. 손잡이와 종목 이름, 기록 방식 칩과 장비·부위, 이 종목만의 "세트 사이 휴식"(D53), 세트 표,
 * "+ 세트 추가", 아래 "종목 빼기"·"완료". 칸은 기록 방식에 맞는 것만 보인다(D24): 무게·횟수, 횟수만, 시간(분:초).
 * 오른쪽 복사 단추는 그 세트를 바로 아래에 복사한다(D15). 세트를 지우는 입구는 시안이 정하지 않아 줄을 왼쪽으로 밀어 지운다
 * (보조기술은 작업 메뉴). 제공 중단 종목도 고칠 수 있다(D33).
 */
@Composable
private fun ExerciseSetTargets(
    exerciseIndex: Int,
    exercise: RoutineExerciseDraft,
    catalogExercise: Exercise?,
    uiState: RoutineEditorUiState,
    editable: Boolean,
    actions: SetTargetActions,
    modifier: Modifier,
    headerModifier: Modifier,
) {
    val colors = GTheme.colors
    var restSheet by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Column(
            headerModifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GSheetGrip(Modifier.align(Alignment.CenterHorizontally))
            GText(
                catalogExercise?.nameKo ?: stringResource(R.string.routine_exercise_discontinued),
                Modifier.semantics { heading() },
                style = GTheme.typography.section.copy(fontSize = 17.sp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                KindChip(recordKindLabel(exercise.recordType))
                GText(
                    catalogExercise?.let {
                        stringResource(R.string.w_routine_join, equipmentText(it.equipment), bodyPartText(it.bodyPart))
                    }
                        ?: stringResource(R.string.routine_exercise_discontinued_detail),
                    style = t4Style(),
                    color = colors.muted,
                )
            }
        }
        // 자판이 올라오면 이 영역만 줄어든다. 단추 줄은 스크롤 영역 아래에 따로 두어 고르는 칸을 가리지 않는다
        Column(Modifier.weight(1f).fillMaxWidth().imePadding()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LvCard {
                    LvValueRow(
                        label = stringResource(R.string.routine_exercise_rest_label),
                        value = restText(exercise.restSeconds),
                        onClick = { restSheet = true },
                        enabled = editable,
                    )
                }
                if (uiState.error(DraftField.REST, exerciseIndex)) ErrorLine(stringResource(R.string.routine_rest_error))
                SecHeading(
                    number = stringResource(R.string.w_routine_section_sets),
                    title = stringResource(R.string.routine_section_count, exercise.targets.size),
                )
                SetTable(exerciseIndex, exercise, uiState, editable, actions)
                if (uiState.error(DraftField.TARGETS, exerciseIndex)) ErrorLine(stringResource(R.string.routine_targets_error))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = editable, role = Role.Button) { actions.onAddSet(exerciseIndex) }
                        .height(34.dp)
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (editable) colors.primaryInk else colors.disabled
                    GIcon("plus", null, tint = tint, size = 14.dp)
                    GText(
                        stringResource(R.string.routine_set_add),
                        style = GTheme.typography.chip.copy(fontWeight = FontWeight.SemiBold),
                        color = tint,
                    )
                }
            }
            GFootBar {
                GButton(
                    text = stringResource(R.string.w_routine_remove_exercise),
                    onClick = { actions.onRemoveExercise(exerciseIndex) },
                    modifier = Modifier.flex(1f),
                    enabled = editable,
                    tone = GButtonTone.Neutral,
                    contentColor = colors.danger,
                )
                GButton(text = stringResource(R.string.routine_exercise_done), onClick = actions.onClose, modifier = Modifier.flex(1.4f))
            }
        }
    }
    if (restSheet) {
        RestSheet(
            current = exercise.restSeconds,
            onApply = { actions.onRestChanged(exerciseIndex, it) },
            onDismiss = { restSheet = false },
        )
    }
}

/** 세트 표. 머리(세트·무게·횟수)와 세트 줄. 칸마다 오류가 있으면 빨간 테두리를 두고 표 아래에 이유를 적는다 */
@Composable
private fun SetTable(
    exerciseIndex: Int,
    exercise: RoutineExerciseDraft,
    uiState: RoutineEditorUiState,
    editable: Boolean,
    actions: SetTargetActions,
) {
    val colors = GTheme.colors
    GCard(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalSpacing = 0.dp,
    ) {
        Row(Modifier.height(26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GText(stringResource(R.string.w_routine_col_set), Modifier.width(24.dp), style = t4Style(), color = colors.muted)
            when (exercise.recordType) {
                RecordType.WEIGHT_REPS -> {
                    FixedText(stringResource(weightHeader(exercise.weightType)), 72.dp)
                    Spacer(Modifier.width(16.dp))
                    FixedText(stringResource(R.string.w_routine_col_reps), 58.dp)
                }
                RecordType.REPS -> FixedText(stringResource(R.string.w_routine_col_reps), 72.dp)
                RecordType.DURATION -> FixedText(stringResource(R.string.w_routine_col_duration), 72.dp)
            }
        }
        exercise.targets.forEachIndexed { setIndex, target ->
            key(exerciseIndex, setIndex, exercise.targets.size) {
                GSwipeRow(
                    onDelete = { actions.onRemoveSet(exerciseIndex, setIndex) },
                    deleteLabel = stringResource(R.string.routine_set_remove_description, setIndex + 1),
                    containerColor = colors.surface,
                ) {
                    SetRow(exerciseIndex, setIndex, exercise, target, uiState, editable, actions)
                }
            }
        }
    }
    val messages = setErrors(exerciseIndex, exercise, uiState)
    if (messages.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { messages.forEach { ErrorLine(it) } }
    }
}

@Composable
private fun setErrors(
    exerciseIndex: Int,
    exercise: RoutineExerciseDraft,
    uiState: RoutineEditorUiState,
): List<String> =
    exercise.targets.indices
        .flatMap { setIndex ->
            listOfNotNull(
                if (uiState.error(DraftField.WEIGHT, exerciseIndex, setIndex)) R.string.routine_weight_error else null,
                if (uiState.error(DraftField.REPS, exerciseIndex, setIndex)) R.string.routine_reps_error else null,
                if (uiState.error(DraftField.DURATION, exerciseIndex, setIndex)) R.string.routine_duration_error else null,
            ).map { setIndex to it }
        }.map { (setIndex, message) -> stringResource(R.string.w_routine_set_error, setIndex + 1, stringResource(message)) }

@Composable
private fun SetRow(
    exerciseIndex: Int,
    setIndex: Int,
    exercise: RoutineExerciseDraft,
    target: SetTargetDraft,
    uiState: RoutineEditorUiState,
    editable: Boolean,
    actions: SetTargetActions,
) {
    val colors = GTheme.colors
    val line = colors.line
    val setNo = setIndex + 1
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .drawBehind { if (setIndex > 0) drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            setNo.toString(),
            Modifier.width(24.dp),
            style =
                GTheme.typography.body
                    .copy(fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    .gNum(),
            color = colors.muted,
        )
        val change = { field: DraftField -> { value: String -> actions.onTargetChanged(exerciseIndex, setIndex, field, value) } }
        when (exercise.recordType) {
            RecordType.WEIGHT_REPS -> {
                TargetBox(
                    value = target.weightKg,
                    unit = stringResource(R.string.routine_weight_unit),
                    width = 72.dp,
                    keyboardType = KeyboardType.Decimal,
                    enabled = editable,
                    isError = uiState.error(DraftField.WEIGHT, exerciseIndex, setIndex),
                    description =
                        stringResource(
                            R.string.w_routine_weight_description,
                            setNo,
                            stringResource(weightHeader(exercise.weightType)),
                        ),
                    onValueChange = change(DraftField.WEIGHT),
                )
                GText(
                    "×",
                    Modifier.width(16.dp),
                    style = t4Style().copy(fontSize = 13.sp),
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                )
                TargetBox(
                    value = target.reps,
                    unit = stringResource(R.string.routine_reps_unit),
                    width = 58.dp,
                    keyboardType = KeyboardType.Number,
                    enabled = editable,
                    isError = uiState.error(DraftField.REPS, exerciseIndex, setIndex),
                    description = stringResource(R.string.w_routine_reps_description, setNo),
                    onValueChange = change(DraftField.REPS),
                )
            }
            RecordType.REPS ->
                TargetBox(
                    value = target.reps,
                    unit = stringResource(R.string.routine_reps_unit),
                    width = 72.dp,
                    keyboardType = KeyboardType.Number,
                    enabled = editable,
                    isError = uiState.error(DraftField.REPS, exerciseIndex, setIndex),
                    description = stringResource(R.string.w_routine_reps_description, setNo),
                    onValueChange = change(DraftField.REPS),
                )
            RecordType.DURATION ->
                DurationBox(
                    seconds = target.durationSeconds,
                    enabled = editable,
                    isError = uiState.error(DraftField.DURATION, exerciseIndex, setIndex),
                    description = stringResource(R.string.w_routine_duration_description, setNo),
                    onSecondsChange = change(DraftField.DURATION),
                )
        }
        Spacer(Modifier.weight(1f))
        SquareIconButton(
            icon = CopyIcon,
            contentDescription = stringResource(R.string.routine_set_copy_description, setNo),
            onClick = { actions.onCopySet(exerciseIndex, setIndex) },
            background = colors.primarySoft,
            tint = colors.primaryInk,
            enabled = editable,
        )
    }
}

/** `tbox`: 높이 34, 모서리 10, 흰 바탕, 안쪽 1.5 테두리(초점 파랑, 오류 빨강). 값은 15px 700, 단위는 흐린 11.5px */
@Composable
private fun TargetBox(
    value: String,
    unit: String,
    width: Dp,
    keyboardType: KeyboardType,
    enabled: Boolean,
    isError: Boolean,
    description: String,
    onValueChange: (String) -> Unit,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    placeholder: String? = null,
) {
    val colors = GTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ring =
        when {
            isError -> colors.danger
            focused -> colors.primary
            else -> colors.line
        }
    val shape = RoundedCornerShape(10.dp)
    val style =
        GTheme.typography.input
            .copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = colors.text)
            .gNum()
    // 값과 단위를 함께 가운데 두려고 입력칸 폭을 보이는 글자 폭에 맞춘다
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val shown = visualTransformation.filter(AnnotatedString(value.ifEmpty { placeholder.orEmpty() })).text
    val textWidth =
        with(density) {
            measurer
                .measure(shown, style)
                .size.width
                .toDp()
        } + 2.dp
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.width(width).height(34.dp).semantics { contentDescription = description },
        enabled = enabled,
        singleLine = true,
        textStyle = style,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next),
        visualTransformation = visualTransformation,
        interactionSource = interaction,
        cursorBrush = SolidColor(colors.primaryInk),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(colors.surface)
                    .border(1.5.dp, ring, shape)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(textWidth), contentAlignment = Alignment.Center) {
                    if (value.isEmpty() && placeholder != null) GText(placeholder, style = style, color = colors.disabled)
                    inner()
                }
                if (unit.isNotEmpty()) GText(unit, Modifier.padding(start = 2.dp), style = t4Style(), color = colors.muted)
            }
        },
    )
}

/**
 * 시간 칸. 숫자 자판으로 적은 숫자를 뒤에서부터 초 두 자리, 앞을 분으로 읽어 "0:45"처럼 보인다(W21-3 "분:초로 적어요").
 * 초안에는 초로 넘긴다
 */
@Composable
private fun DurationBox(
    seconds: String,
    enabled: Boolean,
    isError: Boolean,
    description: String,
    onSecondsChange: (String) -> Unit,
) {
    var digits by remember { mutableStateOf(secondsToDigits(seconds)) }
    LaunchedEffect(seconds) {
        if (digitsToSeconds(digits) != seconds.trim()) digits = secondsToDigits(seconds)
    }
    TargetBox(
        value = digits,
        unit = "",
        width = 72.dp,
        keyboardType = KeyboardType.Number,
        enabled = enabled,
        isError = isError,
        description = description,
        onValueChange = { typed ->
            val next = typed.filter { it.isDigit() }.trimStart('0').take(MAX_DURATION_DIGITS)
            digits = next
            onSecondsChange(digitsToSeconds(next))
        },
        visualTransformation = ClockTransformation,
        placeholder = "0:00",
    )
}

private const val MAX_DURATION_DIGITS = 6

/** 숫자 자리를 "분:초"로 보이게 한다. 커서는 같은 숫자 뒤에 놓인다 */
private object ClockTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val shown = digitsToClock(digits)
        val n = digits.length
        val prefix = shown.length - n
        val mapping =
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    when {
                        n == 0 -> 0
                        n <= 2 -> offset + prefix
                        offset <= n - 2 -> offset
                        else -> offset + 1
                    }

                override fun transformedToOriginal(offset: Int): Int =
                    when {
                        n == 0 -> 0
                        n <= 2 -> (offset - prefix).coerceIn(0, n)
                        offset <= n - 2 -> offset
                        else -> (offset - 1).coerceIn(0, n)
                    }
            }
        return TransformedText(AnnotatedString(shown), mapping)
    }
}

/** 휴식 고르기. 15초 간격 휠이고 지금 값이 간격 밖이면 그 값도 넣는다. 이 종목에만 적용된다(D53) */
@Composable
private fun RestSheet(
    current: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val currentSeconds = current.trim().toIntOrNull() ?: RoutineExerciseDraft.DEFAULT_REST_SECONDS
    val options = remember(currentSeconds) { (REST_OPTIONS + currentSeconds).distinct().sorted() }
    var index by remember(options) { mutableIntStateOf(options.indexOf(currentSeconds)) }
    val labels = options.map { durationText(it) }
    GSheet(onDismiss = onDismiss, title = stringResource(R.string.routine_exercise_rest_label)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GWheelPicker(
                values = labels,
                selectedIndex = index,
                onSelectedIndexChange = { index = it },
                contentDescription = stringResource(R.string.routine_exercise_rest_label),
                modifier = Modifier.width(180.dp),
                viewportHeight = 138.dp,
            )
        }
        GButton(
            text = stringResource(R.string.w_routine_rest_apply),
            onClick = {
                onApply(options[index].toString())
                dismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val REST_STEP = 15
private const val REST_MAX_OPTION = 600
private val REST_OPTIONS = (0..REST_MAX_OPTION step REST_STEP).toList()

private fun weightHeader(weightType: WeightType): Int =
    when (weightType) {
        WeightType.ADDITIONAL -> R.string.w_routine_col_weight_additional
        WeightType.ASSISTANCE -> R.string.w_routine_col_weight_assistance
        WeightType.EXTERNAL, WeightType.NONE -> R.string.w_routine_col_weight
    }

@Composable
internal fun ErrorLine(text: String) {
    GText(text, style = t4Style().copy(fontSize = 12.sp), color = GTheme.colors.danger)
}

@Composable
internal fun bodyPartText(bodyPart: BodyPart): String =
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
