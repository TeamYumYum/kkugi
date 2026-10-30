package com.nyamnyam.feature.workout.ui.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiChipTabs
import com.nyamnyam.designsystem.component.KkugiIconButton
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbar
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.scheduleWindow
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 상태와 콜백만 받는 무상태 날짜별 일정 화면(규칙 screen-no-viewmodel-param, 시안 1판 1-2·1-3·2-1·2-2).
 * 한 날짜에 일정이 여럿일 수 있어 brandSolid 주 행동을 두지 않고 줄마다 small 버튼을 둔다(D03).
 * 예정·미수행 일정 줄을 누르면 옮기기·지우기, 오늘 이후 날짜에는 일정 추가가 있다. 옮기기 모드에서는 하단 확정 버튼만 주 행동이다(시안 S15P31E101-332 1판).
 */
@Composable
fun WorkoutScheduleScreen(
    uiState: WorkoutScheduleUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPreviousWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    onStartSchedule: (Long) -> Unit,
    onResumeSession: () -> Unit,
    modifier: Modifier = Modifier,
    onScheduleClick: (Long) -> Unit = {},
    onAddClick: () -> Unit = {},
    onRoutinePicked: (Long) -> Unit = {},
    onMoveClick: () -> Unit = {},
    onMoveConfirm: () -> Unit = {},
    onMoveCancel: () -> Unit = {},
    onDeleteClick: () -> Unit = {},
    onDeleteConfirm: () -> Unit = {},
    onSheetDismissed: () -> Unit = {},
    onNoticeDismissed: () -> Unit = {},
    onFinishSession: (clientId: String) -> Unit = {},
    onCancelSession: (clientId: String) -> Unit = {},
) {
    val spacing = KkugiTheme.spacing
    val moving = uiState.moving
    // 진행 중 행의 "이어 하기"가 연 선택 시트의 세션 ID. null이면 닫혀 있다(S15P31E101-365 결정 6).
    // 이름과 대상은 매번 지금 목록에서 찾고, 그 세션이 더는 진행 중이 아니면 시트를 그리지 않는다(리뷰 F1)
    var activeChoice by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(
            title = stringResource(if (moving != null) R.string.schedule_move else R.string.schedule_title),
            onBack = if (moving != null) onMoveCancel else onBack,
            actions = {
                if (moving == null && !uiState.isRefreshing) {
                    KkugiAppBarTextAction(text = stringResource(R.string.schedule_refresh), onClick = onRefresh)
                }
            },
        )
        if (moving != null) {
            KkugiCallout(
                title = moving.routineName ?: stringResource(R.string.schedule_routine_missing),
                text = stringResource(R.string.schedule_move_guide, MONTH_DAY_FORMAT.format(moving.from)),
                tone = KkugiCalloutTone.Informative,
                modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
            )
        }
        WeekHeader(uiState, onPreviousWeek, onNextWeek)
        val dates = uiState.weekDates
        KkugiChipTabs(
            tabs = dates.map { CHIP_FORMAT.format(it) },
            selectedIndex = dates.indexOf(uiState.selectedDate).coerceAtLeast(0),
            onSelect = { onDateSelected(dates[it]) },
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item {
                    val day = DAY_FORMAT.format(uiState.selectedDate)
                    KkugiSectionHeader(
                        title = if (uiState.selectedDate == uiState.today) stringResource(R.string.schedule_day_header_today, day) else day,
                    )
                }
                val shown = uiState.visibleItems
                when {
                    shown.isNotEmpty() ->
                        items(shown, key = { it.scheduleId }) { item ->
                            val editable = moving == null && !uiState.isSubmitting && item.canEdit
                            ScheduleRow(
                                item = item,
                                // 쓰기 중에는 시작도 막는다. 지우는 일정으로 운동을 시작하지 않게 한다(리뷰 F1)
                                actionsEnabled = moving == null && !uiState.isSubmitting,
                                onClick = if (editable) ({ onScheduleClick(item.scheduleId) }) else null,
                                onStartSchedule = onStartSchedule,
                                onResumeSession = { activeChoice = item.sessionClientId },
                            )
                        }
                    uiState.isDateLoading || uiState.isRefreshing -> item { LoadingRow() }
                    else -> item { EmptyDay(onAdd = if (uiState.canAdd) onAddClick else null) }
                }
                if (shown.isNotEmpty() && uiState.canAdd) {
                    item {
                        KkugiButton(
                            text = stringResource(R.string.schedule_add),
                            onClick = onAddClick,
                            size = KkugiButtonSize.Medium,
                            variant = KkugiButtonVariant.NeutralOutline,
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
                        )
                    }
                }
            }
            val notice = uiState.notice
            if (notice != null) {
                KkugiSnackbar(
                    message = stringResource(notice.message()),
                    actionLabel =
                        stringResource(
                            if (notice == ScheduleNotice.CREATE_UNCONFIRMED) R.string.schedule_refresh else R.string.schedule_notice_close,
                        ),
                    onAction = {
                        onNoticeDismissed()
                        if (notice == ScheduleNotice.CREATE_UNCONFIRMED) onRefresh()
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.globalGutter),
                )
            } else if (uiState.refreshFailed) {
                KkugiSnackbar(
                    message = stringResource(R.string.schedule_refresh_failed),
                    actionLabel = stringResource(R.string.schedule_retry),
                    onAction = onRefresh,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.globalGutter),
                )
            }
        }
        if (moving != null) {
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                KkugiButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = onMoveCancel,
                    variant = KkugiButtonVariant.NeutralWeak,
                )
                KkugiButton(
                    text = stringResource(R.string.schedule_move_confirm, MONTH_DAY_FORMAT.format(uiState.selectedDate)),
                    onClick = onMoveConfirm,
                    enabled = uiState.canConfirmMove,
                    loading = uiState.isSubmitting,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    uiState.sheet?.let { sheet ->
        ScheduleSheetHost(
            sheet = sheet,
            isSubmitting = uiState.isSubmitting,
            onDismiss = onSheetDismissed,
            onMoveClick = onMoveClick,
            onDeleteClick = onDeleteClick,
            onDeleteConfirm = onDeleteConfirm,
            onRoutinePicked = onRoutinePicked,
        )
    }
    val choice = uiState.items.find { it.status == ScheduleStatus.IN_PROGRESS && it.sessionClientId == activeChoice }
    val choiceId = choice?.sessionClientId
    if (choice != null && choiceId != null) {
        ActiveSessionSheet(
            routineName = choice.routineName ?: stringResource(R.string.schedule_routine_missing),
            onDismiss = { activeChoice = null },
            onResume = onResumeSession,
            onFinish = { onFinishSession(choiceId) },
            onCancel = { onCancelSession(choiceId) },
        )
    }
}

