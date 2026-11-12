package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import kotlinx.coroutines.CancellationException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * W22c(일정 안 C): 루틴 하나를 넣을 날짜를 여러 개 고르는 시트의 상태. 이번 주 월요일부터 4주를 한 판에 보이고,
 * 오늘 이전은 고를 수 없다(D49). [existing]은 이 루틴이 이미 들어간 날이다. 같은 날에 다시 넣는 것도 막지 않는다(REQ-WORKOUT-03).
 */
data class RoutineDatesState(
    val routineId: Long,
    val routineName: String,
    val today: LocalDate,
    val existing: Set<LocalDate> = emptySet(),
    val selected: Set<LocalDate> = emptySet(),
    val isSaving: Boolean = false,
    val error: RoutineDatesError? = null,
) {
    val firstDay: LocalDate get() = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    val days: List<LocalDate> get() = List(DATES_WEEKS * DAYS_IN_WEEK) { firstDay.plusDays(it.toLong()) }

    /** 고른 날을 켜고 끈다. 오늘 이전과 넣는 중에는 바꾸지 않는다 */
    fun toggle(date: LocalDate): RoutineDatesState =
        if (date < today || isSaving || date !in days) {
            this
        } else {
            copy(selected = if (date in selected) selected - date else selected + date, error = null)
        }
}

/** CONNECTION 연결 실패, FAILED 그 밖의 실패. 루틴이 없어진 경우(404)는 화면이 따로 처리한다 */
enum class RoutineDatesError { CONNECTION, FAILED }

internal const val DATES_WEEKS = 4
private const val DAYS_IN_WEEK = 7

/** 일정 사본을 읽을 기간. 오늘부터 받아 둔 일정 기간 끝(`scheduleWindow`)까지 */
internal const val UPCOMING_DAYS = 365L

/** 이 루틴의 아직 하지 않은 일정 날짜(오늘 이후, 서버 완료 전). 루틴 삭제 때 함께 지워질 일정을 안내하고 "다음 일정"을 고른다 */
internal fun List<WorkoutSchedule>.upcomingDatesOf(
    routineId: Long,
    today: LocalDate,
): List<LocalDate> =
    filter { it.routineId == routineId && !it.completedOnServer && it.scheduledDate >= today }
        .map { it.scheduledDate }
        .sorted()

/** 고른 날짜마다 일정을 만든 결과. 실패하면 거기서 멈추고 그때까지 만든 날짜와 오류를 돌려준다 */
internal data class ScheduleBatchResult(
    val created: List<LocalDate>,
    val error: Exception?,
)

/** 날짜 순서대로 하나씩 만든다. 서버 API는 일정 하나씩 만든다(계약 변경 없음). 자동 재시도는 하지 않는다(API 규약 7장) */
internal suspend fun WorkoutScheduleRepository.createAll(
    routineId: Long,
    dates: Collection<LocalDate>,
): ScheduleBatchResult {
    val created = mutableListOf<LocalDate>()
    for (date in dates.sorted()) {
        try {
            createSchedule(routineId, date)
            created += date
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ScheduleBatchResult(created, e)
        }
    }
    return ScheduleBatchResult(created, null)
}

internal fun Exception.isRoutineNotFound() = this is ApiException && code == ROUTINE_NOT_FOUND

internal fun Exception.isConnection() = this is ApiException && code == ApiException.NETWORK

internal fun Exception.toDatesError() = if (isConnection()) RoutineDatesError.CONNECTION else RoutineDatesError.FAILED

internal const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"

/** 한국어 요일 한 글자("금") */
internal fun LocalDate.weekdayShort(): String = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)

/** "10월 30일(금)" */
@Composable
internal fun dateWithWeekday(date: LocalDate): String =
    stringResource(R.string.w_routine_date_md_dow, date.monthValue, date.dayOfMonth, date.weekdayShort())

/** 내 루틴의 "오늘"·"10월 30일(금)" */
@Composable
internal fun nextDateLabel(
    date: LocalDate,
    today: LocalDate,
): String = if (date == today) stringResource(R.string.w_routine_date_today) else dateWithWeekday(date)

/** "11월 9일, 13일". 같은 달이 이어지면 달을 빼고 적는다. 셋보다 많으면 null이다(호출자가 개수로 적는다) */
@Composable
internal fun datesLabel(dates: Collection<LocalDate>): String? {
    if (dates.isEmpty() || dates.size > LABEL_MAX_DATES) return null
    val sorted = dates.sorted()
    val parts =
        sorted.mapIndexed { index, date ->
            val previous = sorted.getOrNull(index - 1)
            if (previous != null && previous.monthValue == date.monthValue && previous.year == date.year) {
                stringResource(R.string.w_routine_date_d, date.dayOfMonth)
            } else {
                stringResource(R.string.w_routine_date_md, date.monthValue, date.dayOfMonth)
            }
        }
    return parts.joinToString(", ")
}

private const val LABEL_MAX_DATES = 3

/**
 * 받침이 있으면 "을", 없으면 "를"을 붙인다("풀 데이를", "상체 A를"). 한글과 숫자만 받침을 판단하고 그 밖은 "를"로 둔다
 */
