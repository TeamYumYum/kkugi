package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBadgeVariant
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbar
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GProgressRing
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.tabularNumbers
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.DURATION_RANGE
import com.nyamnyam.feature.workout.data.model.REPS_RANGE
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WEIGHT_MAX
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.setAt
import com.nyamnyam.feature.workout.ui.g.GWorkoutQuantityPicker
import com.nyamnyam.feature.workout.ui.g.GWorkoutTextField
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

/**
 * 상태와 콜백만 받는 무상태 운동 진행 화면(규칙 screen-no-viewmodel-param). 배치는 시안 2판(plans/S15P31E101-98-screens.html)이다.
 * 주 행동 "세트 완료"는 하단 고정 버튼 하나이며 그릴 때의 진행 위치를 넘긴다. 휴식 남은 시간은 [now]로 계산한다.
 * 건너뜀·순서 변경·종료·취소(S15P31E101-99)는 [editActions]로 받고, 시트와 대화상자는 `WorkoutSessionSheets.kt`에 있다.
 */
@Composable
fun GWorkoutSessionScreen(
    uiState: WorkoutSessionUiState,
    now: Instant,
    onBack: () -> Unit,
    onStep: (InputField, Boolean) -> Unit,
    onInputChanged: (InputField, String) -> Unit,
    onEditField: (InputField) -> Unit,
    onCompleteSet: (SessionPosition) -> Unit,
    onSetSelected: (SessionPosition) -> Unit,
    onUncomplete: (SessionPosition) -> Unit,
    onRestExtend: () -> Unit,
    onRestSkip: () -> Unit,
    onAddSet: (Int) -> Unit,
    onAddExercise: () -> Unit,
    onRetrySave: () -> Unit,
    restAlert: RestAlertPermission,
    onRestAlertPermission: () -> Unit,
    editActions: SessionEditActions,
    modifier: Modifier = Modifier,
) {
    val spacing = GTheme.spacing
    val session = uiState.session
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(
            title =
                (
                    when {
                        session == null -> if (uiState.isLoading) null else stringResource(R.string.workout_title)
                        else -> session.source?.routineName ?: stringResource(R.string.workout_free_title)
                    }
                ) ?: "",
            onBack = onBack,
            action = {
                if (session != null) {
                    GButton(
                        text = stringResource(R.string.session_finish),
                        onClick = editActions.onFinishRequest,
                    )
                }
            },
        )
        if (!uiState.isLoading && session != null) {
            session.rest?.let { rest ->
                Column(Modifier.padding(bottom = spacing.gap)) {
                    gRestCard(session, rest, now, onRestExtend, onRestSkip)
                }
            }
        }
        val listState = rememberLazyListState()
        val showRestAlert = session?.rest != null && restAlert != RestAlertPermission.GRANTED
        // 목록은 맨 위 항목을 키로 붙잡아, 앞에 끼어든 권한 안내가 화면 위 밖에 놓인다. 맨 위에 있었다면 맨 위를 유지한다(시안 3-3)
        var restAlertShown by remember { mutableStateOf(showRestAlert) }
        if (showRestAlert != restAlertShown) {
            restAlertShown = showRestAlert
            val atTop =
                Snapshot.withoutReadObservation {
                    listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                }
            if (showRestAlert && atTop) listState.requestScrollToItem(0)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(spacing.gap),
            ) {
                if (uiState.isLoading) {
                    item { gLoadingCards() }
                    return@LazyColumn
                }
                uiState.notice?.let { notice -> item { gNotice(notice) } }
                if (session == null) return@LazyColumn
                if (uiState.restOver) {
                    item {
                        GCallout(
                            stringResource(R.string.session_rest_over),
                            Modifier.padding(horizontal = spacing.gutter),
                        )
                    }
                }

                if (showRestAlert) {
                    item { gRestAlertNotice(restAlert, onRestAlertPermission) }
                }
                if (session.performedExercises.isEmpty()) {
                    item { gEmptyExercises(onAddExercise) }
                    return@LazyColumn
                }
                if (uiState.position == null) {
                    item {
                        GCallout(
                            text = stringResource(R.string.session_all_done),
                            modifier = Modifier.padding(horizontal = spacing.gutter),
                        )
                    }
                }
                items(session.performedExercises, key = { it.sortOrder }) { exercise ->
                    gExerciseCard(
                        exercise = exercise,
                        uiState = uiState,
                        onStep = onStep,
                        onInputChanged = onInputChanged,
                        onEditField = onEditField,
                        onSetSelected = onSetSelected,
                        onUncomplete = onUncomplete,
                        onAddSet = onAddSet,
                        editActions = editActions,
                    )
                }
                item {
                    GButton(
                        text = stringResource(R.string.routine_add_exercise),
                        onClick = onAddExercise,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
                        tone = GButtonTone.Outline,
                    )
                }
            }
            if (uiState.saveFailed) {
                KkugiSnackbar(
                    message = stringResource(R.string.session_save_failed),
                    actionLabel = stringResource(R.string.session_retry),
                    onAction = onRetrySave,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.gutter),
                )
            }
            if (uiState.cancelFailed) {
                KkugiSnackbar(
                    message = stringResource(R.string.session_cancel_failed),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.gutter),
                )
            }
        }
        gBottomAction(uiState, onBack, onCompleteSet, editActions.onFinishRequest)
    }
    if (session != null) {
        uiState.exerciseSheet?.let { order ->
            ExerciseEditSheet(
                session = session,
                exerciseOrder = order,
                onDismiss = { editActions.onExerciseSheet(null) },
                onMove = editActions.onMoveExercise,
                onSkip = editActions.onSkipExercise,
                onUnskip = editActions.onUnskipExercise,
            )
        }
        uiState.finishSheet?.let { sheet ->
            // 저장 중 닫기 요청으로 내려간 시트는 새로 만들어 다시 띄운다(리뷰 F2)
            key(sheet.reopened) {
                FinishSheetContent(
                    session = session,
                    sheet = sheet,
                    busy = uiState.busy,
                    onDismiss = editActions.onFinishDismiss,
                    onStep = editActions.onEndTimeStep,
                    onLastSet = editActions.onEndTimeLastSet,
                    onConfirm = editActions.onFinishConfirm,
                    onDiscard = editActions.onDiscardRequest,
                )
            }
        }
        uiState.cancelDialog?.let { dialog ->
            CancelConfirmDialog(
                dialog = dialog,
                completed = session.completedCount(),
                onDismiss = editActions.onCancelDialogDismiss,
                onConfirm = editActions.onCancelConfirm,
            )
        }
    }
}

