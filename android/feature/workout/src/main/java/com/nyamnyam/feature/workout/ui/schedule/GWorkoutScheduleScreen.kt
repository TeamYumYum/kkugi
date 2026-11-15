package com.nyamnyam.feature.workout.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiSnackbar
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.ui.recordlist.recordDuration
import com.nyamnyam.feature.workout.ui.workouthome.FButton
import com.nyamnyam.feature.workout.ui.workouthome.TabCard
import com.nyamnyam.feature.workout.ui.workouthome.t3
import com.nyamnyam.feature.workout.ui.workouthome.t4
import com.nyamnyam.feature.workout.ui.workouthome.tabText
import com.nyamnyam.feature.workout.ui.workoutstart.PendingStart
import com.nyamnyam.feature.workout.ui.workoutstart.SecondWorkoutSheet
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 일정 화면의 콜백 묶음. 화면은 상태와 이 콜백만 받는다(규칙 screen-no-viewmodel-param).
 *
 * @property onOpenRecords 오른쪽 위 "기록 목록". 운동 기록 목록(W10)으로 간다(시안 W22b 메모)
 * @property onOpenRecord 끝낸 일정 줄(이 폰의 기록)과 일정 없이 한 운동 줄. 세션 ID와 서버 ID(모르면 null)로 기록 상세를 연다
 * @property onCreateRoutine W23에서 루틴이 없을 때의 "직접 만들기"
 * @property onSaveAndStart W27 "저장하고 … 시작"
 * @property onDiscardAndStart W27 "버리고 … 시작"
 */
data class WorkoutScheduleActions(
    val onBack: () -> Unit = {},
    val onOpenRecords: () -> Unit = {},
    val onOpenRecord: (clientId: String, serverId: Long?) -> Unit = { _, _ -> },
    val onPreviousMonth: () -> Unit = {},
    val onNextMonth: () -> Unit = {},
    val onDateSelected: (LocalDate) -> Unit = {},
    val onStartSchedule: (Long) -> Unit = {},
    val onResumeSession: () -> Unit = {},
    val onFinishSession: (clientId: String) -> Unit = {},
    val onCancelSession: (clientId: String) -> Unit = {},
    val onSaveAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    val onDiscardAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    val onCreateRoutine: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onScheduleClick: (Long) -> Unit = {},
    val onAddClick: () -> Unit = {},
    val onRoutinePicked: (Long) -> Unit = {},
    val onAddConfirm: () -> Unit = {},
    val onMoveClick: () -> Unit = {},
    val onMoveDateSelected: (LocalDate) -> Unit = {},
    val onMoveConfirm: () -> Unit = {},
    val onDeleteClick: () -> Unit = {},
    val onDeleteConfirm: () -> Unit = {},
    val onSheetDismissed: () -> Unit = {},
    val onNoticeDismissed: () -> Unit = {},
)

/**
 * 한 달 일정 화면(시안 W22b). 운동 탭 오른쪽 위 달력으로 연다. 날짜 아래 점은 분홍 점이 한 운동(끝낸 일정과 일정 없이 한 운동),
 * 분홍 테두리가 예정 일정, 회색 점이 하지 않은 일정이다. 날짜를 누르면 아래에 그날 일정과 일정 없이 한 운동이 나오고,
 * 오늘 이후 날짜에만 "루틴 넣기"(W23)가 보인다(D49).
 * 하지 않은 일정을 누르면 W24, 예정 일정을 누르면 시작·옮기기·지우기 시트가 열리고, 옮기기는 W25다.
 *
 * @param now W27의 "운동 N분째"를 계산할 현재 시각
 */
