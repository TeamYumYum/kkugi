package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbar
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GConfirmSheet
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GSegmented
import com.nyamnyam.designsystem.g.GSwipeRow
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GToastHost
import com.nyamnyam.designsystem.g.GWheelPicker
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.designsystem.g.rememberGToastState
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.DURATION_RANGE
import com.nyamnyam.feature.workout.data.model.REPS_RANGE
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WEIGHT_MAX
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.validWeight
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

/**
 * 화면의 동작 콜백. 무상태 화면이 ViewModel 대신 받는다(규칙 screen-no-viewmodel-param).
 * 진행 중 변경과 종료·취소는 S15P31E101-99, 휠·밀어 지우기·종목 보기·끝내기 확인은 S15P31E101-642다.
 */
class WorkoutSessionActions(
    val onBack: () -> Unit = {},
    val onInputChanged: (InputField, String) -> Unit = { _, _ -> },
    val onWeightStep: (BigDecimal) -> Unit = {},
    val onCompleteSet: (SessionPosition) -> Unit = {},
    val onSetSelected: (SessionPosition) -> Unit = {},
    val onUncomplete: (SessionPosition) -> Unit = {},
    val onRemoveSet: (SessionPosition) -> Unit = {},
    val onAddSet: (Int) -> Unit = {},
    val onAddExercise: () -> Unit = {},
    val onViewExercise: (Int?) -> Unit = {},
    val onExerciseList: (Boolean) -> Unit = {},
    val onExerciseDoneShown: () -> Unit = {},
    val onRestAdjust: (Boolean) -> Unit = {},
    val onRestSkip: () -> Unit = {},
    val onRetrySave: () -> Unit = {},
    val onRestAlertPermission: () -> Unit = {},
    val onExerciseSheet: (Int?) -> Unit = {},
    val onMoveExercise: (Int, Boolean) -> Unit = { _, _ -> },
    val onSkipExercise: (Int) -> Unit = {},
    val onUnskipExercise: (Int) -> Unit = {},
    val onFinishRequest: () -> Unit = {},
    val onEndConfirm: () -> Unit = {},
    val onEndConfirmDismiss: () -> Unit = {},
    val onEndTimeStep: (Boolean) -> Unit = {},
    val onEndTimeLastSet: () -> Unit = {},
    val onFinishDismiss: () -> Unit = {},
    val onFinishConfirm: () -> Unit = {},
    val onDiscardRequest: () -> Unit = {},
    val onCancelDialogDismiss: () -> Unit = {},
    val onCancelConfirm: () -> Unit = {},
)

/**
 * 상태와 콜백만 받는 무상태 운동 진행 화면. 배치는 시안 G(`docs/ui/꾸기-화면-설계-G.html`)의 W5·W11·W16·W13·W12·W6이다.
 * 종목은 하나씩 보이고, 지금 세트만 카드로 펼쳐 휠로 값을 고른다. 주 행동 "N세트 완료"는 하단 고정 버튼 하나이며 그릴 때의 진행 위치를 넘긴다.
 * 휴식 중에는 휴식 화면(W6)이 세트 화면을 대신한다. 남은 시간과 경과 시간은 [now]로 계산한다.
 */
@Composable
fun WorkoutSessionScreen(
    uiState: WorkoutSessionUiState,
    now: Instant,
    restAlert: RestAlertPermission,
    actions: WorkoutSessionActions,
    modifier: Modifier = Modifier,
) {
    val session = uiState.session
    val toast = rememberGToastState()
    val doneText =
        uiState.exerciseDone?.let { stringResource(R.string.session_exercise_done_toast, it.exerciseName, it.completedSets) }
    val onDoneShown by rememberUpdatedState(actions.onExerciseDoneShown)
    LaunchedEffect(uiState.exerciseDone?.id) {
        if (doneText != null) {
            toast.show(doneText)
            onDoneShown()
        }
    }
    Box(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        val rest = session?.rest
        if (!uiState.isLoading && session != null && rest != null) {
            RestContent(uiState, session, rest, now, restAlert, actions)
        } else {
            SetContent(uiState, now, actions)
        }
        GToastHost(
            toast,
            Modifier.align(Alignment.BottomCenter).padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = 96.dp),
        )
        if (uiState.saveFailed) {
            KkugiSnackbar(
                message = stringResource(R.string.session_save_failed),
                actionLabel = stringResource(R.string.session_retry),
                onAction = actions.onRetrySave,
                modifier = Modifier.align(Alignment.BottomCenter).padding(GTheme.spacing.gutter),
            )
        }
        if (uiState.cancelFailed) {
            KkugiSnackbar(
                message = stringResource(R.string.session_cancel_failed),
                modifier = Modifier.align(Alignment.BottomCenter).padding(GTheme.spacing.gutter),
            )
        }
    }
    if (session != null) SessionSheets(uiState, session, actions)
}

