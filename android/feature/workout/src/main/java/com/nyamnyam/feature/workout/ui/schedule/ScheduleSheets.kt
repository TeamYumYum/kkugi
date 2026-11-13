package com.nyamnyam.feature.workout.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.ui.workouthome.CARD_RADIUS
import com.nyamnyam.feature.workout.ui.workouthome.PlayTriangle
import com.nyamnyam.feature.workout.ui.workouthome.SHEET_BOX
import com.nyamnyam.feature.workout.ui.workouthome.SheetKkugiHeader
import com.nyamnyam.feature.workout.ui.workouthome.SheetTitle
import com.nyamnyam.feature.workout.ui.workouthome.TextAction
import com.nyamnyam.feature.workout.ui.workouthome.t3
import com.nyamnyam.feature.workout.ui.workouthome.t4
import com.nyamnyam.feature.workout.ui.workouthome.tabText
import java.time.LocalDate

/** 일정 화면의 시트와 대화상자(시안 W23·W24·W25). 시트 안 단추는 시트를 닫은 뒤 콜백을 부른다 */
@Composable
internal fun ScheduleSheets(
    sheet: ScheduleSheet,
    state: WorkoutScheduleUiState,
    actions: WorkoutScheduleActions,
    start: (ScheduleItem) -> Unit,
) {
    when (sheet) {
        is ScheduleSheet.Edit -> ScheduleDetailSheet(sheet, state.today, state.isSubmitting, actions, start)
        is ScheduleSheet.DeleteConfirm ->
            GConfirmDialog(
                title = stringResource(R.string.schedule_delete_title),
                message =
                    stringResource(
                        R.string.schedule_delete_description,
                        sheet.item.routineName ?: stringResource(R.string.schedule_routine_missing),
                        MONTH_DAY.format(sheet.date),
                    ),
                confirmLabel = stringResource(R.string.schedule_delete),
                onConfirm = actions.onDeleteConfirm,
                dismissLabel = stringResource(R.string.schedule_cancel),
                onDismiss = actions.onSheetDismissed,
                confirmTone = GButtonTone.Danger,
            )
        is ScheduleSheet.Add -> AddRoutineSheet(sheet, state.isSubmitting, actions)
        is ScheduleSheet.Move -> MoveDateSheet(sheet, state, actions)
    }
}

/**
 * 일정 줄을 누르면 여는 시트. 예정일과 [today]로 단추를 고른다(플랜 S15P31E101-670 결정 7).
 * - W24 하지 않은 지난 일정: 꾸기 `f-q`와 "10월 24일 토요일 · 하지 않음", 루틴 이름·요약, 안내, "▶ 지금 늦게 시작하기", "날짜 옮기기", 아래 작은 안내
 * - W24c 오늘 일정: "▶ 지금 시작하기", "날짜 옮기기", "일정 지우기"
 * - W24b 앞으로의 일정: 아직 시작할 날이 아니라 시작 단추 없이 "날짜 옮기기", "일정 지우기"
 */
@Composable
private fun ScheduleDetailSheet(
    sheet: ScheduleSheet.Edit,
    today: LocalDate,
    isSubmitting: Boolean,
    actions: WorkoutScheduleActions,
    start: (ScheduleItem) -> Unit,
) {
    val item = sheet.item
    val missed = item.status == ScheduleStatus.MISSED
    val future = !missed && sheet.date > today
    val name = item.routineName ?: stringResource(R.string.schedule_routine_missing)
    GSheet(onDismiss = actions.onSheetDismissed) {
        val close: () -> Unit = { dismiss() }
        SheetKkugiHeader(
            title = name,
            label =
                stringResource(
                    if (missed) R.string.w_tab_missed_label else R.string.w_tab_planned_label,
                    DAY_TITLE.format(sheet.date),
                ),
            subtitle =
                if (item.routineName != null) {
                    stringResource(R.string.schedule_routine_summary, item.exerciseCount, item.setCount)
                } else {
                    stringResource(R.string.schedule_routine_missing_detail)
                },
            pose = if (missed) "f-q" else "f-calm",
        )
        GText(
            stringResource(
                when {
                    missed -> R.string.w_tab_missed_body
                    future -> R.string.w_tab_future_body
                    else -> R.string.w_tab_planned_body
                },
            ),
            style = t3(FontWeight.Normal),
            color = GTheme.colors.subtleText,
        )
        if (!future) {
            GButton(
                stringResource(if (missed) R.string.w_tab_start_late else R.string.w_tab_start_now),
                {
                    close()
                    start(item)
                },
                Modifier.fillMaxWidth(),
                enabled = item.canStart && !isSubmitting,
                leadingIcon = { PlayTriangle(GTheme.colors.surface) },
            )
        }
        GButton(
            stringResource(R.string.schedule_move),
            actions.onMoveClick,
            Modifier.fillMaxWidth(),
            enabled = !isSubmitting,
            tone = GButtonTone.Line,
            leadingIcon = { GIcon("cal", null, size = 18.dp) },
        )
        if (missed) {
            GText(
                stringResource(R.string.w_tab_missed_foot),
                Modifier.fillMaxWidth(),
                style = t4(),
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
        } else {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextAction(stringResource(R.string.w_tab_delete_schedule), actions.onDeleteClick)
            }
        }
    }
}