@Composable
fun GWorkoutScheduleScreen(
    uiState: WorkoutScheduleUiState,
    actions: WorkoutScheduleActions,
    now: Instant,
    modifier: Modifier = Modifier,
) {
    // 진행 중 행이 연 선택 시트의 세션 ID(S15P31E101-365 결정 6). 그 세션이 더는 진행 중이 아니면 시트를 그리지 않는다(리뷰 F1)
    var activeChoice by rememberSaveable { mutableStateOf<String?>(null) }
    // W27을 연 일정 ID
    var secondStart by rememberSaveable { mutableStateOf<Long?>(null) }
    val start: (ScheduleItem) -> Unit = { item ->
        val active = uiState.active
        when {
            active == null -> actions.onStartSchedule(item.scheduleId)
            active.scheduleId == item.scheduleId -> actions.onResumeSession()
            else -> secondStart = item.scheduleId
        }
    }
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = GTheme.spacing.xlarge),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GAppBar(
                title = stringResource(R.string.w_tab_schedule_title),
                onBack = actions.onBack,
                action = {
                    GText(
                        stringResource(R.string.w_tab_records),
                        Modifier.clickable(role = Role.Button, onClick = actions.onOpenRecords).padding(vertical = 6.dp),
                        style = tabText(12.5f, FontWeight.SemiBold),
                        color = GTheme.colors.primaryInk,
                        maxLines = 1,
                    )
                },
            )
            MonthHeader(uiState, actions)
            TabCard(padding = 8.dp, verticalPadding = 8.dp, gap = 4.dp) {
                MonthGrid(uiState, actions.onDateSelected)
                Legend()
            }
            DayHeader(uiState)
            DayList(uiState, actions, onActive = { activeChoice = it })
            if (uiState.canAdd) {
                FButton(
                    stringResource(R.string.w_tab_add_to_date, MONTH_DAY.format(uiState.selectedDate)),
                    actions.onAddClick,
                    enabled = !uiState.isSubmitting,
                )
            }
        }
        Notice(uiState, actions, Modifier.align(Alignment.BottomCenter))
    }
    uiState.sheet?.let { sheet ->
        ScheduleSheets(sheet, uiState, actions, start)
    }
    val choice = uiState.items.find { it.status == ScheduleStatus.IN_PROGRESS && it.sessionClientId == activeChoice }
    val choiceId = choice?.sessionClientId
    if (choice != null && choiceId != null) {
        ActiveScheduleSheet(
            routineName = choice.routineName ?: stringResource(R.string.schedule_routine_missing),
            onDismiss = { activeChoice = null },
            onResume = actions.onResumeSession,
            onFinish = { actions.onFinishSession(choiceId) },
            onCancel = { actions.onCancelSession(choiceId) },
        )
    }
    val active = uiState.active
    val target = uiState.items.find { it.scheduleId == secondStart }
    if (active != null && target != null) {
        SecondWorkoutSheet(
            active = active,
            newName = target.routineName ?: stringResource(R.string.schedule_routine_missing),
            now = now,
            onResume = actions.onResumeSession,
            onSaveAndStart = { actions.onSaveAndStart(active.clientId, PendingStart.Schedule(target.scheduleId)) },
            onDiscardAndStart = { actions.onDiscardAndStart(active.clientId, PendingStart.Schedule(target.scheduleId)) },
            onDismiss = { secondStart = null },
        )
    }
}

/** "‹ 2026년 10월 ›": 가운데 정렬, 간격 14, 16px 700, 화살표 16 #495057 */
@Composable
private fun MonthHeader(
    state: WorkoutScheduleUiState,
    actions: WorkoutScheduleActions,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArrowButton("back", stringResource(R.string.w_tab_prev_month), state.canGoPrevious, actions.onPreviousMonth)
        GText(
            MONTH_TITLE.format(state.month),
            Modifier.semantics { heading() },
            style = tabText(16f, FontWeight.Bold),
            maxLines = 1,
        )
        ArrowButton("chev", stringResource(R.string.w_tab_next_month), state.canGoNext, actions.onNextMonth)
    }
}

@Composable
private fun ArrowButton(
    icon: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, null, tint = if (enabled) SUBTLE else DISABLED_DAY, size = 16.dp)
    }
}

/**
 * `.fcal`: 7열, 요일 줄(10.5px 회색, 높이 20), 날짜 칸 높이 34·모서리 10. 날짜는 12.5px 500 #495057이고
 * 오늘은 진한 파랑 700, 고른 날은 #E7ECF2 바탕에 진한 글자다. 아래 4px 점은 일정마다 하나다
 */