@Composable
private fun SessionSheets(
    uiState: WorkoutSessionUiState,
    session: WorkoutSession,
    actions: WorkoutSessionActions,
) {
    if (uiState.exerciseList) ExerciseListSheet(uiState, session, actions)
    uiState.exerciseSheet?.let { order ->
        ExerciseEditSheet(
            session = session,
            exerciseOrder = order,
            onDismiss = { actions.onExerciseSheet(null) },
            onMove = actions.onMoveExercise,
            onSkip = actions.onSkipExercise,
            onUnskip = actions.onUnskipExercise,
        )
    }
    if (uiState.endConfirm) {
        uiState.endSummary?.let { summary ->
            GConfirmSheet(
                title = stringResource(R.string.session_finish_title),
                message = endSummaryText(summary),
                dismissLabel = stringResource(R.string.session_continue),
                onDismiss = actions.onEndConfirmDismiss,
                confirmLabel = stringResource(R.string.session_end),
                onConfirm = actions.onEndConfirm,
            )
        }
    }
    uiState.finishSheet?.let { sheet ->
        // 저장 중 닫기 요청으로 내려간 시트는 새로 만들어 다시 띄운다(리뷰 F2)
        key(sheet.reopened) {
            FinishSheetContent(
                session = session,
                sheet = sheet,
                busy = uiState.busy,
                onDismiss = actions.onFinishDismiss,
                onStep = actions.onEndTimeStep,
                onLastSet = actions.onEndTimeLastSet,
                onConfirm = actions.onFinishConfirm,
                onDiscard = actions.onDiscardRequest,
            )
        }
    }
    uiState.cancelDialog?.let { dialog ->
        CancelConfirmDialog(
            dialog = dialog,
            completed = session.completedCount(),
            onDismiss = actions.onCancelDialogDismiss,
            onConfirm = actions.onCancelConfirm,
        )
    }
}

/** W12 문구. 지금 종목과 다른 종목 가운데 남은 것만 적는다 */
@Composable
internal fun endSummaryText(summary: EndSummary): String {
    val name = summary.exerciseName?.takeIf { summary.exercisePending > 0 }
    return when {
        name != null && summary.otherExercises > 0 ->
            stringResource(R.string.session_end_both, summary.completed, name, summary.exercisePending, summary.otherExercises)
        name != null -> stringResource(R.string.session_end_exercise, summary.completed, name, summary.exercisePending)
        else -> stringResource(R.string.session_end_others, summary.completed, summary.otherExercises)
    }
}

/** 앱바 제목. 루틴 이름(자유 운동이면 "자유 운동")과 경과 시간이다. 예: 푸시 데이 · 18:21 */
@Composable
internal fun sessionTitle(
    uiState: WorkoutSessionUiState,
    now: Instant,
): String {
    val session = uiState.session ?: return if (uiState.isLoading) "" else stringResource(R.string.workout_title)
    val name = session.source?.routineName ?: stringResource(R.string.workout_free_title)
    return stringResource(R.string.session_title_elapsed, name, elapsedText(Duration.between(session.startedAt, now)))
}

/** 경과 시간. 한 시간 안이면 분:초, 넘으면 시:분:초다 */
internal fun elapsedText(elapsed: Duration): String {
    val seconds = elapsed.seconds.coerceAtLeast(0)
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val rest = seconds % SECONDS_PER_MINUTE
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rest) else "%d:%02d".format(minutes, rest)
}

@Composable
private fun SetContent(
    uiState: WorkoutSessionUiState,
    now: Instant,
    actions: WorkoutSessionActions,
) {
    val session = uiState.session
    Column(Modifier.fillMaxSize().imePadding()) {
        GAppBar(
            title = sessionTitle(uiState, now),
            onBack = actions.onBack,
            navigationIcon = "x",
            action = {
                if (session != null) TextAction(stringResource(R.string.session_finish), actions.onFinishRequest)
            },
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GTheme.spacing.gutter)
                .padding(bottom = GTheme.spacing.gap),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                uiState.isLoading -> LoadingCards()
                else -> {
                    uiState.notice?.let { Notice(it) }
                    if (session != null) SessionBody(uiState, session, actions)
                }
            }
        }
        BottomAction(uiState, actions)
    }
}