/**
 * W23 날짜에 넣을 루틴 고르기: 저장한 루틴을 라디오 줄로 모두 보이고, 그날 이미 있는 루틴에 "이미 있어요"를 붙인다(막지 않는다).
 * 루틴이 없으면 이 창 대신 "루틴을 먼저 만들어요"와 직접 만들기 단추를 둔다
 */
@Composable
private fun AddRoutineSheet(
    sheet: ScheduleSheet.Add,
    isSubmitting: Boolean,
    actions: WorkoutScheduleActions,
) {
    GSheet(onDismiss = actions.onSheetDismissed) {
        val close: () -> Unit = { dismiss() }
        if (sheet.routines.isEmpty()) {
            SheetKkugiHeader(
                title = stringResource(R.string.w_tab_add_empty_title),
                subtitle = stringResource(R.string.w_tab_add_empty_body),
                pose = "f-calm",
            )
            GButton(
                stringResource(R.string.g_workout_first_manual),
                {
                    close()
                    actions.onCreateRoutine()
                },
                Modifier.fillMaxWidth(),
            )
            return@GSheet
        }
        SheetTitle(stringResource(R.string.w_tab_add_title, MONTH_DAY_WEEK.format(sheet.date)))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CARD_RADIUS))
                .background(SHEET_BOX)
                .padding(horizontal = 14.dp)
                .selectableGroup(),
        ) {
            sheet.routines.forEachIndexed { index, routine ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
                val selected = sheet.selected == routine.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .selectable(selected = selected, enabled = !isSubmitting, role = Role.RadioButton) {
                            actions.onRoutinePicked(routine.id)
                        }.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Radio(selected)
                    Column(Modifier.weight(1f)) {
                        GText(routine.name, style = tabText(14f, FontWeight.Bold), maxLines = 1)
                        GText(
                            stringResource(R.string.schedule_routine_summary, routine.exerciseCount, routine.setCount),
                            style = t4(),
                            color = GTheme.colors.muted,
                        )
                    }
                    if (routine.id in sheet.existing) {
                        Chip(stringResource(R.string.w_tab_add_exists), GTheme.colors.neutral, GTheme.colors.muted)
                    }
                }
            }
        }
        GText(stringResource(R.string.w_tab_add_hint), style = t4(), color = GTheme.colors.muted)
        val picked = sheet.routines.find { it.id == sheet.selected }
        GButton(
            if (picked !=
                null
            ) {
                stringResource(R.string.w_tab_add_confirm, picked.name)
            } else {
                stringResource(R.string.w_tab_add_confirm_none)
            },
            actions.onAddConfirm,
            Modifier.fillMaxWidth(),
            enabled = picked != null && !isSubmitting,
        )
    }
}

/** 라디오 22: 고르지 않으면 안쪽 2px #CED4DA 고리, 고르면 파란 원 안에 흰 고리와 파란 점 */
@Composable
private fun Radio(selected: Boolean) {
    if (selected) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(GTheme.colors.primary), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(GTheme.colors.surface), contentAlignment = Alignment.Center) {
                Box(Modifier.size(4.dp).clip(CircleShape).background(GTheme.colors.primary))
            }
        }
    } else {
        Box(Modifier.size(22.dp).border(2.dp, RADIO_RING, CircleShape))
    }
}

/**
 * W25 일정 날짜 옮기기: "하체 데이를 옮길 날짜", 원래 날짜(줄 그음), 이번 주부터 4주 판. 오늘 이전은 흐리게 막고 한 날만 고른다.
 * 다른 일정이 있는 날은 분홍 테두리 점이다. 고른 날은 파란 칸에 흰 글자다
 */