@Composable
private fun MonthGrid(
    state: WorkoutScheduleUiState,
    onDateSelected: (LocalDate) -> Unit,
) {
    WeekdayRow()
    val first = state.month.atDay(1)
    val lead = first.dayOfWeek.value - 1
    val cells: List<LocalDate?> = List(lead) { null } + (1..state.month.lengthOfMonth()).map { state.month.atDay(it) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        cells.chunked(DAYS).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(Modifier.weight(1f)) {
                        if (date != null) {
                            DayCell(
                                date = date,
                                today = date == state.today,
                                selected = date == state.selectedDate,
                                marks = state.marks[date].orEmpty(),
                                onClick = { onDateSelected(date) },
                            )
                        }
                    }
                }
                repeat(DAYS - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun WeekdayRow() {
    Row(Modifier.fillMaxWidth()) {
        WEEKDAYS.forEach { day ->
            Box(Modifier.weight(1f).height(20.dp), contentAlignment = Alignment.Center) {
                GText(day, style = tabText(10.5f), color = GTheme.colors.muted)
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    today: Boolean,
    selected: Boolean,
    marks: List<ScheduleStatus>,
    onClick: () -> Unit,
) {
    val description = DAY_DESCRIPTION.format(date)
    Column(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) SELECTED_DAY else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                this.selected = selected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        GText(
            date.dayOfMonth.toString(),
            style = tabText(12.5f, if (today || selected) FontWeight.Bold else FontWeight.Medium).copy(fontFeatureSettings = "tnum"),
            color =
                when {
                    today -> GTheme.colors.primaryInk
                    selected -> GTheme.colors.text
                    else -> SUBTLE
                },
        )
        Row(Modifier.height(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            marks.take(MAX_DOTS).forEach { Dot(it, 4) }
        }
    }
}

/** 일정 점: 완료는 분홍 점, 예정·진행 중은 분홍 테두리(1.5), 하지 않음은 회색 점 */
@Composable
private fun Dot(
    status: ScheduleStatus,
    size: Int,
    ringColor: Color = PINK_DOT,
) {
    val modifier = Modifier.size(size.dp).clip(CircleShape)
    when (status) {
        ScheduleStatus.COMPLETED -> Box(modifier.background(PINK_DOT))
        ScheduleStatus.MISSED -> Box(modifier.background(MISSED_DOT))
        ScheduleStatus.PLANNED, ScheduleStatus.IN_PROGRESS -> Box(modifier.border(RING.dp, ringColor, CircleShape))
    }
}

@Composable
private fun Legend() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            ScheduleStatus.COMPLETED to R.string.w_tab_legend_done,
            ScheduleStatus.PLANNED to R.string.w_tab_legend_planned,
            ScheduleStatus.MISSED to R.string.w_tab_legend_missed,
        ).forEach { (status, label) ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(status, 6)
                GText(stringResource(label), style = t4(), color = GTheme.colors.muted)
            }
        }
    }
}

/** "10월 30일 금요일" 14px 700 … 오른쪽 `.t4` "일정 1개"(지난 날짜는 "지난 일정") */
@Composable
private fun DayHeader(state: WorkoutScheduleUiState) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GText(
            DAY_TITLE.format(state.selectedDate),
            Modifier.weight(1f).semantics { heading() },
            style = tabText(14f, FontWeight.Bold),
        )
        val count = state.visibleItems.size
        if (count > 0) {
            GText(
                if (state.selectedDate < state.today) {
                    stringResource(R.string.w_tab_past_schedule)
                } else {
                    stringResource(R.string.w_tab_schedule_count, count)
                },
                style = t4(),
                color = GTheme.colors.muted,
            )
        }
    }
}

/**
 * `.card.gl`: 일정마다 왼쪽 6×28 색 막대, 이름 14px 700과 `.t4` 요약, 상태 칩, 회색 꺾쇠 13.
 * 일정 줄 아래에 일정 없이 한 운동과 예정일과 다른 날 한 일정 기록을 같은 모양(분홍 막대, "완료")으로 잇고, 누르면 기록 상세를 연다
 */