@Composable
private fun SessionBody(
    uiState: WorkoutSessionUiState,
    session: WorkoutSession,
    actions: WorkoutSessionActions,
) {
    if (uiState.restOver) GCallout(stringResource(R.string.session_rest_over))
    val exercise = uiState.displayedExercise
    if (session.performedExercises.isEmpty() || exercise == null) {
        EmptyExercises(actions.onAddExercise)
        return
    }
    GProgressBar(uiState.progress, color = GTheme.colors.primaryInk)
    ExerciseHeader(session, exercise) { actions.onExerciseList(true) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val visible = exercise.visibleSets()
        visible.forEach { (number, set) ->
            val position = SessionPosition(exercise.sortOrder, set.setNo)
            key(set.setNo) {
                if (position == uiState.position && !uiState.viewingOther) {
                    CurrentSetCard(number, exercise, uiState, actions)
                } else {
                    SwipeableSetRow(number, exercise, set, uiState, !exercise.skipped && visible.size > 1, actions)
                }
            }
        }
    }
    if (!exercise.skipped) {
        Row(
            Modifier
                .heightIn(min = 34.dp)
                .clickable(role = Role.Button) { actions.onAddSet(exercise.sortOrder) }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GIcon("plus", null, tint = GTheme.colors.primaryInk, size = 14.dp)
            GText(
                stringResource(R.string.routine_set_add),
                style = GTheme.typography.chip,
                color = GTheme.colors.primaryInk,
            )
        }
    }
    if (uiState.position == null && !uiState.viewingOther) AllDoneCard()
}

/** `.lbl` "1 / 5 종목"과 22px 종목 이름. 누르면 종목 목록을 연다 */
@Composable
private fun ExerciseHeader(
    session: WorkoutSession,
    exercise: SessionExercise,
    onOpenList: () -> Unit,
) {
    val orders = session.performedExercises.map { it.sortOrder }
    val label = stringResource(R.string.session_exercise_list_open)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = label, role = Role.Button, onClick = onOpenList),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            GText(
                stringResource(R.string.session_exercise_progress, orders.indexOf(exercise.sortOrder) + 1, orders.size),
                style = GTheme.typography.lbl,
                color = GTheme.colors.muted,
            )
            GText(
                exercise.exerciseName,
                Modifier.semantics { heading() },
                style = GTheme.typography.title.copy(fontSize = 22.sp),
            )
            if (exercise.skipped) {
                val partial = exercise.sets.any { it.status == SetStatus.COMPLETED }
                GText(
                    stringResource(if (partial) R.string.session_exercise_partial else R.string.session_exercise_skipped),
                    style = GTheme.typography.small,
                    color = GTheme.colors.muted,
                )
            }
        }
        GIcon("chev", null, tint = GTheme.colors.disabled, size = 16.dp)
    }
}

/** 끝난 세트와 남은 세트 줄. 세트가 둘 이상이면 왼쪽으로 밀어 지울 수 있다(W16) */
@Composable
private fun SwipeableSetRow(
    number: Int,
    exercise: SessionExercise,
    set: SessionSet,
    uiState: WorkoutSessionUiState,
    removable: Boolean,
    actions: WorkoutSessionActions,
) {
    val position = SessionPosition(exercise.sortOrder, set.setNo)
    val row: @Composable () -> Unit = {
        SetRow(
            number = number,
            exercise = exercise,
            set = set,
            selected = uiState.selectedCompleted == position,
            added = uiState.addedSet == position,
            onClick = { actions.onSetSelected(position) },
            onUncomplete = { actions.onUncomplete(position) },
        )
    }
    if (removable) {
        GSwipeRow(
            onDelete = { actions.onRemoveSet(position) },
            deleteLabel = stringResource(R.string.session_set_delete, number),
        ) { row() }
    } else {
        row()
    }
}

