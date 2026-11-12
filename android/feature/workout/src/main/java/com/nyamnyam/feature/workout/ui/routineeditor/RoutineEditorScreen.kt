package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import kotlinx.coroutines.delay
import java.time.LocalDate

/**
 * W3′ 루틴 편집과 새 루틴 만들기. 상태와 콜백만 받는다(규칙 screen-no-viewmodel-param).
 * 이름 칸, "일정" 줄(누르면 날짜 고르기 W22c), 번호 붙은 종목 목록과 끝의 "+ 종목 추가", "최근 기록 불러오기"(D51), 아래 "저장하기".
 * 삭제는 오른쪽 위 빨간 글자다. 종목을 누르면 세트 목표 화면(W21)이 열린다. 반복 요일·루틴 단위 휴식·예상 시간은 시안대로 두지 않는다.
 * 연결이 없으면(W3′-3) 위에 어두운 띠로 이유를 알리고 칸을 흐리게 해 읽기만 한다. 운동 시작은 연결 없이도 된다(REQ-WORKOUT-20).
 * 저장이 실패하면(W3′-2) 고친 내용을 그대로 두고 아래 단추 위에 알림을 띄우며 단추 문구가 "다시 저장하기"로 바뀐다.
 * 입력이 규칙에 맞지 않으면 그 종목 줄 아래에 빨간 글자로 이유를 적고 그 종목으로 스크롤한다.
 *
 * @param isOnline 기기가 연결돼 있는지. 거짓이면 W3′-3 상태다
 * @param onStartRoutine "바로 시작" 진입점. null이면 버튼을 그리지 않는다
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
    isOnline: Boolean = true,
    onStartRoutine: ((Long) -> Unit)? = null,
    onOpenSchedule: () -> Unit = {},
    onLoadRecent: () -> Unit = {},
    onOpenExercise: (Int) -> Unit = {},
    onDiscardConfirmed: () -> Unit = {},
    onDiscardDismissed: () -> Unit = {},
    onOfflineStartConfirmed: () -> Unit = {},
    onOfflineStartDismissed: () -> Unit = {},
    onNoticeDismissed: () -> Unit = {},
    onUndoRemove: () -> Unit = {},
    onRemovedDismissed: () -> Unit = {},
    onToggleDate: (LocalDate) -> Unit = {},
    onConfirmDates: () -> Unit = {},
    onDatesDismissed: () -> Unit = {},
    onScheduledDismissed: () -> Unit = {},
) {
    val busy = uiState.isSaving || uiState.isDeleting || uiState.isLoadingRecent
    val editable = !uiState.isLoading && !uiState.loadFailed && !busy && isOnline
    val opened = uiState.openedExerciseIndex?.takeIf { it in uiState.draft.exercises.indices && !uiState.isLoading && !uiState.loadFailed }
    Box(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        if (opened != null) {
            ExerciseSetTargets(
                exerciseIndex = opened,
                exercise = uiState.draft.exercises[opened],
                catalogExercise = uiState.catalog[uiState.draft.exercises[opened].exerciseId],
                uiState = uiState,
                editable = editable,
                actions =
                    SetTargetActions(
                        onClose = onBack,
                        onRestChanged = onRestChanged,
                        onTargetChanged = onTargetChanged,
                        onAddSet = onAddSet,
                        onCopySet = onCopySet,
                        onRemoveSet = onRemoveSet,
                        onRemoveExercise = onRemoveExercise,
                    ),
            )
        } else {
            RoutineOverview(
                uiState = uiState,
                isOnline = isOnline,
                editable = editable,
                actions =
                    OverviewActions(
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
                        onNoticeDismissed = onNoticeDismissed,
                        onUndoRemove = onUndoRemove,
                        onRemovedDismissed = onRemovedDismissed,
                        onScheduledDismissed = onScheduledDismissed,
                    ),
            )
        }
    }
    if (uiState.showDeleteDialog) {
        GConfirmDialog(
            title = stringResource(R.string.w_routine_delete_title, uiState.savedDraft.name.withObjectParticle()),
            message = deleteMessage(uiState.upcomingDates),
            confirmLabel = stringResource(R.string.routine_delete),
            onConfirm = onDeleteConfirmed,
            dismissLabel = stringResource(R.string.routine_delete_cancel),
            onDismiss = onDeleteDismissed,
            confirmTone = GButtonTone.Danger,
        )
    }
    if (uiState.showDiscardDialog) {
        GConfirmDialog(
            title = stringResource(R.string.routine_discard_title),
            message = stringResource(R.string.routine_discard_description),
            confirmLabel = stringResource(R.string.routine_discard_confirm),
            onConfirm = onDiscardConfirmed,
            dismissLabel = stringResource(R.string.routine_discard_keep),
            onDismiss = onDiscardDismissed,
        )
    }
    if (uiState.showOfflineStartDialog) {
        GConfirmDialog(
            title = stringResource(R.string.routine_offline_start_title),
            message = stringResource(R.string.routine_offline_start_description),
            confirmLabel = stringResource(R.string.routine_offline_start_confirm),
            onConfirm = onOfflineStartConfirmed,
            dismissLabel = stringResource(R.string.routine_discard_keep),
            onDismiss = onOfflineStartDismissed,
        )
    }
    uiState.dates?.let { dates ->
        RoutineDatesSheet(state = dates, onToggle = onToggleDate, onConfirm = onConfirmDates, onDismiss = onDatesDismissed)
    }
}

/**
 * W20 문구. 함께 지워질 아직 하지 않은 일정을 날짜로 적는다(REQ-WORKOUT-02). 일정이 없으면 기록이 남는다는 것만 적는다
 */