/** 진행 중 운동의 이어 하기·끝내기·취소(REQ-WORKOUT-17, S15P31E101-365 시안 2-2). 고르면 시트를 닫고 운동 화면으로 간다 */
@Composable
private fun ActiveSessionSheet(
    routineName: String,
    onDismiss: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit,
) {
    KkugiBottomSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.workout_active_title),
        description = routineName,
        footer = {
            KkugiButton(
                text = stringResource(R.string.workout_resume),
                onClick = {
                    onDismiss()
                    onResume()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            KkugiButton(
                text = stringResource(R.string.session_finish_workout),
                onClick = {
                    onDismiss()
                    onFinish()
                },
                size = KkugiButtonSize.Medium,
                variant = KkugiButtonVariant.NeutralWeak,
                modifier = Modifier.fillMaxWidth(),
            )
            KkugiButton(
                text = stringResource(R.string.workout_cancel),
                onClick = {
                    onDismiss()
                    onCancel()
                },
                size = KkugiButtonSize.Medium,
                variant = KkugiButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {}
}

private fun ScheduleNotice.message(): Int =
    when (this) {
        ScheduleNotice.OFFLINE -> R.string.schedule_notice_offline
        ScheduleNotice.CREATE_UNCONFIRMED -> R.string.schedule_notice_create_unconfirmed
        ScheduleNotice.INVALID_DATE -> R.string.schedule_notice_invalid_date
        ScheduleNotice.ROUTINE_GONE -> R.string.schedule_notice_routine_gone
        ScheduleNotice.SCHEDULE_GONE -> R.string.schedule_notice_schedule_gone
        ScheduleNotice.COMPLETED -> R.string.schedule_notice_completed
        ScheduleNotice.FAILED -> R.string.schedule_notice_failed
    }

@Composable
private fun WeekHeader(
    uiState: WorkoutScheduleUiState,
    onPreviousWeek: () -> Unit,
    onNextWeek: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = KkugiTheme.spacing.x1), verticalAlignment = Alignment.CenterVertically) {
        KkugiIconButton(
            icon = KkugiIcons.chevronLeft,
            contentDescription = stringResource(R.string.schedule_previous_week),
            onClick = onPreviousWeek,
            enabled = uiState.canGoPrevious,
        )
        Text(
            text =
                stringResource(
                    R.string.schedule_week_range,
                    MONTH_DAY_FORMAT.format(uiState.weekStart),
                    MONTH_DAY_FORMAT.format(uiState.weekDates.last()),
                ),
            style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        KkugiIconButton(
            icon = KkugiIcons.chevronRight,
            contentDescription = stringResource(R.string.schedule_next_week),
            onClick = onNextWeek,
            enabled = uiState.canGoNext,
        )
    }
}

@Composable
private fun ScheduleRow(
    item: ScheduleItem,
    actionsEnabled: Boolean,
    onClick: (() -> Unit)?,
    onStartSchedule: (Long) -> Unit,
    onResumeSession: () -> Unit,
) {
    val performedOn = item.performedOn
    KkugiListItem(
        title = item.routineName ?: stringResource(R.string.schedule_routine_missing),
        detail =
            when {
                performedOn != null && item.status == ScheduleStatus.COMPLETED ->
                    stringResource(R.string.schedule_performed_on, MONTH_DAY_FORMAT.format(performedOn))
                item.routineName == null -> stringResource(R.string.schedule_routine_missing_detail)
                else -> stringResource(R.string.schedule_routine_summary, item.exerciseCount, item.setCount)
            },
        suffix = {
            Row(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2), verticalAlignment = Alignment.CenterVertically) {
                when (item.status) {
                    ScheduleStatus.MISSED -> KkugiBadge(stringResource(R.string.schedule_status_missed), tone = KkugiBadgeTone.Warning)
                    ScheduleStatus.IN_PROGRESS ->
                        KkugiBadge(stringResource(R.string.schedule_status_in_progress), tone = KkugiBadgeTone.Brand)
                    ScheduleStatus.COMPLETED ->
                        KkugiBadge(stringResource(R.string.schedule_status_completed), tone = KkugiBadgeTone.Positive)
                    ScheduleStatus.PLANNED -> Unit
                }
                val action =
                    when {
                        item.status == ScheduleStatus.IN_PROGRESS -> R.string.schedule_resume to onResumeSession
                        !item.canStart -> null
                        item.status == ScheduleStatus.MISSED -> R.string.schedule_start_late to { onStartSchedule(item.scheduleId) }
                        else -> R.string.schedule_start to { onStartSchedule(item.scheduleId) }
                    }
                action?.let { (label, onClick) ->
                    val text = stringResource(label)
                    val description = "${item.routineName ?: ""} $text".trim()
                    KkugiButton(
                        text = text,
                        onClick = onClick,
                        size = KkugiButtonSize.Small,
                        variant = KkugiButtonVariant.NeutralWeak,
                        enabled = actionsEnabled,
                        modifier = Modifier.semantics { contentDescription = description },
                    )
                }
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun LoadingRow() {
    Column(
        modifier = Modifier.padding(horizontal = KkugiTheme.spacing.globalGutter, vertical = KkugiTheme.spacing.x3),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KkugiSkeleton(modifier = Modifier.width(120.dp).height(20.dp))
        KkugiSkeleton(modifier = Modifier.width(80.dp).height(16.dp))
    }
}

/** 빈 상태: 1.5 점선 빈 칸과 한 줄 안내. 오늘 이후 날짜면 "일정 추가" 버튼 하나를 둔다(D49) */
@Composable
private fun EmptyDay(onAdd: (() -> Unit)?) {
    val stroke = KkugiTheme.colors.strokeNeutralWeak
    val radius = KkugiTheme.radius.r4
    Box(
        modifier =
            Modifier
                .padding(horizontal = KkugiTheme.spacing.globalGutter, vertical = KkugiTheme.spacing.x3)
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
                }.padding(horizontal = KkugiTheme.spacing.x4, vertical = KkugiTheme.spacing.x6),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3)) {
            Text(
                text = stringResource(R.string.schedule_empty_day),
                style = KkugiTheme.typography.t5,
                color = KkugiTheme.colors.fgNeutralMuted,
            )
            if (onAdd != null) {
                KkugiButton(
                    text = stringResource(R.string.schedule_add),
                    onClick = onAdd,
                    size = KkugiButtonSize.Medium,
                    variant = KkugiButtonVariant.NeutralOutline,
                )
            }
        }
    }
}

private val CHIP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("E d", Locale.KOREAN)
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)
internal val MONTH_DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

@Preview(showBackground = true)
@Composable
private fun WorkoutSchedulePreview() {
    val today = LocalDate.of(2026, 10, 28)
    KkugiTheme {
        WorkoutScheduleScreen(
            uiState =
                WorkoutScheduleUiState(
                    today = today,
                    weekStart = LocalDate.of(2026, 10, 26),
                    selectedDate = today,
                    window = scheduleWindow(today),
                    items =
                        listOf(
                            ScheduleItem(1, "상체 A", 3, 9, ScheduleStatus.PLANNED, null),
                            ScheduleItem(2, "하체", 2, 6, ScheduleStatus.IN_PROGRESS, null),
                            ScheduleItem(3, "코어 마무리", 2, 4, ScheduleStatus.COMPLETED, LocalDate.of(2026, 10, 28)),
                            ScheduleItem(4, null, 0, 0, ScheduleStatus.MISSED, null),
                        ),
                    itemsDate = today,
                ),
            onBack = {},
            onRefresh = {},
            onPreviousWeek = {},
            onNextWeek = {},
            onDateSelected = {},
            onStartSchedule = {},
            onResumeSession = {},
        )
    }
}