@Composable
private fun DayList(
    state: WorkoutScheduleUiState,
    actions: WorkoutScheduleActions,
    onActive: (String) -> Unit,
) {
    val items = state.visibleItems
    val records = state.visibleRecords
    if (items.isEmpty() && records.isEmpty()) {
        TabCard(padding = 14.dp, verticalPadding = 14.dp) {
            GText(
                stringResource(if (state.isDateLoading) R.string.w_tab_loading else R.string.schedule_empty_day),
                style = t3(FontWeight.Normal),
                color = GTheme.colors.muted,
            )
        }
        return
    }
    TabCard(padding = 14.dp, verticalPadding = 0.dp, gap = 0.dp) {
        items.forEachIndexed { index, item ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
            val clientId = item.sessionClientId
            val onClick: (() -> Unit)? =
                when {
                    state.isSubmitting -> null
                    item.canEdit -> ({ actions.onScheduleClick(item.scheduleId) })
                    item.status == ScheduleStatus.IN_PROGRESS && clientId != null -> ({ onActive(clientId) })
                    item.status == ScheduleStatus.COMPLETED && clientId != null -> (
                        {
                            actions.onOpenRecord(
                                clientId,
                                item.sessionServerId,
                            )
                        }
                    )
                    else -> null
                }
            ScheduleRow(item, state.selectedDate, onClick)
        }
        records.forEachIndexed { index, record ->
            if (items.isNotEmpty() || index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
            RecordRow(record) { actions.onOpenRecord(record.clientId, record.serverId) }
        }
    }
}

/**
 * 따로 보이는 기록 한 줄: 분홍 막대, 루틴 이름(없으면 "자유 운동")과 "52분 · 5종목", "완료" 칩, 꺾쇠.
 * 예정일과 다른 날 한 일정 기록은 "10월 24일 일정 · 52분 · 5종목"으로 예정일을 함께 적는다(REQ-WORKOUT-03)
 */
@Composable
private fun RecordRow(
    record: DayRecord,
    onClick: () -> Unit,
) {
    val name = record.routineName ?: stringResource(R.string.workout_free_title)
    val summary = stringResource(R.string.record_row_detail, recordDuration(record.startedAt, record.endedAt), record.exerciseCount)
    val scheduledDate = record.scheduledDate
    val detail =
        if (scheduledDate !=
            null
        ) {
            stringResource(R.string.w_tab_record_scheduled_for, MONTH_DAY.format(scheduledDate), summary)
        } else {
            summary
        }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(6.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(ScheduleStatus.COMPLETED.barColor()),
        )
        Column(Modifier.weight(1f)) {
            GText(name, style = tabText(14f, FontWeight.Bold), maxLines = 1)
            GText(detail, style = t4(), color = GTheme.colors.muted, maxLines = 1)
        }
        StatusChip(ScheduleStatus.COMPLETED)
        GIcon("chev", null, tint = CHEV_GRAY, size = 13.dp)
    }
}

/** 일정 한 줄. 끝낸 일정은 수행일을 적고, 예정일([date])과 다른 날 했으면 "10월 26일에 했어요"다(REQ-WORKOUT-03) */
@Composable
private fun ScheduleRow(
    item: ScheduleItem,
    date: LocalDate,
    onClick: (() -> Unit)?,
) {
    val name = item.routineName ?: stringResource(R.string.schedule_routine_missing)
    val performedOn = item.performedOn
    val detail =
        when {
            performedOn != null && item.status == ScheduleStatus.COMPLETED && performedOn != date ->
                stringResource(R.string.w_tab_done_on_other_day, MONTH_DAY.format(performedOn))
            performedOn != null && item.status == ScheduleStatus.COMPLETED ->
                stringResource(R.string.schedule_performed_on, MONTH_DAY.format(performedOn))
            item.routineName == null -> stringResource(R.string.schedule_routine_missing_detail)
            else -> stringResource(R.string.schedule_routine_summary, item.exerciseCount, item.setCount)
        }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(6.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(item.status.barColor()),
        )
        Column(Modifier.weight(1f)) {
            GText(name, style = tabText(14f, FontWeight.Bold), maxLines = 1)
            GText(detail, style = t4(), color = GTheme.colors.muted, maxLines = 1)
        }
        StatusChip(item.status)
        if (onClick != null) GIcon("chev", null, tint = CHEV_GRAY, size = 13.dp)
    }
}