@Composable
internal fun deleteMessage(upcoming: List<LocalDate>): String {
    if (upcoming.isEmpty()) return stringResource(R.string.w_routine_delete_body_no_schedule)
    val shown =
        upcoming.take(DELETE_DATES_SHOWN).map { date ->
            stringResource(R.string.w_routine_date_md_dow_plain, date.monthValue, date.dayOfMonth, date.weekdayShort())
        }
    val dates =
        if (upcoming.size > DELETE_DATES_SHOWN) {
            stringResource(R.string.w_routine_delete_dates_more, shown.joinToString(", "), upcoming.size - DELETE_DATES_SHOWN)
        } else {
            shown.joinToString(", ")
        }
    return stringResource(R.string.w_routine_delete_body, upcoming.size, dates)
}

private const val DELETE_DATES_SHOWN = 3

private class OverviewActions(
    val onBack: () -> Unit,
    val onNameChanged: (String) -> Unit,
    val onAddExercise: () -> Unit,
    val onSave: () -> Unit,
    val onDeleteRequested: () -> Unit,
    val onRetryLoad: () -> Unit,
    val onStartRoutine: ((Long) -> Unit)?,
    val onOpenSchedule: () -> Unit,
    val onLoadRecent: () -> Unit,
    val onOpenExercise: (Int) -> Unit,
    val onNoticeDismissed: () -> Unit,
    val onUndoRemove: () -> Unit,
    val onRemovedDismissed: () -> Unit,
    val onScheduledDismissed: () -> Unit,
)