/** 진행 중 변경과 종료·취소 콜백(S15P31E101-99) */
@Composable
private fun gBottomAction(
    uiState: WorkoutSessionUiState,
    onBack: () -> Unit,
    onCompleteSet: (SessionPosition) -> Unit,
    onFinishRequest: () -> Unit,
) {
    val position = uiState.position
    when {
        uiState.isLoading ->
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                GButton(
                    text = stringResource(R.string.session_set_complete),
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.weight(1f),
                    tone = GButtonTone.Dark,
                )
            }
        uiState.session == null ->
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                GButton(
                    text = stringResource(R.string.session_back),
                    onClick = onBack,
                    modifier = Modifier.weight(1f),
                    tone = GButtonTone.Dark,
                )
            }
        // 빈 세션이면 하단 버튼을 그리지 않는다(시안 2-3)
        position != null ->
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                GButton(
                    text = stringResource(R.string.session_set_complete),
                    onClick = { onCompleteSet(position) },
                    enabled = uiState.canComplete,
                    modifier = Modifier.weight(1f),
                    tone = GButtonTone.Dark,
                )
            }
        // 예정 세트를 모두 마치면 빈 하단 자리에 종료를 둔다(플랜 결정 8). 빈 세션은 앱바 "종료"만 쓴다
        uiState.session.performedExercises.isNotEmpty() ->
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                GButton(
                    text = stringResource(R.string.session_finish_workout),
                    onClick = onFinishRequest,
                    modifier = Modifier.weight(1f),
                    tone = GButtonTone.Dark,
                )
            }
    }
}

@Composable
private fun gNotice(notice: WorkoutSessionNotice) {
    GCallout(
        text =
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
        modifier = Modifier.padding(horizontal = GTheme.spacing.gutter),
    )
}

/** 세션을 기기에서 읽는 동안 종목 카드 자리를 채운다(시안 2-1) */
@Composable
private fun gLoadingCards() {
    val description = stringResource(R.string.session_loading_description)
    Column(
        modifier = Modifier.semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        listOf(3, 1).forEach { rows ->
            GCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                    KkugiSkeleton(modifier = Modifier.width(160.dp).height(22.dp))
                    KkugiSkeleton(modifier = Modifier.width(80.dp).height(16.dp))
                    repeat(rows) { KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(48.dp)) }
                }
            }
        }
    }
}

