package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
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
import com.nyamnyam.designsystem.g.gWordWrap
import com.nyamnyam.designsystem.g.rememberGToastState
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.SEOUL
import com.nyamnyam.feature.workout.data.model.DURATION_RANGE
import com.nyamnyam.feature.workout.data.model.REPS_RANGE
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WEIGHT_MAX
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.isNextSet
import com.nyamnyam.feature.workout.data.model.validWeight
import com.nyamnyam.feature.workout.ui.workouthome.elapsedMinutes
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 화면의 동작 콜백. 무상태 화면이 ViewModel 대신 받는다(규칙 screen-no-viewmodel-param).
 * 진행 중 변경과 종료·취소는 S15P31E101-99, 휠·밀어 지우기·종목 보기는 S15P31E101-642,
 * 세트 고치기·건너뛰기 확인·+30초·끝내기 전 확인은 시안 2판(W5′·W6′·W28·W30-W32)이다.
 */
class WorkoutSessionActions(
    val onBack: () -> Unit = {},
    val onInputChanged: (InputField, String) -> Unit = { _, _ -> },
    val onWeightStep: (BigDecimal) -> Unit = {},
    val onCompleteSet: (SessionPosition) -> Unit = {},
    val onSetSelected: (SessionPosition) -> Unit = {},
    val onUncomplete: (SessionPosition) -> Unit = {},
    val onEditInputChanged: (InputField, String) -> Unit = { _, _ -> },
    val onEditSave: () -> Unit = {},
    val onEditDismiss: () -> Unit = {},
    val onRemoveSet: (SessionPosition) -> Unit = {},
    val onAddSet: (Int) -> Unit = {},
    val onAddExercise: () -> Unit = {},
    val onCatalogRetry: () -> Unit = {},
    val onViewExercise: (Int?) -> Unit = {},
    val onExerciseList: (Boolean) -> Unit = {},
    val onExerciseDoneShown: () -> Unit = {},
    val onToastShown: (Long) -> Unit = {},
    val onRestExtend: () -> Unit = {},
    val onRestUndo: () -> Unit = {},
    val onRestSkip: () -> Unit = {},
    val onRestEndedDismiss: () -> Unit = {},
    val onRetrySave: () -> Unit = {},
    val onRestAlertPermission: () -> Unit = {},
    val onSkipExercise: (Int) -> Unit = {},
    val onSkipConfirm: () -> Unit = {},
    val onSkipDismiss: () -> Unit = {},
    val onUnskipExercise: (Int) -> Unit = {},
    val onFinishRequest: () -> Unit = {},
    val onEndTimePicker: (Boolean) -> Unit = {},
    val onEndTimeSelected: (Instant) -> Unit = {},
    val onEndTimeFinish: () -> Unit = {},
    val onFinishDismiss: () -> Unit = {},
    val onFinishConfirm: () -> Unit = {},
    val onDiscardRequest: () -> Unit = {},
    val onCancelDialogDismiss: () -> Unit = {},
    val onCancelConfirm: () -> Unit = {},
)