@Composable
private fun RoutineOverview(
    uiState: RoutineEditorUiState,
    isOnline: Boolean,
    editable: Boolean,
    actions: OverviewActions,
) {
    val colors = GTheme.colors
    val exercises = uiState.draft.exercises
    val dimmed = !isOnline
    val nameRequester = remember { BringIntoViewRequester() }
    val rowRequesters = remember(exercises.size) { List(exercises.size) { BringIntoViewRequester() } }
    // 저장할 수 없는 입력이면 첫 오류가 있는 칸으로 스크롤한다(W3′-2 메모)
    LaunchedEffect(uiState.errors) {
        val first = uiState.errors.firstOrNull() ?: return@LaunchedEffect
        if (first.exerciseIndex >= 0) rowRequesters.getOrNull(first.exerciseIndex)?.bringIntoView() else nameRequester.bringIntoView()
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            GAppBar(
                title = stringResource(if (uiState.isNew) R.string.w_routine_new_title else R.string.routine_editor_title_edit),
                onBack = actions.onBack,
                action = {
                    if (!uiState.isNew && !uiState.loadFailed && !uiState.isLoading) {
                        DeleteAction(enabled = editable, onClick = actions.onDeleteRequested)
                    }
                },
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp),
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = FOOT_SPACE),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!isOnline) {
                    GOfflineBanner(
                        message =
                            stringResource(
                                if (uiState.isNew) R.string.w_routine_offline_banner_new else R.string.w_routine_offline_banner,
                            ),
                    )
                }
                when {
                    uiState.isLoading -> GText(stringResource(R.string.routine_loading), color = colors.muted)
                    uiState.loadFailed -> {
                        GText(stringResource(R.string.routine_notice_load_failed), color = colors.muted)
                        GButton(
                            text = stringResource(R.string.routine_retry_load),
                            onClick = actions.onRetryLoad,
                            modifier = Modifier.fillMaxWidth(),
                            tone = GButtonTone.Outline,
                        )
                    }
                    else -> {
                        GTextField(
                            value = uiState.draft.name,
                            onValueChange = actions.onNameChanged,
                            label = stringResource(R.string.routine_name_label),
                            placeholder = stringResource(R.string.w_routine_name_placeholder),
                            labelVisible = false,
                            isError = uiState.error(DraftField.NAME),
                            supportingText = if (uiState.error(DraftField.NAME)) stringResource(R.string.routine_name_error) else null,
                            enabled = editable,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewRequester(nameRequester)
                                    .then(if (dimmed) Modifier.alpha(DIMMED_ALPHA) else Modifier),
                        )
                        ScheduleCard(uiState, enabled = editable, dimmed = dimmed, onClick = actions.onOpenSchedule)
                        GNumberedHeadingRow(exercises)
                        ExercisesCard(uiState, editable, dimmed, rowRequesters, actions)
                        if (uiState.error(DraftField.EXERCISES)) ErrorLine(stringResource(R.string.routine_exercises_error))
                        if (exercises.isNotEmpty()) RecentCard(enabled = editable, dimmed = dimmed, onClick = actions.onLoadRecent)
                    }
                }
            }
        }
        BottomArea(uiState, isOnline, editable, actions, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun DeleteAction(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    GText(
        stringResource(R.string.routine_delete),
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 2.dp, vertical = 4.dp),
        style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
        color = if (enabled) GTheme.colors.danger else GTheme.colors.disabled,
    )
}

/** "일정" 줄. 다음 일정이 오늘이면 "오늘, 11월 4일(수)"로 적는다. 새 루틴은 저장한 뒤에 넣을 수 있다 */
@Composable
private fun ScheduleCard(
    uiState: RoutineEditorUiState,
    enabled: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    val next = uiState.upcomingDates.firstOrNull()
    val today = uiState.today
    LvCard(dimmed = dimmed) {
        when {
            uiState.isNew ->
                LvValueRow(
                    label = stringResource(R.string.w_routine_schedule_label),
                    value = stringResource(R.string.w_routine_schedule_after_save),
                    onClick = null,
                    enabled = false,
                    muteValue = true,
                )
            next == null ->
                LvValueRow(
                    label = stringResource(R.string.w_routine_schedule_label),
                    value = stringResource(R.string.w_routine_schedule_none),
                    onClick = onClick,
                    enabled = enabled,
                    muteValue = true,
                )
            else ->
                LvValueRow(
                    label = stringResource(R.string.w_routine_schedule_label),
                    value =
                        if (next == today) {
                            stringResource(R.string.w_routine_schedule_today, dateWithWeekday(next))
                        } else {
                            dateWithWeekday(next)
                        },
                    onClick = onClick,
                    enabled = enabled,
                )
        }
    }
}