/** 빈 상태: 점선 빈 칸, 한 줄 안내, 버튼 하나(design-system 4장) */
@Composable
private fun gEmptyExercises(onAddExercise: () -> Unit) {
    val stroke = GTheme.colors.line
    val radius = GTheme.radius.card
    Column(
        modifier =
            Modifier
                .padding(horizontal = GTheme.spacing.gutter, vertical = GTheme.spacing.large)
                .fillMaxWidth()
                .drawBehind {
                    drawRoundRect(
                        color = stroke,
                        cornerRadius = CornerRadius(radius.toPx()),
                        style =
                            Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                            ),
                    )
                }.padding(horizontal = GTheme.spacing.medium, vertical = GTheme.spacing.xlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        Text(text = stringResource(R.string.session_empty), style = GTheme.typography.body, color = GTheme.colors.muted)
        GButton(
            text = stringResource(R.string.routine_add_exercise),
            onClick = onAddExercise,
            tone = GButtonTone.Dark,
        )
    }
}

/** 휴식 카드(BrandTint). 막대는 남은 시간 / (종료 시각 - 휴식을 시작한 세트의 완료 시각)이다 */
@Composable
private fun gRestCard(
    session: WorkoutSession,
    rest: SessionRest,
    now: Instant,
    onRestExtend: () -> Unit,
    onRestSkip: () -> Unit,
) {
    val remainingMillis = Duration.between(now, rest.endsAt).toMillis().coerceAtLeast(0)
    val remaining = ((remainingMillis + 999) / 1000).toInt()
    val startedAt = session.setAt(SessionPosition(rest.exerciseOrder, rest.setNo))?.completedAt
    val totalMillis = startedAt?.let { Duration.between(it, rest.endsAt).toMillis() } ?: remainingMillis
    val description = stringResource(R.string.session_rest_remaining_description, remaining / 60, remaining % 60)
    GCard(Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter)) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
                    Text(stringResource(R.string.session_rest_title), style = GTheme.typography.appBar)
                    Text(
                        stringResource(R.string.session_rest_remaining, remaining / 60, remaining % 60),
                        style = GTheme.typography.display,
                        modifier = Modifier.semantics { contentDescription = description },
                    )
                }
                GProgressRing(
                    if (totalMillis > 0) remainingMillis.toFloat() / totalMillis else 0f,
                    Modifier.size(GTheme.spacing.xlarge * 2),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                GButton(stringResource(R.string.session_rest_extend), onRestExtend, Modifier.weight(1f), tone = GButtonTone.Neutral)
                GButton(stringResource(R.string.session_rest_skip), onRestSkip, Modifier.weight(1f), tone = GButtonTone.Outline)
            }
        }
    }
}

/** 휴식 중 권한이 없을 때 휴식 카드 아래의 안내와 버튼(시안 S15P31E101-327 1-1·1-2). 닫기는 없다(Q2) */
@Composable
private fun gRestAlertNotice(
    permission: RestAlertPermission,
    onClick: () -> Unit,
) {
    val notificationOff = permission != RestAlertPermission.EXACT_ALARM_OFF
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        GCallout(
            text =
                stringResource(
                    if (notificationOff) R.string.rest_alert_notification_off else R.string.rest_alert_exact_alarm_off,
                ),
        )
        GButton(
            text =
                stringResource(
                    if (notificationOff) R.string.rest_alert_allow_notification else R.string.rest_alert_open_alarm_settings,
                ),
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            tone = GButtonTone.Outline,
        )
    }
}