/**
 * 상태와 콜백만 받는 무상태 운동 진행 화면. 배치는 시안 2판의 W5′-1(세트), W6′-1·W6′-2(휴식), W31(끝내기 전 확인)이다.
 * 종목은 하나씩 보이고, 지금 세트만 카드로 펼쳐 휠로 값을 고른다. 휠 가운데 숫자를 누르면 세트 값 키패드가 열린다.
 * 주 행동 "N세트 완료"는 하단 고정 버튼 하나이며 그릴 때의 진행 위치를 넘긴다.
 * 휴식 중에는 휴식 화면이 세트 화면을 대신한다. 남은 시간과 경과 시간은 [now]로 계산한다.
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
    var keypadKey by rememberSaveable { mutableStateOf<String?>(null) }
    val openKeypad: (KeypadTarget) -> Unit = { keypadKey = it.encode() }
    val doneText =
        uiState.exerciseDone?.let { stringResource(R.string.session_exercise_done_toast, it.exerciseName, it.completedSets) }
    val onDoneShown by rememberUpdatedState(actions.onExerciseDoneShown)
    // 종목을 마친 뒤 휴식이 시작됐으면 휴식 화면이 "N세트를 마쳤어요"를 휴식 내내 적으므로 짧은 알림은 띄우지 않는다(S15P31E101-663)
    val restShowsDone = uiState.session?.rest?.let { finishedExercise(uiState.session, it) } != null
    LaunchedEffect(uiState.exerciseDone?.id) {
        if (doneText != null) {
            if (!restShowsDone) toast.show(doneText)
            onDoneShown()
        }
    }
    val uncompleted = uiState.toast as? SessionToast.Uncompleted
    val uncompletedText =
        uncompleted?.let {
            stringResource(
                if (it.restStopped) R.string.session_uncompleted_rest_toast else R.string.session_uncompleted_toast,
                it.setNumber,
            )
        }
    val onToastShown by rememberUpdatedState(actions.onToastShown)
    LaunchedEffect(uncompleted?.id) {
        if (uncompleted != null && uncompletedText != null) {
            toast.show(uncompletedText)
            onToastShown(uncompleted.id)
        }
    }
    Box(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        val rest = session?.rest
        val finish = uiState.finishSheet
        val restEnded = uiState.restEnded
        when {
            !uiState.isLoading && session != null && finish != null -> FinishReviewContent(uiState, session, finish, actions)
            !uiState.isLoading && session != null && rest != null -> RestContent(uiState, session, rest, now, restAlert, actions)
            !uiState.isLoading && session != null && restEnded != null -> RestEndedContent(uiState, restEnded, now, restAlert, actions)
            else -> SetContent(uiState, now, actions, openKeypad)
        }
        GToastHost(
            toast,
            Modifier.align(Alignment.BottomCenter).padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = 96.dp),
        )
        (uiState.toast as? SessionToast.Skipped)?.let { skipped ->
            SkippedSnackbar(skipped, actions, Modifier.align(Alignment.BottomCenter))
        }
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
    if (session != null) {
        SessionSheets(uiState, session, actions, openKeypad)
        decodeKeypadTarget(keypadKey)?.let { target ->
            KeypadSheet(uiState, target, actions) { keypadKey = null }
        }
    }
}

/** 열린 키패드가 가리키는 세트가 그대로일 때만 그린다. 세트가 사라졌으면(완료, 창 닫힘) 키패드도 닫는다 */
@Composable
private fun KeypadSheet(
    uiState: WorkoutSessionUiState,
    target: KeypadTarget,
    actions: WorkoutSessionActions,
    onClose: () -> Unit,
) {
    val exercise: SessionExercise?
    val position: SessionPosition?
    val input: SetInput?
    if (target.edit) {
        exercise = uiState.editingExercise
        position = uiState.editingSet?.position
        input = uiState.editingSet?.input
    } else {
        exercise = uiState.currentExercise.takeIf { !uiState.viewingOther }
        position = uiState.position.takeIf { !uiState.viewingOther }
        input = uiState.input
    }
    if (exercise == null || position == null || input == null || target.field !in exercise.recordType.fields()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val number = exercise.visibleSets().firstOrNull { it.value.setNo == position.setNo }?.index ?: position.setNo
    SetValueKeypadSheet(
        setNumber = number,
        exercise = exercise,
        field = target.field,
        initial = input.text(target.field),
        onApply = { text -> (if (target.edit) actions.onEditInputChanged else actions.onInputChanged)(target.field, text) },
        onDismiss = onClose,
    )
}

/** 끝낸 세트가 없는 종목을 바로 건너뛴 뒤의 알림(W5′-4). "되돌리기"로 건너뜀을 되돌리고, 잠시 뒤 스스로 사라진다 */
@Composable
private fun SkippedSnackbar(
    skipped: SessionToast.Skipped,
    actions: WorkoutSessionActions,
    modifier: Modifier = Modifier,
) {
    val onToastShown by rememberUpdatedState(actions.onToastShown)
    LaunchedEffect(skipped.id) {
        delay(SKIPPED_SNACKBAR_MILLIS)
        onToastShown(skipped.id)
    }
    KkugiSnackbar(
        message = stringResource(R.string.session_skipped_toast, skipped.exerciseName),
        actionLabel = stringResource(R.string.session_list_unskip),
        onAction = { actions.onUnskipExercise(skipped.exerciseOrder) },
        modifier = modifier.padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = 96.dp),
    )
}