internal fun String.withObjectParticle(): String {
    val last = trimEnd().lastOrNull() ?: return this
    val hasFinal =
        when {
            last in '가'..'힣' -> (last - '가') % HANGUL_FINALS != 0
            last.isDigit() -> last in "013678"
            else -> false
        }
    return this + if (hasFinal) "을" else "를"
}

private const val HANGUL_FINALS = 28

/**
 * W22c 시트. 제목 17px 700과 흐린 설명, 7열 달력(머리 10.5px, 칸 높이 34·모서리 10), 범례, 아래 잉크 단추.
 * 오늘은 진한 파랑, 지난 날은 #D5DAE0로 흐리게 두고 누를 수 없다. 이미 넣은 날은 분홍 테두리 점, 고른 날은 파란 칸이다.
 */
@Composable
internal fun RoutineDatesSheet(
    state: RoutineDatesState,
    onToggle: (LocalDate) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = GTheme.colors
    GSheet(onDismiss = onDismiss, dismissible = !state.isSaving) {
        Column {
            GText(
                stringResource(R.string.w_routine_dates_title, state.routineName.withObjectParticle()),
                style = GTheme.typography.section.copy(fontSize = 17.sp),
            )
            GText(stringResource(R.string.w_routine_dates_subtitle), style = t4Style(), color = colors.muted)
        }
        DatesGrid(state, onToggle, Modifier.padding(vertical = 2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            Legend(stringResource(R.string.w_routine_dates_legend_has)) {
                Box(Modifier.size(6.dp).border(1.5.dp, colors.pink, CircleShape))
            }
            Legend(stringResource(R.string.w_routine_dates_legend_selected)) {
                Box(Modifier.size(9.dp).background(colors.primary, RoundedCornerShape(3.dp)))
            }
        }
        state.error?.let { error ->
            GText(
                stringResource(
                    when (error) {
                        RoutineDatesError.CONNECTION -> R.string.w_routine_dates_error_connection
                        RoutineDatesError.FAILED -> R.string.w_routine_dates_error_failed
                    },
                ),
                color = colors.danger,
            )
        }
        val label = datesLabel(state.selected)
        GButton(
            text =
                when {
                    state.isSaving -> stringResource(R.string.w_routine_dates_saving)
                    state.selected.isEmpty() -> stringResource(R.string.w_routine_dates_cta_none)
                    label != null -> stringResource(R.string.w_routine_dates_cta, label)
                    else -> stringResource(R.string.w_routine_dates_cta_many, state.selected.size)
                },
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.selected.isNotEmpty() && !state.isSaving,
        )
    }
}

@Composable
private fun Legend(
    text: String,
    mark: @Composable () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        mark()
        GText(text, style = t4Style(), color = GTheme.colors.muted)
    }
}

@Composable
private fun DatesGrid(
    state: RoutineDatesState,
    onToggle: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { day ->
                GText(
                    day.getDisplayName(TextStyle.SHORT, Locale.KOREAN),
                    Modifier.weight(1f).height(20.dp).clearAndSetSemantics { },
                    style = GTheme.typography.caption.copy(fontSize = 10.5.sp),
                    color = colors.muted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        state.days.chunked(DAYS_IN_WEEK).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    DayCell(
                        date = date,
                        state = state,
                        onToggle = onToggle,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    state: RoutineDatesState,
    onToggle: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val past = date < state.today
    val selected = date in state.selected
    val has = date in state.existing
    val description =
        buildString {
            append(stringResource(R.string.w_routine_date_cell, date.monthValue, date.dayOfMonth, date.weekdayShort()))
            if (date == state.today) append(", ").append(stringResource(R.string.w_routine_date_today))
            if (has) append(", ").append(stringResource(R.string.w_routine_dates_legend_has))
        }
    val textColor =
        when {
            past -> colors.disabledButton
            selected -> colors.surface
            date == state.today -> colors.primaryInk
            else -> colors.subtleText
        }
    val weight =
        when {
            past -> FontWeight.Normal
            selected || date == state.today -> FontWeight.Bold
            else -> FontWeight.Medium
        }
    val firstOfMonth = date.dayOfMonth == 1 && date != state.firstDay
    Column(
        modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(if (selected) Modifier.background(colors.primary) else Modifier)
            .toggleable(value = selected, enabled = !past && !state.isSaving, role = Role.Checkbox, onValueChange = { onToggle(date) })
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val style =
            GTheme.typography.body
                .copy(fontSize = 12.5.sp, fontWeight = weight, lineHeight = 15.sp)
                .gNum()
        Text(
            buildAnnotatedString {
                if (firstOfMonth) withStyle(SpanStyle(fontSize = 9.sp)) { append("${date.monthValue}/") }
                append(date.dayOfMonth.toString())
            },
            style = style,
            color = textColor,
            maxLines = 1,
        )
        Box(Modifier.height(4.dp), contentAlignment = Alignment.Center) {
            if (has) {
                Box(
                    Modifier
                        .size(4.dp)
                        .then(
                            if (selected) {
                                Modifier.background(colors.surface, CircleShape)
                            } else {
                                Modifier.border(1.dp, colors.pink, CircleShape)
                            },
                        ),
                )
            }
        }
    }
}
