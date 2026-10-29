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
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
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
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(
            title = stringResource(R.string.schedule_title),
            onBack = onBack,
            actions = {
                if (!uiState.isRefreshing) KkugiAppBarTextAction(text = stringResource(R.string.schedule_refresh), onClick = onRefresh)
            },
        )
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
                            ScheduleRow(item, onStartSchedule, onResumeSession)
                        }
                    uiState.isDateLoading || uiState.isRefreshing -> item { LoadingRow() }
                    else -> item { EmptyDay() }
                }
            }
            if (uiState.refreshFailed) {
                KkugiSnackbar(
                    message = stringResource(R.string.schedule_refresh_failed),
                    actionLabel = stringResource(R.string.schedule_retry),
                    onAction = onRefresh,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.globalGutter),
                )
            }
        }
    }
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
                        modifier = Modifier.semantics { contentDescription = description },
                    )
                }
            }
        },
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

/** 빈 상태: 1.5 점선 빈 칸과 한 줄 안내. 일정 만들기는 범위 밖이라 버튼을 두지 않는다(플랜 Q1) */
@Composable
private fun EmptyDay() {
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
        Text(text = stringResource(R.string.schedule_empty_day), style = KkugiTheme.typography.t5, color = KkugiTheme.colors.fgNeutralMuted)
    }
}

private val CHIP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("E d", Locale.KOREAN)
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)
private val MONTH_DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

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