@Composable
private fun SessionSheets(
    uiState: WorkoutSessionUiState,
    session: WorkoutSession,
    actions: WorkoutSessionActions,
    openKeypad: (KeypadTarget) -> Unit,
) {
    if (uiState.exerciseList) ExerciseListSheet(uiState, session, actions)
    uiState.editingSet?.let { edit ->
        uiState.editingExercise?.let { exercise -> SetEditSheet(uiState, edit, exercise, actions, openKeypad) }
    }
    uiState.skipSummary?.let { summary -> SkipConfirmDialog(summary, actions.onSkipConfirm, actions.onSkipDismiss) }
    uiState.finishSheet?.takeIf { it.endTimePicker }?.let { sheet ->
        EndTimeSheet(
            session = session,
            sheet = sheet,
            busy = uiState.busy,
            onDismiss = { actions.onEndTimePicker(false) },
            onSelect = actions.onEndTimeSelected,
            onFinish = actions.onEndTimeFinish,
        )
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

/** 앱바 제목. 루틴 이름(자유 운동이면 "자유 운동")과 경과 시간을 글로 적는다. 예: 푸시 데이 · 운동 18분째(W5′-1) */
@Composable
internal fun sessionTitle(
    uiState: WorkoutSessionUiState,
    now: Instant,
): String {
    val session = uiState.session ?: return if (uiState.isLoading) "" else stringResource(R.string.workout_title)
    val name = session.source?.routineName ?: stringResource(R.string.workout_free_title)
    return stringResource(R.string.session_title_elapsed, name, elapsedText(Duration.between(session.startedAt, now)))
}

/** 경과 시간. 한 시간 안이면 "운동 N분째", 넘으면 "운동 H시간 M분째"다. 첫 1분 안에도 0분째가 아니라 1분째다([elapsedMinutes]) */
@Composable
internal fun elapsedText(elapsed: Duration): String {
    val minutes = elapsedMinutes(elapsed)
    val hours = minutes / MINUTES_PER_HOUR
    return if (hours > 0) {
        stringResource(R.string.session_elapsed_hours, hours.toInt(), (minutes % MINUTES_PER_HOUR).toInt())
    } else {
        stringResource(R.string.session_elapsed_minutes, minutes.toInt())
    }
}

/** 운동 화면 앱바(`sHead`). 왼쪽 ⌄는 화면만 접고 운동은 계속된다. 오른쪽은 [action]이다(W5′-1) */
@Composable
internal fun SessionAppBar(
    uiState: WorkoutSessionUiState,
    now: Instant,
    onCollapse: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    Box(Modifier.padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp)) {
        SessionNavBar(sessionTitle(uiState, now), onCollapse, action)
    }
}

/** `setScr()`: 앱바, 진행 막대, 종목 머리, 세트 목록, 세트 추가. 사이 간격 12, 세트 줄 사이 6이다 */
@Composable
private fun SetContent(
    uiState: WorkoutSessionUiState,
    now: Instant,
    actions: WorkoutSessionActions,
    openKeypad: (KeypadTarget) -> Unit,
) {
    val session = uiState.session
    Column(Modifier.fillMaxSize().imePadding()) {
        SessionAppBar(uiState, now, actions.onBack) {
            if (session != null) TextAction(stringResource(R.string.session_end), actions.onFinishRequest)
        }
        val empty = !uiState.isLoading && session != null && (session.performedExercises.isEmpty() || uiState.displayedExercise == null)
        if (empty) {
            Column(Modifier.weight(1f).padding(horizontal = GTheme.spacing.gutter).padding(top = 12.dp)) {
                uiState.notice?.let { Notice(it) }
                GProgressBar(0f, color = GTheme.colors.primaryInk)
                EmptyExercises(uiState.catalogMissing, actions, Modifier.weight(1f))
            }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = GTheme.spacing.gutter)
                    .padding(top = 12.dp, bottom = GTheme.spacing.gap),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    uiState.isLoading -> LoadingCards()
                    else -> {
                        uiState.notice?.let { Notice(it) }
                        if (session != null) SessionBody(uiState, session, actions, openKeypad)
                    }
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
    openKeypad: (KeypadTarget) -> Unit,
) {
    val exercise = uiState.displayedExercise ?: return
    GProgressBar(uiState.progress, color = GTheme.colors.primaryInk)
    if (uiState.restOver) GCallout(stringResource(R.string.session_rest_over))
    ExerciseHeader(session, exercise) { actions.onExerciseList(true) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val visible = exercise.visibleSets()
        visible.forEach { (number, set) ->
            val position = SessionPosition(exercise.sortOrder, set.setNo)
            key(set.setNo) {
                if (position == uiState.position && !uiState.viewingOther) {
                    CurrentSetCard(number, exercise, uiState, actions, openKeypad)
                } else {
                    SwipeableSetRow(
                        number,
                        exercise,
                        set,
                        uiState.addedSet == position,
                        !exercise.skipped && visible.size > 1,
                        selectable = set.status == SetStatus.COMPLETED || session.isNextSet(position),
                        actions,
                    )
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
                GText(stringResource(R.string.routine_set_add), style = GTheme.typography.chip, color = GTheme.colors.primaryInk)
            }
        }
    }
    if (uiState.position == null && !uiState.viewingOther) AllDoneCard()
}

/**
 * `.lbl` "1 / 5 종목"과 22px 종목 이름, 기록 방식 한 줄(횟수만·시간), 오른쪽 아래 "종목 목록" 단추(W5′-1·-5·-6).
 * 지난 일정을 늦게 시작했으면 "· 10월 24일 일정"을 붙인다(W5′-6). 단추는 종목 목록 시트(W5′b)를 연다
 */
@Composable
private fun ExerciseHeader(
    session: WorkoutSession,
    exercise: SessionExercise,
    onOpenList: () -> Unit,
) {
    val orders = session.performedExercises.map { it.sortOrder }
    val index = orders.indexOf(exercise.sortOrder) + 1
    val scheduled =
        session.source?.scheduledDate?.takeIf { it != session.startedAt.atZone(SEOUL).toLocalDate() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            GText(
                if (scheduled != null) {
                    stringResource(R.string.session_exercise_progress_scheduled, index, orders.size, DATE_FORMAT.format(scheduled))
                } else {
                    stringResource(R.string.session_exercise_progress, index, orders.size)
                },
                style = GTheme.typography.lbl,
                color = GTheme.colors.muted,
            )
            GText(
                exercise.exerciseName,
                Modifier.semantics { heading() },
                style = GTheme.typography.title.copy(fontSize = 22.sp, lineHeight = 28.6.sp),
            )
            val record =
                when {
                    exercise.recordType == RecordType.DURATION -> R.string.session_record_duration
                    exercise.recordType == RecordType.REPS && exercise.weightType == WeightType.NONE ->
                        R.string.session_record_reps_bodyweight
                    exercise.recordType == RecordType.REPS -> R.string.session_record_reps
                    else -> null
                }
            record?.let { GText(stringResource(it), style = GTheme.typography.small.copy(fontSize = 11.5.sp), color = GTheme.colors.muted) }
            if (exercise.skipped) {
                val partial = exercise.sets.any { it.status == SetStatus.COMPLETED }
                GText(
                    stringResource(if (partial) R.string.session_exercise_partial else R.string.session_exercise_skipped),
                    style = GTheme.typography.small,
                    color = GTheme.colors.muted,
                )
            }
        }
        OutlinePillButton(stringResource(R.string.session_exercise_list_button), SessionIcons.list, onOpenList)
    }
}

/**
 * 끝난 세트와 남은 세트 줄. 세트가 둘 이상이면 왼쪽으로 밀어 지울 수 있다(W16).
 * 남은 세트는 1세트부터 차례로 하므로 [selectable]이 아니면 눌리지 않는다(S15P31E101-740)
 */
@Composable
private fun SwipeableSetRow(
    number: Int,
    exercise: SessionExercise,
    set: SessionSet,
    added: Boolean,
    removable: Boolean,
    selectable: Boolean,
    actions: WorkoutSessionActions,
) {
    val position = SessionPosition(exercise.sortOrder, set.setNo)
    val row: @Composable () -> Unit = {
        SetRow(
            number = number,
            exercise = exercise,
            set = set,
            added = added,
            onClick = { actions.onSetSelected(position) }.takeIf { selectable },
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

/**
 * `.srow`: 번호(34 폭), 값, 상태 고리. 끝난 세트는 진한 글자·연필·파란 체크이고 누르면 고치기 창을 연다(W5′-2).
 * 남은 세트는 옅은 글자와 빈 고리이고 누르면 그 세트로 옮긴다. 시간 세트는 "0:45"로 적는다(W5′-6)
 */
@Composable
internal fun SetRow(
    number: Int,
    exercise: SessionExercise,
    set: SessionSet,
    added: Boolean,
    onClick: (() -> Unit)?,
    baseColor: Color = GTheme.colors.background,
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
    val background by animateColorAsState(if (highlight) colors.neutral else baseColor, label = "newSetRow")
    val stateText = stringResource(if (done) R.string.session_set_done_state else R.string.session_set_pending_state)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .background(background, RoundedCornerShape(12.dp))
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        onClickLabel = stringResource(if (done) R.string.session_set_edit else R.string.session_set_move_here),
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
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
            setRowText(exercise, if (done) set.actual ?: set.target else set.target),
            Modifier.weight(1f),
            style =
                GTheme.typography.body
                    .copy(fontWeight = if (done) FontWeight.Medium else FontWeight.Normal)
                    .gNum(),
            color = if (done) colors.subtleText else colors.muted,
        )
        if (done) GIcon("edit", null, tint = colors.disabled, size = 13.dp)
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

/** 세트 줄 값. 시간은 "0:45", 나머지는 [actualText]와 같다 */
@Composable
internal fun setRowText(
    exercise: SessionExercise,
    values: SetValues,
): String =
    if (exercise.recordType == RecordType.DURATION) {
        clockText(values.durationSeconds ?: 0)
    } else {
        actualText(exercise, values)
    }

/** 예: 0:45, 1:30 */
@Composable
internal fun clockText(seconds: Int): String = stringResource(R.string.session_duration_clock, seconds / 60, seconds % 60)

/**
 * `.r2 .scard`: 지금 세트 카드(모서리 20, 안쪽 8·14·12, 간격 6). 머리줄에 세트 번호와 지난 기록·차이, 가운데 휠, 무게면 아래 오른쪽에 칸 폭 단추.
 * 시간 세트는 휠 위에 "목표 45초", 아래에 타이머가 없다는 안내를 둔다(W5′-6)
 */
@Composable
private fun CurrentSetCard(
    number: Int,
    exercise: SessionExercise,
    uiState: WorkoutSessionUiState,
    actions: WorkoutSessionActions,
    openKeypad: (KeypadTarget) -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(1.dp, shape, ambientColor = GTheme.colors.cardShadow, spotColor = GTheme.colors.cardShadow)
            .clip(shape)
            .background(GTheme.colors.surface)
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            GText(
                number.toString(),
                style =
                    GTheme.typography.body
                        .copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp)
                        .gNum(),
            )
            Spacer(Modifier.width(6.dp))
            GText(stringResource(R.string.session_set_unit), style = GTheme.typography.small, color = GTheme.colors.muted)
            Spacer(Modifier.width(8.dp))
            PreviousLine(uiState, Modifier.weight(1f))
        }
        if (exercise.recordType == RecordType.DURATION) {
            val target = uiState.currentSet?.target?.durationSeconds
            if (target != null) {
                Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    GText(stringResource(R.string.session_duration_target), color = GTheme.colors.subtleText)
                    Spacer(Modifier.width(4.dp))
                    GText(
                        durationLabel(target),
                        style =
                            GTheme.typography.body
                                .copy(fontWeight = FontWeight.Bold)
                                .gNum(),
                        color = GTheme.colors.subtleText,
                    )
                }
            }
        }
        SetWheels(
            exercise = exercise,
            input = uiState.input,
            weightStep = uiState.weightStep,
            error = uiState::error,
            onInput = actions.onInputChanged,
            onWeightStep = actions.onWeightStep,
            onOpenKeypad = { openKeypad(KeypadTarget(edit = false, field = it)) },
        )
        if (exercise.recordType == RecordType.DURATION) {
            GText(
                stringResource(R.string.session_duration_timer_hint),
                style =
                    GTheme.typography.small
                        .copy(fontSize = 11.5.sp)
                        .gWordWrap(),
                color = GTheme.colors.muted,
            )
        }
    }
}

/**
 * 기록 방식에 맞는 휠 묶음(높이 104, 가운데 맞춤), 범위 밖 안내, 무게면 오른쪽 아래 칸 폭 단추(`.r2ft`).
 * 지금 세트 카드(W5′-1)와 고치기 창(W5′-2)이 같이 쓴다. 휠 가운데 숫자를 누르면 [onOpenKeypad]로 키패드를 연다.
 * [stepOffset]은 칸 폭 단추를 오른쪽으로 미는 거리다. 카드는 안쪽 여백만큼 밀고, 시트는 다른 단추와 오른쪽 끝을 맞추려고 밀지 않는다
 */
@Composable
internal fun SetWheels(
    exercise: SessionExercise,
    input: SetInput,
    weightStep: BigDecimal,
    error: (InputField) -> Boolean,
    onInput: (InputField, String) -> Unit,
    onWeightStep: (BigDecimal) -> Unit,
    onOpenKeypad: (InputField) -> Unit,
    stepOffset: Dp = CARD_STEP_OFFSET,
) {
    val fields = exercise.recordType.fields()
    Row(
        // 큰 글씨에서 휠이 높이를 늘리므로 최소 높이만 둔다(리뷰 F1)
        Modifier.fillMaxWidth().heightIn(min = WHEEL_VIEWPORT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        fields.forEachIndexed { index, field ->
            if (index > 0) {
                GText("×", Modifier.padding(horizontal = 4.dp), style = GTheme.typography.body, color = GTheme.colors.muted)
            }
            FieldWheel(exercise, field, input.text(field), weightStep, { onInput(field, it) }) { onOpenKeypad(field) }
        }
    }
    fields.filter(error).forEach { field ->
        GText(stringResource(field.errorText()), style = GTheme.typography.small, color = GTheme.colors.danger)
    }
    if (InputField.WEIGHT in fields) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 34.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GText(stringResource(R.string.session_weight_step_label), style = GTheme.typography.small, color = GTheme.colors.muted)
            GSegmented(
                options = WEIGHT_STEPS,
                selected = WEIGHT_STEPS.firstOrNull { it.compareTo(weightStep) == 0 } ?: DEFAULT_WEIGHT_STEP,
                onSelect = onWeightStep,
                label = { weightStepText(it) },
                modifier = Modifier.offset(x = stepOffset),
            )
        }
    }
}