@Composable
private fun GNumberedHeadingRow(exercises: List<RoutineExerciseDraft>) {
    SecHeading(
        number = stringResource(R.string.routine_section_exercises),
        title = stringResource(R.string.routine_section_count, exercises.size),
        trailing = {
            GText(
                stringResource(R.string.routine_section_sets, exercises.sumOf { it.targets.size }),
                style = t4Style(),
                color = GTheme.colors.muted,
            )
        },
    )
}

@Composable
private fun ExercisesCard(
    uiState: RoutineEditorUiState,
    editable: Boolean,
    dimmed: Boolean,
    requesters: List<BringIntoViewRequester>,
    actions: OverviewActions,
) {
    val colors = GTheme.colors
    val exercises = uiState.draft.exercises
    LvCard(dimmed = dimmed) {
        if (exercises.isEmpty()) {
            GText(
                stringResource(R.string.w_routine_exercises_empty),
                Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
                style = t4Style().copy(fontSize = 12.5.sp),
                color = colors.muted,
                textAlign = TextAlign.Center,
            )
        }
        exercises.forEachIndexed { index, exercise ->
            ExerciseRow(
                index = index,
                exercise = exercise,
                catalogExercise = uiState.catalog[exercise.exerciseId],
                errors = uiState.errors.filter { it.exerciseIndex == index },
                enabled = editable,
                modifier = Modifier.bringIntoViewRequester(requesters[index]),
                onClick = { actions.onOpenExercise(index) },
            )
        }
        LvLine(
            divided = exercises.isNotEmpty(),
            onClick = actions.onAddExercise,
            enabled = editable,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            val tint = if (editable) colors.primaryInk else colors.disabled
            GIcon("plus", null, tint = tint, size = 16.dp)
            GText(
                stringResource(R.string.routine_add_exercise),
                style = GTheme.typography.body.copy(fontSize = LV_TEXT_SIZE, fontWeight = FontWeight.SemiBold),
                color = tint,
            )
        }
    }
}

/** `.lv` 종목 줄: 번호(11px 800 진한 파랑), 이름(600)과 요약(11.5px 흐림), 오른쪽 "휴식/1분 30초"와 꺾쇠. 오류가 있으면 아래에 빨간 이유 */
@Composable
private fun ExerciseRow(
    index: Int,
    exercise: RoutineExerciseDraft,
    catalogExercise: Exercise?,
    errors: List<DraftError>,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val name = catalogExercise?.nameKo ?: stringResource(R.string.routine_exercise_discontinued)
    LvLine(
        divided = index > 0,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        height = 47.dp,
        onClickLabel = stringResource(R.string.routine_open_exercise, name),
    ) {
        GText(
            stringResource(R.string.routine_exercise_number, index + 1),
            Modifier.width(18.dp),
            style =
                GTheme.typography.caption
                    .copy(fontWeight = FontWeight.ExtraBold)
                    .gNum(),
            color = colors.primaryInk,
        )
        Column(Modifier.weight(1f)) {
            GText(
                name,
                style = GTheme.typography.body.copy(fontSize = LV_TEXT_SIZE, fontWeight = FontWeight.SemiBold, lineHeight = 17.5.sp),
                color = if (catalogExercise == null) colors.muted else colors.text,
            )
            GText(
                exerciseSummary(exercise),
                style = t4Style().copy(lineHeight = 15.sp).gNum(),
                color = colors.muted,
            )
            errors.firstOrNull()?.let { ErrorLine(errorMessage(it)) }
        }
        Column(horizontalAlignment = Alignment.End) {
            val restStyle = t4Style().copy(fontSize = 11.sp, lineHeight = 13.75.sp)
            GText(stringResource(R.string.routine_rest_label), style = restStyle, color = colors.muted, textAlign = TextAlign.End)
            GText(restText(exercise.restSeconds), style = restStyle, color = colors.muted, textAlign = TextAlign.End)
        }
        ChevronG()
    }
}