@Composable
private fun gExerciseCard(
    exercise: SessionExercise,
    uiState: WorkoutSessionUiState,
    onStep: (InputField, Boolean) -> Unit,
    onInputChanged: (InputField, String) -> Unit,
    onEditField: (InputField) -> Unit,
    onSetSelected: (SessionPosition) -> Unit,
    onUncomplete: (SessionPosition) -> Unit,
    onAddSet: (Int) -> Unit,
    editActions: SessionEditActions,
) {
    GCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                    ) {
                        Text(text = exercise.exerciseName, style = GTheme.typography.section.copy(fontWeight = FontWeight.Bold))
                        if (exercise.skipped) {
                            val partial = exercise.sets.any { it.status == SetStatus.COMPLETED }
                            KkugiBadge(
                                text =
                                    stringResource(
                                        if (partial) R.string.session_exercise_partial else R.string.session_exercise_skipped,
                                    ),
                                tone = if (partial) KkugiBadgeTone.Warning else KkugiBadgeTone.Neutral,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.session_rest_detail, exercise.restSeconds),
                        style = GTheme.typography.caption,
                        color = GTheme.colors.muted,
                    )
                }
                GButton(
                    text = stringResource(R.string.session_exercise_edit),
                    onClick = { editActions.onExerciseSheet(exercise.sortOrder) },
                    tone = GButtonTone.Dark,
                )
            }
            exercise.sets.forEach { set ->
                val position = SessionPosition(exercise.sortOrder, set.setNo)
                when {
                    position == uiState.position ->
                        gCurrentSet(exercise, set, uiState, onStep, onInputChanged, onEditField) { editActions.onSkipSet(position) }
                    set.status == SetStatus.SKIPPED ->
                        gSkippedSet(
                            set = set,
                            selected = uiState.selectedCompleted == position,
                            canUnskip = !exercise.skipped,
                            onClick = { onSetSelected(position) },
                            onUnskip = { editActions.onUnskipSet(position) },
                        )
                    set.status == SetStatus.COMPLETED ->
                        gCompletedSet(
                            exercise,
                            set,
                            uiState.selectedCompleted == position,
                            { onSetSelected(position) },
                            { onUncomplete(position) },
                        )
                    else -> gPendingSet(exercise, set) { onSetSelected(position) }
                }
            }
            // 건너뛴 종목에는 세트를 더하지 않는다(플랜 결정 4)
            if (!exercise.skipped) {
                GButton(
                    text = stringResource(R.string.routine_set_add),
                    onClick = { onAddSet(exercise.sortOrder) },
                    tone = GButtonTone.Neutral,
                )
            }
        }
    }
}

/** 건너뛴 세트(시안 2-3). 회색 면과 "건너뜀" 배지이며, 건너뛰지 않은 종목이면 눌러서 "되돌리기"를 보인다 */
@Composable
private fun gSkippedSet(
    set: SessionSet,
    selected: Boolean,
    canUnskip: Boolean,
    onClick: () -> Unit,
    onUnskip: () -> Unit,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(GTheme.radius.field)
    gSetRow(
        setNo = set.setNo,
        onClick = onClick,
        onClickLabel = if (canUnskip) stringResource(R.string.session_set_show_unskip) else null,
        modifier =
            Modifier
                .background(colors.neutral, shape)
                .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier),
    ) {
        Box(modifier = Modifier.weight(1f))
        if (selected) {
            GButton(
                text = stringResource(R.string.session_set_unskip),
                onClick = onUnskip,
                tone = GButtonTone.Outline,
            )
        } else {
            KkugiBadge(text = stringResource(R.string.session_set_skipped))
        }
    }
}

@Composable
private fun gPendingSet(
    exercise: SessionExercise,
    set: SessionSet,
    onClick: () -> Unit,
) {
    gSetRow(setNo = set.setNo, onClick = onClick) {
        Text(
            text = gTargetText(exercise, set.target),
            style = GTheme.typography.body.tabularNumbers(),
            color = GTheme.colors.muted,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun gCompletedSet(
    exercise: SessionExercise,
    set: SessionSet,
    selected: Boolean,
    onClick: () -> Unit,
    onUncomplete: () -> Unit,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(GTheme.radius.field)
    gSetRow(
        setNo = set.setNo,
        onClick = onClick,
        // 누르면 "완료 취소"가 나타난다는 것을 TalkBack이 읽는다(리뷰 F6)
        onClickLabel = stringResource(R.string.session_set_show_uncomplete),
        modifier =
            Modifier
                .background(
                    colors.primarySoft,
                    shape,
                ).then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier),
    ) {
        Text(
            text = set.actual?.let { gActualText(exercise, it) }.orEmpty(),
            style =
                GTheme.typography.body
                    .copy(fontWeight = FontWeight.Medium)
                    .tabularNumbers(),
            color = colors.primaryInk,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            GButton(
                text = stringResource(R.string.session_set_uncomplete),
                onClick = onUncomplete,
                tone = GButtonTone.Outline,
            )
        } else {
            KkugiBadge(
                text = stringResource(R.string.session_set_completed),
                tone = KkugiBadgeTone.Positive,
                variant = KkugiBadgeVariant.Solid,
                prefixIcon = KkugiIcons.checkmarkFat,
            )
        }
    }
}

@Composable
private fun gSetRow(
    setNo: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClickLabel = onClickLabel, onClick = onClick)
                .padding(horizontal = GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        Text(
            text = stringResource(R.string.routine_set_label, setNo),
            style = GTheme.typography.body,
            color = GTheme.colors.muted,
            modifier = Modifier.widthIn(min = 48.dp),
        )
        content()
    }
}

/** 펼친 현재 세트. 선택 표시(테두리 2 stroke-brand-solid) 안에 기록 방식별 입력 칸을 둔다(D11·D28·D29) */
@Composable
private fun gCurrentSet(
    exercise: SessionExercise,
    set: SessionSet,
    uiState: WorkoutSessionUiState,
    onStep: (InputField, Boolean) -> Unit,
    onInputChanged: (InputField, String) -> Unit,
    onEditField: (InputField) -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .border(2.dp, GTheme.colors.primary, RoundedCornerShape(GTheme.radius.field))
                .padding(GTheme.spacing.gap),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            Text(
                text = stringResource(R.string.routine_set_label, set.setNo),
                style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = gTargetText(exercise, set.target),
                style = GTheme.typography.caption.tabularNumbers(),
                color = GTheme.colors.muted,
            )
            GButton(
                text = stringResource(R.string.session_set_skip),
                onClick = onSkip,
                tone = GButtonTone.Outline,
            )
        }
        GGridBackground(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(GTheme.spacing.medium)) {
                GCharacter("hiking", Modifier.size(64.dp), contentDescription = null)
                Text(gTargetText(exercise, set.target), style = GTheme.typography.title)
            }
        }
        uiState.previousRecord?.let { gPreviousRecordRow(it, uiState.previousPhoneOnly) }
        // 칸을 세로로 쌓아 수량 선택이 현재 세트 폭을 모두 쓴다. 반 폭이면 값이 잘린다(S15P31E101-399 시안 4장)
        exercise.recordType.fields().forEach { field ->
            gInputColumn(exercise, field, uiState, onStep, onInputChanged, onEditField, Modifier.fillMaxWidth())
        }
    }
}