internal fun SetInput.text(field: InputField): String =
    when (field) {
        InputField.WEIGHT -> weightKg
        InputField.REPS -> reps
        InputField.DURATION -> durationSeconds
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

/**
 * 휠 하나와 단위. 값을 굴려 고르고, 가운데 숫자를 누르면 [onOpenKeypad]로 세트 값 키패드를 연다(W5′-1 메모).
 * 시간은 "0:45"처럼 분:초로 보이고 단위를 붙이지 않는다(W5′-6)
 */
@Composable
private fun FieldWheel(
    exercise: SessionExercise,
    field: InputField,
    text: String,
    weightStep: BigDecimal,
    onChange: (String) -> Unit,
    onOpenKeypad: () -> Unit,
) {
    val values = remember(field, weightStep, text) { wheelValues(field, weightStep, text) }
    val index = remember(values, text) { nearestIndex(values, text) }
    val clock = stringResource(R.string.session_duration_clock)
    val labels =
        remember(values, field, clock) {
            if (field == InputField.DURATION) values.map { it.toInt().let { s -> clock.format(s / 60, s % 60) } } else values
        }
    val unit = if (field == InputField.DURATION) "" else stringResource(field.unitText(exercise.weightType))
    val label = stringResource(field.labelText(exercise.weightType))
    val openLabel = stringResource(R.string.session_keypad_open, label)
    val chars = maxOf(labels[index].length, labels.getOrNull(index - 1)?.length ?: 0, labels.getOrNull(index + 1)?.length ?: 0, 2)
    val width = with(LocalDensity.current) { (chars * WHEEL_CHAR_EM * WHEEL_FONT_SIZE).sp.toDp() } + 6.dp
    val itemHalf = with(LocalDensity.current) { (WHEEL_ITEM_HEIGHT / 2).toPx() }
    val currentOpen by rememberUpdatedState(onOpenKeypad)
    Box(
        Modifier
            .semantics {
                onClick(openLabel) {
                    currentOpen()
                    true
                }
            }.pointerInput(Unit) {
                // 휠이 끌기를 처리하고 남은 짧은 탭만 본다. 가운데 줄을 눌렀을 때만 키패드를 연다
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                    val center = size.height / 2f
                    if (kotlin.math.abs(down.position.y - center) > itemHalf) return@awaitEachGesture
                    val up = waitForUpOrCancellation(PointerEventPass.Final)
                    if (up != null) currentOpen()
                }
            },
    ) {
        GWheelPicker(
            values = labels,
            selectedIndex = index,
            onSelectedIndexChange = { onChange(values[it]) },
            contentDescription = label,
            modifier = Modifier.width(width),
            unit = unit,
            increaseLabel = stringResource(R.string.session_wheel_increase),
            decreaseLabel = stringResource(R.string.session_wheel_decrease),
            directInputLabel = stringResource(R.string.session_value_direct_input),
            viewportHeight = WHEEL_VIEWPORT,
            // 지금 값과 이웃 값의 폭만큼만 차지해 휠 묶음이 카드 가운데에 놓인다(시안 `cw()`)
            minWidthFromNeighbors = true,
        )
    }
    if (unit.isNotEmpty()) {
        GText(unit, Modifier.padding(start = 3.dp, end = 6.dp), style = GTheme.typography.small, color = GTheme.colors.muted)
    }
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

/**
 * 하단 고정 버튼. 지금 세트가 있으면 "N세트 완료"(시간 세트는 "45초 했어요 · N세트 완료"), 다른 종목을 보는 중이면 지금 종목으로 돌아가기,
 * 다 끝냈으면 운동 끝내기다
 */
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
        // 빈 세션이면 하단 버튼을 그리지 않는다(W26)
        session.performedExercises.isEmpty() -> Unit
        uiState.viewingOther ->
            GFootBar { GButton(stringResource(R.string.session_view_current), { actions.onViewExercise(null) }, button) }
        position != null -> {
            val number =
                uiState.currentExercise
                    ?.visibleSets()
                    ?.firstOrNull { it.value.setNo == position.setNo }
                    ?.index ?: position.setNo
            val seconds = uiState.input.durationSeconds.toIntOrNull()
            val text =
                if (uiState.currentExercise?.recordType == RecordType.DURATION && seconds != null && !uiState.error(InputField.DURATION)) {
                    stringResource(R.string.session_duration_complete, durationLabel(seconds), number)
                } else {
                    stringResource(R.string.session_set_complete_numbered, number)
                }
            GFootBar {
                GButton(
                    text,
                    { actions.onCompleteSet(position) },
                    button,
                    enabled = uiState.canComplete,
                    leadingIcon = { GIcon("check", null, tint = GTheme.colors.surface, size = 18.dp) },
                )
            }
        }
        // 예정 세트를 모두 마치면 하단 자리에 운동 끝내기를 둔다(플랜 결정 8). 세트 완료 연타가 넘어오지 않게 조용한 뒤에만 받는다
        else -> GFootBar { GButton(stringResource(R.string.session_finish_workout), rememberQuietClick(actions.onFinishRequest), button) }
    }
}