@Composable
private fun errorMessage(error: DraftError): String =
    stringResource(
        when (error.field) {
            DraftField.REST -> R.string.routine_rest_error
            DraftField.TARGETS -> R.string.routine_targets_error
            DraftField.WEIGHT -> R.string.routine_weight_error
            DraftField.REPS -> R.string.routine_reps_error
            DraftField.DURATION -> R.string.routine_duration_error
            DraftField.NAME -> R.string.routine_name_error
            DraftField.EXERCISES -> R.string.routine_exercises_error
        },
    ).let { message -> if (error.setIndex >= 0) stringResource(R.string.w_routine_set_error, error.setIndex + 1, message) else message }

/** "최근 기록 불러오기"(D51). 종목마다 마지막으로 한 운동의 무게로 채우고 저장은 하지 않는다 */
@Composable
private fun RecentCard(
    enabled: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    LvCard(dimmed = dimmed) {
        LvLine(divided = false, onClick = onClick, enabled = enabled) {
            GIcon("sync", null, tint = if (enabled) colors.primaryInk else colors.disabled, size = 16.dp)
            GText(
                stringResource(R.string.routine_load_recent),
                style = GTheme.typography.body.copy(fontSize = LV_TEXT_SIZE, fontWeight = FontWeight.SemiBold),
            )
            GText(
                stringResource(R.string.w_routine_recent_note),
                Modifier.weight(1f),
                style = t4Style(),
                color = colors.muted,
                maxLines = 1,
            )
            ChevronG()
        }
    }
}

/** 아래 알림(저장 실패, 종목 뺌·되돌리기, 일정 넣음)과 단추 줄 */
@Composable
private fun BottomArea(
    uiState: RoutineEditorUiState,
    isOnline: Boolean,
    editable: Boolean,
    actions: OverviewActions,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        EditorToast(uiState, actions, Modifier.padding(horizontal = 18.dp).padding(bottom = 4.dp))
        if (!uiState.loadFailed && !uiState.isLoading) {
            val routineId = uiState.routineId
            val showStart = actions.onStartRoutine != null && routineId != null
            val retry = uiState.notice == RoutineEditorNotice.CONNECTION || uiState.notice == RoutineEditorNotice.SAVE_FAILED
            GFootBar {
                if (showStart && routineId != null) {
                    // 수정이 있으면 먼저 저장한 뒤 시작한다. 연결이 없어도 저장된 루틴으로 시작할 수 있다(REQ-WORKOUT-20)
                    GButton(
                        text = stringResource(R.string.w_routine_start_now),
                        onClick = { actions.onStartRoutine?.invoke(routineId) },
                        modifier = Modifier.flex(1f),
                        enabled = !uiState.isSaving && !uiState.isDeleting && !uiState.isLoadingRecent,
                        tone = GButtonTone.Neutral,
                    )
                }
                GButton(
                    text =
                        stringResource(
                            when {
                                !isOnline && showStart -> R.string.w_routine_save_offline_short
                                !isOnline -> R.string.w_routine_save_offline
                                uiState.isSaving -> R.string.w_routine_saving
                                retry -> R.string.w_routine_save_retry
                                else -> R.string.w_routine_save
                            },
                        ),
                    onClick = actions.onSave,
                    modifier = Modifier.flex(if (showStart) 1.2f else 1f),
                    enabled = editable,
                )
            }
        }
    }
}