/** `.srow`: 번호(34 폭), 값, 상태 고리. 끝난 세트는 진한 글자와 파란 체크, 남은 세트는 옅은 글자와 빈 고리다 */
@Composable
private fun SetRow(
    number: Int,
    exercise: SessionExercise,
    set: SessionSet,
    selected: Boolean,
    added: Boolean,
    onClick: () -> Unit,
    onUncomplete: () -> Unit,
) {
    val colors = GTheme.colors
    val done = set.status == SetStatus.COMPLETED
    var highlight by remember { mutableStateOf(added) }
    LaunchedEffect(added) {
        if (added) {
            highlight = true
            delay(NEW_ROW_MILLIS)
        }
        highlight = false
    }
    val background by animateColorAsState(if (highlight) colors.neutral else colors.background, label = "newSetRow")
    val stateText = stringResource(if (done) R.string.session_set_done_state else R.string.session_set_pending_state)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .background(background, RoundedCornerShape(12.dp))
            .clickable(
                onClickLabel = stringResource(if (done) R.string.session_set_show_uncomplete else R.string.session_set_move_here),
                onClick = onClick,
            ).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(34.dp)) {
            GText(
                number.toString(),
                style =
                    GTheme.typography.body
                        .copy(fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        .gNum(),
                color = if (done) colors.muted else colors.disabled,
            )
        }
        GText(
            actualText(exercise, if (done) set.actual ?: set.target else set.target),
            Modifier.weight(1f),
            style =
                GTheme.typography.body
                    .copy(fontWeight = if (done) FontWeight.Medium else FontWeight.Normal)
                    .gNum(),
            color = if (done) colors.subtleText else colors.muted,
        )
        if (selected && done) TextAction(stringResource(R.string.session_set_uncomplete), onUncomplete)
        Box(
            Modifier
                .size(18.dp)
                .semantics { contentDescription = stateText }
                .then(
                    if (done) {
                        Modifier.background(colors.primaryInk, CircleShape)
                    } else {
                        Modifier.border(1.5.dp, colors.disabledButton, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) GIcon("check", null, tint = colors.surface, size = 11.dp)
        }
    }
}

/** `.scard`: 지금 세트 카드. 머리줄에 세트 번호와 지난 기록·차이, 가운데 휠, 아래 무게 단위 나눔 단추(W5) */
@Composable
private fun CurrentSetCard(
    number: Int,
    exercise: SessionExercise,
    uiState: WorkoutSessionUiState,
    actions: WorkoutSessionActions,
) {
    GCard(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
        verticalSpacing = 6.dp,
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(34.dp)) {
                GText(
                    number.toString(),
                    style =
                        GTheme.typography.body
                            .copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            .gNum(),
                )
            }
            GText(stringResource(R.string.session_set_unit), style = GTheme.typography.small, color = GTheme.colors.muted)
            Spacer(Modifier.width(8.dp))
            PreviousLine(uiState, Modifier.weight(1f))
        }
        val fields = exercise.recordType.fields()
        Row(
            // 큰 글씨에서 휠이 높이를 늘리므로 최소 높이만 둔다(리뷰 F1)
            Modifier.fillMaxWidth().heightIn(min = WHEEL_VIEWPORT),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            fields.forEachIndexed { index, field ->
                if (index > 0) UnitText("×", Modifier.padding(horizontal = 4.dp))
                FieldWheel(exercise, field, uiState, actions)
            }
        }
        fields.filter { uiState.error(it) }.forEach { field ->
            GText(stringResource(field.errorText()), style = GTheme.typography.small, color = GTheme.colors.danger)
        }
        if (exercise.recordType == RecordType.DURATION) {
            GText(stringResource(R.string.session_duration_hint), style = GTheme.typography.small, color = GTheme.colors.muted)
        }
        if (InputField.WEIGHT in fields) {
            // 단위 단추는 휠 묶음과 같이 카드 가운데에 둔다(에뮬레이터 확인 2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                GSegmented(
                    options = WEIGHT_STEPS,
                    selected = WEIGHT_STEPS.firstOrNull { it.compareTo(uiState.weightStep) == 0 } ?: DEFAULT_WEIGHT_STEP,
                    onSelect = actions.onWeightStep,
                    label = { weightStepText(it) },
                )
            }
        }
    }
}

private fun weightStepText(step: BigDecimal): String = "${step.toWeightText()}kg"