/** 지난 기록 한 줄(D30, 시안 1-1·1-2·1-3). 서버를 못 읽어 폰 기록만 썼으면 "이 폰 기준"으로 한계를 표시한다(S15P31E101-379 결정 8) */
@Composable
private fun gPreviousRecordRow(
    record: PreviousRecord,
    phoneOnly: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        Text(
            text = stringResource(if (phoneOnly) R.string.session_previous_label else R.string.session_previous_label_all),
            style = GTheme.typography.caption,
            color = GTheme.colors.muted,
            modifier = Modifier.weight(1f),
        )
        Text(
            text =
                when (record) {
                    is PreviousRecord.Value -> gActualText(record.exercise, record.values)
                    PreviousRecord.NoSet -> stringResource(R.string.session_previous_no_set)
                    PreviousRecord.First -> stringResource(R.string.session_previous_first)
                },
            style = GTheme.typography.caption.tabularNumbers(),
        )
    }
}

@Composable
private fun gInputColumn(
    exercise: SessionExercise,
    field: InputField,
    uiState: WorkoutSessionUiState,
    onStep: (InputField, Boolean) -> Unit,
    onInputChanged: (InputField, String) -> Unit,
    onEditField: (InputField) -> Unit,
    modifier: Modifier = Modifier,
) {
    val text =
        when (field) {
            InputField.WEIGHT -> uiState.input.weightKg
            InputField.REPS -> uiState.input.reps
            InputField.DURATION -> uiState.input.durationSeconds
        }
    val label =
        stringResource(
            when (field) {
                InputField.WEIGHT ->
                    when (exercise.weightType) {
                        WeightType.ADDITIONAL -> R.string.session_label_weight_additional
                        WeightType.ASSISTANCE -> R.string.session_label_weight_assistance
                        WeightType.EXTERNAL, WeightType.NONE -> R.string.session_label_weight
                    }
                InputField.REPS -> R.string.session_label_reps
                InputField.DURATION -> R.string.session_label_duration
            },
        )
    val unit =
        stringResource(
            when (field) {
                InputField.WEIGHT -> R.string.routine_weight_unit
                InputField.REPS -> R.string.routine_reps_unit
                InputField.DURATION -> R.string.routine_duration_unit
            },
        )
    val error =
        if (uiState.error(field)) {
            stringResource(
                when (field) {
                    InputField.WEIGHT -> R.string.routine_weight_error
                    InputField.REPS -> R.string.routine_reps_error
                    InputField.DURATION -> R.string.routine_duration_error
                },
            )
        } else {
            null
        }
    Column(modifier = modifier) {
        if (field in uiState.editing) {
            GWorkoutTextField(
                value = text,
                onValueChange = { onInputChanged(field, it) },
                label = label,
                unit = unit,
                errorMessage = error,
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType =
                            if (field ==
                                InputField.WEIGHT
                            ) {
                                KeyboardType.Decimal
                            } else {
                                KeyboardType.Number
                            },
                    ),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = label,
                style = GTheme.typography.body,
                modifier = Modifier.padding(start = 2.dp, bottom = GTheme.spacing.small),
            )
            val bounds = gStepBounds(field, text)
            GWorkoutQuantityPicker(
                value = stringResource(R.string.session_value_with_unit, text, unit),
                onDecrease = { onStep(field, false) },
                onIncrease = { onStep(field, true) },
                decreaseEnabled = bounds.first,
                increaseEnabled = bounds.second,
                isError = error != null,
                decreaseLabel = stringResource(field.decreaseLabel()),
                increaseLabel = stringResource(field.increaseLabel()),
                onValueClick = { onEditField(field) },
                valueClickLabel = stringResource(R.string.session_value_direct_input),
                valueContentDescription = "$label, ${stringResource(R.string.session_value_with_unit, text, unit)}",
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let {
                Text(
                    text = it,
                    style = GTheme.typography.body,
                    color = GTheme.colors.danger,
                    modifier = Modifier.padding(top = GTheme.spacing.small),
                )
            }
        }
        if (field == InputField.DURATION) {
            Text(
                text = stringResource(R.string.session_duration_hint),
                style = GTheme.typography.body,
                color = GTheme.colors.muted,
                modifier = Modifier.padding(top = GTheme.spacing.small),
            )
        }
    }
}