@Composable
private fun EditorToast(
    uiState: RoutineEditorUiState,
    actions: OverviewActions,
    modifier: Modifier,
) {
    val removed = uiState.removed
    val scheduled = uiState.scheduledDates
    val notice = uiState.notice
    when {
        notice != null && notice != RoutineEditorNotice.LOAD_FAILED -> {
            val info = notice.isInfo()
            // 안내는 잠깐 보이고 사라진다. 저장·삭제 실패는 다시 누를 때까지 남는다
            if (info) {
                LaunchedEffect(notice) {
                    delay(TOAST_MS)
                    actions.onNoticeDismissed()
                }
            }
            RoutineToast(
                title = stringResource(notice.title()),
                body = notice.body()?.let { stringResource(it) },
                error = !info,
                modifier = modifier,
                onClick = actions.onNoticeDismissed,
            )
        }
        removed != null -> {
            val name = uiState.catalog[removed.exercise.exerciseId]?.nameKo ?: stringResource(R.string.routine_exercise_discontinued)
            LaunchedEffect(removed) {
                delay(UNDO_MS)
                actions.onRemovedDismissed()
            }
            RoutineToast(
                title = stringResource(R.string.w_routine_removed, name.withObjectParticle()),
                actionLabel = stringResource(R.string.w_routine_undo),
                onAction = actions.onUndoRemove,
                modifier = modifier,
            )
        }
        scheduled != null -> {
            LaunchedEffect(scheduled) {
                delay(TOAST_MS)
                actions.onScheduledDismissed()
            }
            val label = datesLabel(scheduled) ?: stringResource(R.string.w_routine_dates_count, scheduled.size)
            RoutineToast(title = stringResource(R.string.w_routine_dates_done, label), modifier = modifier)
        }
        else -> Spacer(Modifier.width(0.dp))
    }
}

private const val TOAST_MS = 3_000L
private const val UNDO_MS = 5_000L

private fun RoutineEditorNotice.isInfo(): Boolean =
    this == RoutineEditorNotice.RECENT_LOADED ||
        this == RoutineEditorNotice.RECENT_NONE ||
        this == RoutineEditorNotice.RECENT_PHONE_ONLY ||
        this == RoutineEditorNotice.EXERCISE_MISSING

private fun RoutineEditorNotice.title(): Int =
    when (this) {
        RoutineEditorNotice.CONNECTION,
        RoutineEditorNotice.REJECTED,
        RoutineEditorNotice.EXERCISE_UNAVAILABLE,
        RoutineEditorNotice.SAVE_FAILED,
        -> R.string.w_routine_save_failed_title
        RoutineEditorNotice.DELETE_CONNECTION, RoutineEditorNotice.DELETE_FAILED -> R.string.w_routine_delete_failed_title
        RoutineEditorNotice.EXERCISE_MISSING -> R.string.routine_notice_exercise_missing
        RoutineEditorNotice.LOAD_FAILED -> R.string.routine_notice_load_failed
        RoutineEditorNotice.RECENT_LOADED -> R.string.w_routine_recent_loaded
        RoutineEditorNotice.RECENT_NONE -> R.string.routine_notice_recent_none
        RoutineEditorNotice.RECENT_FAILED -> R.string.routine_notice_recent_failed
        RoutineEditorNotice.RECENT_PHONE_ONLY -> R.string.routine_notice_recent_phone_only
    }

private fun RoutineEditorNotice.body(): Int? =
    when (this) {
        RoutineEditorNotice.CONNECTION -> R.string.w_routine_save_failed_connection
        RoutineEditorNotice.SAVE_FAILED -> R.string.w_routine_save_failed_other
        RoutineEditorNotice.REJECTED -> R.string.routine_notice_rejected
        RoutineEditorNotice.EXERCISE_UNAVAILABLE -> R.string.routine_notice_exercise_unavailable
        RoutineEditorNotice.DELETE_CONNECTION -> R.string.w_routine_delete_failed_connection
        RoutineEditorNotice.DELETE_FAILED -> R.string.w_routine_delete_failed_other
        else -> null
    }