/** 머리줄 오른쪽: "지난번 80kg × 8회"와 차이 "+2.5kg". 조회 전이나 실패면 비운다(D30) */
@Composable
private fun PreviousLine(
    uiState: WorkoutSessionUiState,
    modifier: Modifier = Modifier,
) {
    val record = uiState.previousRecord ?: return
    val value =
        when (record) {
            is PreviousRecord.Value -> actualText(record.exercise, record.values)
            PreviousRecord.NoSet -> stringResource(R.string.session_previous_no_set)
            PreviousRecord.First -> stringResource(R.string.session_previous_first)
        }
    val text =
        when {
            record !is PreviousRecord.Value -> value
            uiState.previousPhoneOnly -> stringResource(R.string.session_previous_value_phone, value)
            else -> stringResource(R.string.session_previous_value, value)
        }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
        GText(
            text,
            Modifier.weight(1f, fill = false),
            style =
                GTheme.typography.small
                    .copy(fontSize = 11.5.sp)
                    .gNum(),
            color = GTheme.colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        uiState.previousDiff?.let { diff ->
            GText(
                diffText(diff),
                style =
                    GTheme.typography.small
                        .copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        .gNum(),
                color = GTheme.colors.subtleText,
                maxLines = 1,
            )
        }
    }
}

/** 예: +2.5kg, −1회, +2.5kg · −1회, 같아요 */
@Composable
internal fun diffText(diff: RecordDiff): String {
    if (diff.same) return stringResource(R.string.session_diff_same)
    return listOfNotNull(
        diff.weightKg?.let { stringResource(R.string.session_diff_weight, signed(it.signum(), it.abs().toWeightText())) },
        diff.reps?.let { stringResource(R.string.session_diff_reps, signed(Integer.signum(it), kotlin.math.abs(it).toString())) },
        diff.durationSeconds?.let {
            stringResource(R.string.session_diff_duration, signed(Integer.signum(it), kotlin.math.abs(it).toString()))
        },
    ).joinToString(" · ")
}

private fun signed(
    sign: Int,
    magnitude: String,
): String = if (sign < 0) "−$magnitude" else "+$magnitude"

/** 휠 하나와 단위. 값을 굴려 고르거나 가운데 숫자를 눌러 직접 적는다(D28) */
@Composable
private fun FieldWheel(
    exercise: SessionExercise,
    field: InputField,
    uiState: WorkoutSessionUiState,
    actions: WorkoutSessionActions,
) {
    val text =
        when (field) {
            InputField.WEIGHT -> uiState.input.weightKg
            InputField.REPS -> uiState.input.reps
            InputField.DURATION -> uiState.input.durationSeconds
        }
    val values = remember(field, uiState.weightStep, text) { wheelValues(field, uiState.weightStep, text) }
    val index = remember(values, text) { nearestIndex(values, text) }
    val unit = stringResource(field.unitText(exercise.weightType))
    val label = stringResource(field.labelText(exercise.weightType))
    val chars = maxOf(values[index].length, values.getOrNull(index - 1)?.length ?: 0, values.getOrNull(index + 1)?.length ?: 0, 2)
    val width = with(LocalDensity.current) { (chars * WHEEL_CHAR_EM * WHEEL_FONT_SIZE).sp.toDp() } + 6.dp
    GWheelPicker(
        values = values,
        selectedIndex = index,
        onSelectedIndexChange = { actions.onInputChanged(field, values[it]) },
        contentDescription = label,
        modifier = Modifier.width(width),
        unit = unit,
        onDirectInput = { actions.onInputChanged(field, it.trim()) },
        keyboardType = if (field == InputField.WEIGHT) KeyboardType.Decimal else KeyboardType.Number,
        increaseLabel = stringResource(R.string.session_wheel_increase),
        decreaseLabel = stringResource(R.string.session_wheel_decrease),
        directInputLabel = stringResource(R.string.session_value_direct_input),
        // 위·가운데·아래 세 줄이 온전히 보이게 한다(시안 `swheel()`, 에뮬레이터 확인 1)
        viewportHeight = WHEEL_VIEWPORT,
        // 지금 값과 이웃 값의 폭만큼만 차지해 휠 묶음이 카드 가운데에 놓인다(시안 `cw()`, 에뮬레이터 확인 2)
        minWidthFromNeighbors = true,
    )
    UnitText(unit, Modifier.padding(start = 3.dp, end = 6.dp))
}

@Composable
private fun UnitText(
    text: String,
    modifier: Modifier = Modifier,
) {
    GText(text, modifier, style = GTheme.typography.small, color = GTheme.colors.muted)
}