/** `kwc(t, bg, col)`: 10.5px 600 알약, 안쪽 1·7 */
@Composable
internal fun StatusChip(status: ScheduleStatus) {
    val (label, background, color) =
        when (status) {
            ScheduleStatus.COMPLETED -> Triple(R.string.w_tab_legend_done, GTheme.colors.pinkSoft, PLANNED_INK)
            ScheduleStatus.IN_PROGRESS -> Triple(R.string.w_tab_status_in_progress, GTheme.colors.primarySoft, GTheme.colors.primaryInk)
            ScheduleStatus.PLANNED -> Triple(R.string.w_tab_legend_planned, GTheme.colors.pinkSoft, PLANNED_INK)
            ScheduleStatus.MISSED -> Triple(R.string.w_tab_legend_missed, GTheme.colors.neutral, GTheme.colors.muted)
        }
    Chip(stringResource(label), background, color)
}

@Composable
internal fun Chip(
    text: String,
    background: Color,
    color: Color,
) {
    GText(
        text,
        Modifier.clip(CircleShape).background(background).padding(horizontal = 7.dp, vertical = 1.dp),
        style = tabText(10.5f, FontWeight.SemiBold),
        color = color,
        maxLines = 1,
    )
}

@Composable
private fun Notice(
    state: WorkoutScheduleUiState,
    actions: WorkoutScheduleActions,
    modifier: Modifier,
) {
    val notice = state.notice
    if (notice != null) {
        KkugiSnackbar(
            message = stringResource(notice.message()),
            actionLabel =
                stringResource(
                    if (notice == ScheduleNotice.CREATE_UNCONFIRMED) R.string.schedule_refresh else R.string.schedule_notice_close,
                ),
            onAction = {
                actions.onNoticeDismissed()
                if (notice == ScheduleNotice.CREATE_UNCONFIRMED) actions.onRefresh()
            },
            modifier = modifier.padding(GTheme.spacing.gutter),
        )
    } else if (state.refreshFailed) {
        KkugiSnackbar(
            message = stringResource(R.string.schedule_refresh_failed),
            actionLabel = stringResource(R.string.schedule_retry),
            onAction = actions.onRefresh,
            modifier = modifier.padding(GTheme.spacing.gutter),
        )
    }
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

private fun ScheduleStatus.barColor(): Color =
    when (this) {
        ScheduleStatus.PLANNED -> PLANNED_BAR
        ScheduleStatus.MISSED -> MISSED_BAR
        ScheduleStatus.COMPLETED -> PINK_DOT
        ScheduleStatus.IN_PROGRESS -> IN_PROGRESS_BAR
    }

private const val DAYS = 7
private const val MAX_DOTS = 3
private const val RING = 1.5f
private val WEEKDAYS = listOf("월", "화", "수", "목", "금", "토", "일")

internal val MONTH_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy년 M월", Locale.KOREAN)
internal val MONTH_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
internal val MONTH_DAY_WEEK: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN)
internal val DAY_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)
private val DAY_DESCRIPTION: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)

/** 날짜 #495057 */
internal val SUBTLE = Color(0xFF495057)

/** 고른 날 바탕 #E7ECF2 */
internal val SELECTED_DAY = Color(0xFFE7ECF2)

/** 지난 날짜·꺼진 화살표 #D5DAE0 */
internal val DISABLED_DAY = Color(0xFFD5DAE0)

/** 분홍 점 #FF7E9D */
internal val PINK_DOT = Color(0xFFFF7E9D)

/** 하지 않음 점 #ADB5BD */
internal val MISSED_DOT = Color(0xFFADB5BD)

/** 완료·예정 칩 글자 #C2476A. 완료 표시는 운동 색(분홍)으로 달력 점과 맞춘다(S15P31E101-705) */
private val PLANNED_INK = Color(0xFFC2476A)

/** 일정 줄 막대: 예정 #FFB3C6, 하지 않음 #CED4DA, 진행 중 #5AA5F0 */
private val PLANNED_BAR = Color(0xFFFFB3C6)
private val MISSED_BAR = Color(0xFFCED4DA)
private val IN_PROGRESS_BAR = Color(0xFF5AA5F0)

/** `chevG` #ADB5BD */
private val CHEV_GRAY = Color(0xFFADB5BD)