/** 줄이기·늘리기를 누를 수 있는가. 범위 끝에서 막는다(D27·D28). 읽을 수 없는 값이면 둘 다 연다 */
private fun gStepBounds(
    field: InputField,
    text: String,
): Pair<Boolean, Boolean> =
    when (field) {
        InputField.WEIGHT ->
            text.toBigDecimalOrNull()?.let { (it > BigDecimal.ZERO) to (it < WEIGHT_MAX) } ?: (true to true)
        InputField.REPS -> text.toIntOrNull()?.let { (it > REPS_RANGE.first) to (it < REPS_RANGE.last) } ?: (true to true)
        InputField.DURATION -> text.toIntOrNull()?.let { (it > DURATION_RANGE.first) to (it < DURATION_RANGE.last) } ?: (true to true)
    }

private fun InputField.decreaseLabel(): Int =
    when (this) {
        InputField.WEIGHT -> R.string.session_weight_decrease
        InputField.REPS -> R.string.session_reps_decrease
        InputField.DURATION -> R.string.session_duration_decrease
    }

private fun InputField.increaseLabel(): Int =
    when (this) {
        InputField.WEIGHT -> R.string.session_weight_increase
        InputField.REPS -> R.string.session_reps_increase
        InputField.DURATION -> R.string.session_duration_increase
    }

@Composable
private fun gWeightPrefix(weightType: WeightType): String =
    when (weightType) {
        WeightType.ADDITIONAL -> stringResource(R.string.session_weight_prefix_additional)
        WeightType.ASSISTANCE -> stringResource(R.string.session_weight_prefix_assistance)
        WeightType.EXTERNAL, WeightType.NONE -> ""
    }

/** 목표 문구. 예: 목표 60kg × 8회, 목표 보조 20kg × 8회, 목표 15회, 목표 30초 */
@Composable
internal fun gTargetText(
    exercise: SessionExercise,
    values: SetValues,
): String =
    when (exercise.recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.session_target_weight_reps,
                gWeightPrefix(exercise.weightType),
                values.weightKg?.toWeightText().orEmpty(),
                values.reps ?: 0,
            )
        RecordType.REPS -> stringResource(R.string.session_target_reps, values.reps ?: 0)
        RecordType.DURATION -> stringResource(R.string.session_target_duration, values.durationSeconds ?: 0)
    }

@Composable
internal fun gActualText(
    exercise: SessionExercise,
    values: SetValues,
): String =
    when (exercise.recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.session_actual_weight_reps,
                gWeightPrefix(exercise.weightType),
                values.weightKg?.toWeightText().orEmpty(),
                values.reps ?: 0,
            )
        RecordType.REPS -> stringResource(R.string.session_actual_reps, values.reps ?: 0)
        RecordType.DURATION -> stringResource(R.string.session_actual_duration, values.durationSeconds ?: 0)
    }