/**
 * 휠의 값 목록. 무게는 0부터 1,000kg까지 [weightStep] 칸, 횟수는 1회 칸, 시간은 5초 칸이다(D27·D28).
 * 지금 값이 칸에 맞지 않아도(직접 입력, 지난 기록) 범위 안이면 목록에 넣어 그대로 보인다
 */
internal fun wheelValues(
    field: InputField,
    weightStep: BigDecimal,
    current: String,
): List<String> =
    when (field) {
        InputField.WEIGHT -> {
            val grid = generateSequence(BigDecimal.ZERO) { it + weightStep }.takeWhile { it <= WEIGHT_MAX }.toList()
            val now = current.toBigDecimalOrNull()?.takeIf { validWeight(current, required = true) }
            val all = if (now == null || grid.any { it.compareTo(now) == 0 }) grid else (grid + now).sorted()
            all.map { it.toWeightText() }
        }
        InputField.REPS -> REPS_RANGE.map { it.toString() }
        InputField.DURATION -> {
            val grid = listOf(DURATION_RANGE.first) + (DURATION_STEP..DURATION_RANGE.last step DURATION_STEP)
            val now = current.toIntOrNull()?.takeIf { it in DURATION_RANGE }
            (if (now == null || now in grid) grid else (grid + now).sorted()).map { it.toString() }
        }
    }

/** 지금 값의 자리. 목록에 없으면(범위 밖, 읽을 수 없음) 가장 가까운 값이다 */
internal fun nearestIndex(
    values: List<String>,
    current: String,
): Int {
    val exact = values.indexOf(current.toBigDecimalOrNull()?.toWeightText() ?: current)
    if (exact >= 0) return exact
    val number = current.toBigDecimalOrNull() ?: return 0
    return values.indices.minBy { (BigDecimal(values[it]) - number).abs() }
}

@Composable
private fun AllDoneCard() {
    GCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GCharacter("f-smile", Modifier.size(56.dp), contentDescription = null)
            Column(Modifier.weight(1f)) {
                GText(
                    stringResource(R.string.session_all_done_title),
                    style = GTheme.typography.option.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                )
                GText(stringResource(R.string.session_all_done), style = GTheme.typography.small, color = GTheme.colors.muted)
            }
        }
    }
}

/** 하단 고정 버튼. 지금 세트가 있으면 "N세트 완료", 다른 종목을 보는 중이면 지금 종목으로 돌아가기, 다 끝냈으면 운동 끝내기다 */
@Composable
private fun BottomAction(
    uiState: WorkoutSessionUiState,
    actions: WorkoutSessionActions,
) {
    val session = uiState.session
    val position = uiState.position
    val button = Modifier.fillMaxWidth()
    when {
        uiState.isLoading ->
            GFootBar { GButton(stringResource(R.string.session_set_complete), {}, button, enabled = false) }
        session == null ->
            GFootBar { GButton(stringResource(R.string.session_back), actions.onBack, button) }
        // 빈 세션이면 하단 버튼을 그리지 않는다(시안 2-3)
        session.performedExercises.isEmpty() -> Unit
        uiState.viewingOther ->
            GFootBar { GButton(stringResource(R.string.session_view_current), { actions.onViewExercise(null) }, button) }
        position != null -> {
            val number =
                uiState.currentExercise
                    ?.visibleSets()
                    ?.firstOrNull { it.value.setNo == position.setNo }
                    ?.index ?: position.setNo
            GFootBar {
                GButton(
                    stringResource(R.string.session_set_complete_numbered, number),
                    { actions.onCompleteSet(position) },
                    button,
                    enabled = uiState.canComplete,
                    leadingIcon = { GIcon("check", null, tint = GTheme.colors.surface, size = 18.dp) },
                )
            }
        }
        // 예정 세트를 모두 마치면 하단 자리에 운동 끝내기를 둔다(플랜 결정 8)
        else -> GFootBar { GButton(stringResource(R.string.session_finish_workout), actions.onFinishRequest, button) }
    }
}

/** 진한 파랑 글자 단추(`.tbtn`). 누르는 영역은 G 테마가 48dp로 넓힌다 */
@Composable
internal fun TextAction(
    text: String,
    onClick: () -> Unit,
) {
    GText(
        text,
        Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        style = GTheme.typography.chip.copy(fontSize = 13.sp),
        color = GTheme.colors.primaryInk,
        maxLines = 1,
    )
}