@Composable
private fun MoveDateSheet(
    sheet: ScheduleSheet.Move,
    state: WorkoutScheduleUiState,
    actions: WorkoutScheduleActions,
) {
    val name = sheet.item.routineName ?: stringResource(R.string.schedule_routine_missing)
    GSheet(onDismiss = actions.onSheetDismissed, dismissible = !state.isSubmitting) {
        val close: () -> Unit = { dismiss() }
        SheetTitle(stringResource(R.string.w_tab_move_title, withEulReul(name)))
        val original = stringResource(R.string.w_tab_move_original)
        Text(
            buildAnnotatedString {
                append(original)
                append("  ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MISSED_TEXT, textDecoration = TextDecoration.LineThrough)) {
                    append(MONTH_DAY_WEEK.format(sheet.from))
                }
            },
            Modifier.padding(bottom = 2.dp),
            style = t3(FontWeight.Normal),
            color = GTheme.colors.subtleText,
        )
        MoveGrid(sheet, state.today, actions.onMoveDateSelected)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).border(1.5.dp, PINK_DOT, CircleShape))
            GText(stringResource(R.string.w_tab_move_busy), style = t4(), color = GTheme.colors.muted)
        }
        val target = sheet.selected
        GButton(
            if (target != null) {
                stringResource(R.string.w_tab_move_confirm, MONTH_DAY_WEEK.format(target))
            } else {
                stringResource(R.string.w_tab_move_pick)
            },
            actions.onMoveConfirm,
            Modifier.fillMaxWidth(),
            enabled = state.canConfirmMove,
        )
    }
}

@Composable
private fun MoveGrid(
    sheet: ScheduleSheet.Move,
    today: LocalDate,
    onSelect: (LocalDate) -> Unit,
) {
    val range = moveRange(today)
    val dates = generateSequence(range.start) { it.plusDays(1) }.takeWhile { it <= range.endInclusive }.toList()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            listOf("월", "화", "수", "목", "금", "토", "일").forEach { day ->
                Box(Modifier.weight(1f).height(20.dp), contentAlignment = Alignment.Center) {
                    GText(day, style = tabText(10.5f), color = GTheme.colors.muted)
                }
            }
        }
        dates.chunked(WEEK).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(Modifier.weight(1f).padding(horizontal = 1.dp)) {
                        MoveDay(
                            date = date,
                            past = date < today,
                            today = date == today,
                            selected = date == sheet.selected,
                            busy = date in sheet.busy || date == sheet.from,
                            showMonth = date.dayOfMonth == 1 && date != range.start,
                            onClick = { onSelect(date) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoveDay(
    date: LocalDate,
    past: Boolean,
    today: Boolean,
    selected: Boolean,
    busy: Boolean,
    showMonth: Boolean,
    onClick: () -> Unit,
) {
    val description = DAY_TITLE.format(date)
    Column(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) GTheme.colors.primary else Color.Transparent)
            .clickable(enabled = !past, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        val color =
            when {
                past -> DISABLED_DAY
                selected -> GTheme.colors.surface
                today -> GTheme.colors.primaryInk
                else -> SUBTLE
            }
        val weight =
            if (selected || today) {
                FontWeight.Bold
            } else if (past) {
                FontWeight.Normal
            } else {
                FontWeight.Medium
            }
        Text(
            buildAnnotatedString {
                if (showMonth) withStyle(SpanStyle(fontSize = 9.sp)) { append("${date.monthValue}/") }
                append(date.dayOfMonth.toString())
            },
            style = tabText(12.5f, weight).copy(fontFeatureSettings = "tnum"),
            color = color,
        )
        Row(Modifier.height(4.dp)) {
            if (busy && !past) {
                Box(
                    Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .then(
                            if (selected) {
                                Modifier.background(GTheme.colors.surface)
                            } else {
                                Modifier.border(1.5.dp, PINK_DOT, CircleShape)
                            },
                        ),
                )
            }
        }
    }
}

/** 진행 중 일정 줄의 선택: 이어 하기, 끝내고 저장하기(W31), 기록 버리기(W28). W29와 같은 모양이다 */
@Composable
internal fun ActiveScheduleSheet(
    routineName: String,
    onDismiss: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit,
) {
    GSheet(onDismiss = onDismiss) {
        val close: () -> Unit = { dismiss() }
        SheetKkugiHeader(title = stringResource(R.string.workout_active_title), subtitle = routineName)
        GButton(
            stringResource(R.string.schedule_resume),
            {
                close()
                onResume()
            },
            Modifier.fillMaxWidth(),
        )
        GButton(
            stringResource(R.string.w_tab_unfinished_finish),
            {
                close()
                onFinish()
            },
            Modifier.fillMaxWidth(),
            tone = GButtonTone.Line,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextAction(
                stringResource(R.string.w_tab_unfinished_discard),
                {
                    close()
                    onCancel()
                },
            )
        }
    }
}

/** 이름 뒤에 "를/을"을 붙인다. 받침이 없으면 "를"이다(하체 데이를, 상체 운동을) */
internal fun withEulReul(name: String): String {
    val last = name.trimEnd().lastOrNull() ?: return name
    if (last !in '가'..'힣') return "${name}를"
    return if ((last - '가') % JONG_COUNT == 0) "${name}를" else "${name}을"
}

private const val JONG_COUNT = 28
private const val WEEK = 7

/** 라디오 빈 고리 #CED4DA */
private val RADIO_RING = Color(0xFFCED4DA)

/** 원래 날짜 글자 #868E96 */
private val MISSED_TEXT = Color(0xFF868E96)