/** 예: 45초, 1분 30초, 2분 */
@Composable
internal fun durationLabel(seconds: Int): String =
    when {
        seconds < 60 -> stringResource(R.string.session_duration_seconds, seconds)
        seconds % 60 == 0 -> stringResource(R.string.session_duration_minutes, seconds / 60)
        else -> stringResource(R.string.session_duration_minutes_seconds, seconds / 60, seconds % 60)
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

/**
 * W26 빈 운동: 가운데 꾸기(110), "어떤 운동부터 할까요?", 안내 한 줄, 진한 "+ 종목 추가"(높이 48).
 * 운동 목록을 한 번도 받지 못했으면 안내 자리에 최초 연결이 필요하다고 적고 단추를 막는다(D34). "다시 시도"로 목록을 다시 받는다
 */
@Composable
private fun EmptyExercises(
    catalogMissing: Boolean,
    actions: WorkoutSessionActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(bottom = 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        GCharacter("f-idle", Modifier.size(110.dp), contentDescription = null)
        GText(
            stringResource(R.string.session_empty_title),
            style = GTheme.typography.body.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
        GText(
            stringResource(if (catalogMissing) R.string.session_empty_offline else R.string.session_empty_body),
            style = GTheme.typography.small,
            color = if (catalogMissing) GTheme.colors.danger else GTheme.colors.muted,
            textAlign = TextAlign.Center,
        )
        GButton(
            stringResource(R.string.routine_add_exercise),
            actions.onAddExercise,
            Modifier.padding(top = 8.dp).height(48.dp),
            enabled = !catalogMissing,
            leadingIcon = { GIcon("plus", null, tint = GTheme.colors.surface, size = 18.dp) },
        )
        if (catalogMissing) TextAction(stringResource(R.string.session_retry), actions.onCatalogRetry)
    }
}

private fun InputField.errorText(): Int =
    when (this) {
        InputField.WEIGHT -> R.string.routine_weight_error
        InputField.REPS -> R.string.routine_reps_error
        InputField.DURATION -> R.string.routine_duration_error
    }

internal fun InputField.unitText(weightType: WeightType): Int =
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

internal fun InputField.labelText(weightType: WeightType): Int =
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

private const val MINUTES_PER_HOUR = 60L
private const val NEW_ROW_MILLIS = 1200L
private const val SKIPPED_SNACKBAR_MILLIS = 4_000L
private const val DURATION_STEP = 5

/** 휠 숫자 28px의 한 글자 폭(시안 `cw()` = 글자 수 × 16 + 6, 16 ÷ 28 ≈ 0.57) */
private const val WHEEL_CHAR_EM = 0.6f
private const val WHEEL_FONT_SIZE = 28f

/** 휠 창 높이. `.r2 .inbox`의 104다. 위아래 이웃 값은 반쯤 잘리고 흐려진다(W5′-1 그림) */
private val WHEEL_VIEWPORT = 104.dp

/** 카드 안 칸 폭 단추를 오른쪽 여백 쪽으로 미는 거리(`.r2ft`) */
private val CARD_STEP_OFFSET = 8.dp

/** 휠 한 줄 높이(46). 가운데 줄을 눌렀는지 가릴 때 쓴다 */
private val WHEEL_ITEM_HEIGHT = 46.dp

/** 예: 10월 24일 */
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