@Composable
private fun Notice(notice: WorkoutSessionNotice) {
    GCallout(
        stringResource(
            when (notice) {
                WorkoutSessionNotice.ALREADY_IN_PROGRESS -> R.string.session_notice_already_in_progress
                WorkoutSessionNotice.ROUTINE_GONE -> R.string.session_notice_routine_gone
                WorkoutSessionNotice.EXERCISE_UNAVAILABLE -> R.string.session_notice_exercise_unavailable
                WorkoutSessionNotice.START_FAILED -> R.string.session_notice_start_failed
                WorkoutSessionNotice.NO_ACTIVE -> R.string.session_notice_no_active
                WorkoutSessionNotice.SCHEDULE_COMPLETED -> R.string.session_notice_schedule_completed
                WorkoutSessionNotice.SCHEDULE_GONE -> R.string.session_notice_schedule_gone
                WorkoutSessionNotice.SESSION_CHANGED -> R.string.session_notice_session_changed
            },
        ),
    )
}

/** 세션을 기기에서 읽는 동안 카드 자리를 채운다(시안 2-1) */
@Composable
private fun LoadingCards() {
    val description = stringResource(R.string.session_loading_description)
    Column(
        Modifier.semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        KkugiSkeleton(Modifier.width(120.dp).height(14.dp))
        KkugiSkeleton(Modifier.width(180.dp).height(26.dp))
        repeat(3) { KkugiSkeleton(Modifier.fillMaxWidth().height(36.dp)) }
        KkugiSkeleton(Modifier.fillMaxWidth().height(160.dp))
    }
}

/** 빈 상태: 점선 빈 칸, 한 줄 안내, 버튼 하나(design-system 4장) */
@Composable
private fun EmptyExercises(onAddExercise: () -> Unit) {
    val stroke = GTheme.colors.line
    val radius = GTheme.radius.card
    Column(
        Modifier
            .padding(vertical = GTheme.spacing.large)
            .fillMaxWidth()
            .drawBehind {
                drawRoundRect(
                    color = stroke,
                    cornerRadius = CornerRadius(radius.toPx()),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
            }.padding(horizontal = GTheme.spacing.medium, vertical = GTheme.spacing.xlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GText(stringResource(R.string.session_empty), color = GTheme.colors.muted)
        GButton(stringResource(R.string.routine_add_exercise), onAddExercise)
    }
}

internal fun SessionExercise.progressText(): Int =
    if (skipped) R.string.session_exercise_sheet_progress_skipped else R.string.session_exercise_sheet_progress

private fun InputField.errorText(): Int =
    when (this) {
        InputField.WEIGHT -> R.string.routine_weight_error
        InputField.REPS -> R.string.routine_reps_error
        InputField.DURATION -> R.string.routine_duration_error
    }

private fun InputField.unitText(weightType: WeightType): Int =
    when (this) {
        InputField.WEIGHT ->
            when (weightType) {
                WeightType.ADDITIONAL -> R.string.routine_weight_unit_additional
                WeightType.ASSISTANCE -> R.string.routine_weight_unit_assistance
                WeightType.EXTERNAL, WeightType.NONE -> R.string.routine_weight_unit
            }
        InputField.REPS -> R.string.routine_reps_unit
        InputField.DURATION -> R.string.routine_duration_unit
    }

private fun InputField.labelText(weightType: WeightType): Int =
    when (this) {
        InputField.WEIGHT ->
            when (weightType) {
                WeightType.ADDITIONAL -> R.string.session_label_weight_additional
                WeightType.ASSISTANCE -> R.string.session_label_weight_assistance
                WeightType.EXTERNAL, WeightType.NONE -> R.string.session_label_weight
            }
        InputField.REPS -> R.string.session_label_reps
        InputField.DURATION -> R.string.session_label_duration
    }

private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
private const val NEW_ROW_MILLIS = 1200L
private const val DURATION_STEP = 5

/** 휠 숫자 28px의 한 글자 폭(시안 `cw()` = 글자 수 × 16 + 6, 16 ÷ 28 ≈ 0.57) */
private const val WHEEL_CHAR_EM = 0.6f
private const val WHEEL_FONT_SIZE = 28f

/** 휠 창 높이. 항목 46 × 세 줄 */
private val WHEEL_VIEWPORT = 138.dp
