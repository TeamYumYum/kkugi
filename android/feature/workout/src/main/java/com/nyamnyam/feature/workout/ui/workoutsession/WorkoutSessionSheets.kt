package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GWheelPicker
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.SEOUL
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.endTimeRange
import com.nyamnyam.feature.workout.data.model.lastCompletedAt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// 진행 중 시트와 확인 창. 배치는 시안 2판의 W5′-2(세트 고치기), W5′-4(건너뛰기), W28·W30(취소), W32(끝난 시각)이다

/**
 * 끝낸 세트 고치기 창(W5′-2). 제목 "2세트 고치기"와 "끝남" 표시, 지금 세트와 같은 휠, 잠김 안내, "완료 취소"와 "저장"이다.
 * "저장"은 그 세트에만 적용하고(D36), "완료 취소"는 그 세트를 끝나지 않은 세트로 되돌린다(D39)
 */
@Composable
internal fun SetEditSheet(
    uiState: WorkoutSessionUiState,
    edit: SetEdit,
    exercise: SessionExercise,
    actions: WorkoutSessionActions,
    openKeypad: (KeypadTarget) -> Unit,
) {
    val number = exercise.visibleSets().firstOrNull { it.value.setNo == edit.position.setNo }?.index ?: edit.position.setNo
    GSheet(onDismiss = actions.onEditDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                GText(
                    stringResource(R.string.session_edit_title, number),
                    Modifier.semantics { heading() },
                    style = SheetTitle,
                )
                GText(
                    stringResource(R.string.session_edit_subtitle),
                    style = GTheme.typography.small.copy(fontSize = 11.5.sp),
                    color = GTheme.colors.muted,
                )
            }
            StatusChip(stringResource(R.string.session_set_done_state), GTheme.colors.primarySoft, GTheme.colors.primaryInk)
        }
        SetWheels(
            exercise = exercise,
            input = edit.input,
            weightStep = uiState.weightStep,
            error = uiState::editError,
            onInput = actions.onEditInputChanged,
            onWeightStep = actions.onWeightStep,
            onOpenKeypad = { openKeypad(KeypadTarget(edit = true, field = it)) },
            stepOffset = 0.dp,
        )
        GText(
            stringResource(R.string.session_edit_locked),
            style = GTheme.typography.small.copy(fontSize = 11.5.sp),
            color = GTheme.colors.muted,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton(
                stringResource(R.string.session_set_uncomplete),
                { actions.onUncomplete(edit.position) },
                Modifier.weight(1f),
                tone = GButtonTone.Line,
            )
            GButton(
                stringResource(R.string.session_edit_save),
                actions.onEditSave,
                Modifier.weight(1.4f),
                enabled = uiState.canSaveEdit,
            )
        }
    }
}

/**
 * 끝낸 세트가 있는 종목 건너뛰기 확인(W5′-4). "벤치프레스를 건너뛸까요?"와 남는 세트·빠지는 세트·다음 종목을 적는다(D40).
 * 종목 이름의 받침에 따라 "을/를", "이에요/예요"를 고른다
 */
@Composable
internal fun SkipConfirmDialog(
    summary: SkipSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val name = summary.exerciseName
    val next = summary.nextExerciseName
    GConfirmDialog(
        title = stringResource(if (name.particle("을", "를") == "을") R.string.session_skip_ask_final else R.string.session_skip_ask, name),
        message =
            when {
                next == null -> stringResource(R.string.session_skip_body, summary.completed, summary.pending)
                next.particle("이", "") == "이" ->
                    stringResource(R.string.session_skip_body_next_final, summary.completed, summary.pending, next)
                else -> stringResource(R.string.session_skip_body_next, summary.completed, summary.pending, next)
            },
        confirmLabel = stringResource(R.string.session_list_skip),
        onConfirm = onConfirm,
        dismissLabel = stringResource(R.string.session_skip_dismiss),
        onDismiss = onDismiss,
    )
}

/**
 * 취소 확인. EMPTY는 끝낸 세트 없이 끝내기를 누른 경우(W30)이고 버릴 기록이 없어 빨간 단추를 쓰지 않는다.
 * DISCARD는 끝낸 세트가 있는 운동을 버리는 경우(W28, D41)이며 사라지는 것을 숫자로 적고 저장하려면 "끝내기"를 누르라고 안내한다
 */
@Composable
internal fun CancelConfirmDialog(
    dialog: CancelDialog,
    completed: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val keep = stringResource(R.string.session_continue)
    when (dialog) {
        CancelDialog.EMPTY ->
            GConfirmDialog(
                title = stringResource(R.string.session_empty_finish_title),
                message = stringResource(R.string.session_empty_finish_message),
                confirmLabel = stringResource(R.string.session_empty_finish_confirm),
                onConfirm = onConfirm,
                dismissLabel = keep,
                onDismiss = onDismiss,
            )
        CancelDialog.EMPTY_CANCEL ->
            GConfirmDialog(
                title = stringResource(R.string.session_cancel_title),
                message = stringResource(R.string.session_empty_cancel_message),
                confirmLabel = stringResource(R.string.session_cancel_empty_confirm),
                onConfirm = onConfirm,
                dismissLabel = keep,
                onDismiss = onDismiss,
            )
        CancelDialog.DISCARD ->
            GConfirmDialog(
                title = stringResource(R.string.session_cancel_title),
                message = stringResource(R.string.session_discard_message, completed),
                confirmLabel = stringResource(R.string.session_discard),
                onConfirm = onConfirm,
                dismissLabel = keep,
                onDismiss = onDismiss,
                confirmTone = GButtonTone.Danger,
            )
    }
}

/**
 * 끝난 시각 고치기(W32). 고를 수 있는 범위를 먼저 적고, 오전·오후, 시, 분 휠로 고른다. 지금보다 늦은 시각은 휠에 없다.
 * 마지막 세트(또는 시작)보다 이르면 휠 아래에 빨간 글자로 이유를 적고 단추를 끈다(REQ-WORKOUT-17).
 * 아래 "오후 7:54로 끝내기"는 고른 시각으로 운동을 끝낸다
 */
@Composable
internal fun EndTimeSheet(
    session: WorkoutSession,
    sheet: FinishSheet,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Instant) -> Unit,
    onFinish: () -> Unit,
) {
    val zone = SEOUL
    val range = session.endTimeRange(sheet.openedAt)
    val lastCompleted = session.lastCompletedAt()
    val afterLastSet = lastCompleted != null && lastCompleted >= session.startedAt
    val choices =
        remember(
            session.startedAt,
            sheet.openedAt,
            range.start,
            zone,
        ) { EndTimeChoices(session.startedAt, sheet.openedAt, range.start, zone) }
    val selected = choices.indexOf(sheet.endedAt)
    val valid = sheet.endedAt in range
    val am = stringResource(R.string.session_end_time_am)
    val pm = stringResource(R.string.session_end_time_pm)
    GSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GText(stringResource(R.string.session_end_time_title), Modifier.semantics { heading() }, style = SheetTitle)
            GText(
                stringResource(
                    if (afterLastSet) R.string.session_end_time_range_last else R.string.session_end_time_range_start,
                    timeText(range.start),
                    timeText(range.endInclusive),
                ),
                color = GTheme.colors.subtleText,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(116.dp)
                .background(GTheme.colors.neutral, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            // `.inband`: 가운데 줄을 파란 띠로 표시한다
            Box(
                Modifier
                    .padding(horizontal = 6.dp)
                    .fillMaxWidth()
                    .height(46.dp)
                    .background(GTheme.colors.primarySoft, RoundedCornerShape(12.dp))
                    .border(1.dp, SessionColors.restEnded, RoundedCornerShape(12.dp)),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val periods = choices.periods()
                val period = choices.periodOf(selected)
                GWheelPicker(
                    values = periods.map { if (it == 0) am else pm },
                    selectedIndex = periods.indexOf(period),
                    onSelectedIndexChange = { onSelect(choices.pick(periods[it], choices.hourOf(selected), choices.minuteOf(selected))) },
                    contentDescription = stringResource(R.string.session_end_time_period_label),
                    modifier = Modifier.width(56.dp),
                    viewportHeight = 116.dp,
                )
                Spacer(Modifier.width(14.dp))
                val hours = choices.hours(period)
                GWheelPicker(
                    values = hours.map { it.toString() },
                    selectedIndex = hours.indexOf(choices.hourOf(selected)),
                    onSelectedIndexChange = { onSelect(choices.pick(period, hours[it], choices.minuteOf(selected))) },
                    contentDescription = stringResource(R.string.session_end_time_hour_label),
                    modifier = Modifier.width(40.dp),
                    viewportHeight = 116.dp,
                )
                GText(
                    ":",
                    Modifier.padding(horizontal = 2.dp),
                    style = GTheme.typography.body.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    color = GTheme.colors.disabled,
                )
                val minutes = choices.minutes(period, choices.hourOf(selected))
                GWheelPicker(
                    values = minutes.map { "%02d".format(it) },
                    selectedIndex = minutes.indexOf(choices.minuteOf(selected)),
                    onSelectedIndexChange = { onSelect(choices.pick(period, choices.hourOf(selected), minutes[it])) },
                    contentDescription = stringResource(R.string.session_end_time_minute_label),
                    modifier = Modifier.width(48.dp),
                    viewportHeight = 116.dp,
                )
            }
        }
        if (!valid) {
            val floor = if (afterLastSet && lastCompleted != null) lastCompleted else session.startedAt
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GIcon("x", null, tint = GTheme.colors.danger, size = 14.dp)
                GText(
                    stringResource(
                        if (afterLastSet && sheet.endedAt >= session.startedAt) {
                            R.string.session_end_time_before_last
                        } else {
                            R.string.session_end_time_before_start
                        },
                        timeText(if (sheet.endedAt >= session.startedAt) floor else session.startedAt),
                    ),
                    style = GTheme.typography.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = GTheme.colors.danger,
                )
            }
        }
        GButton(
            stringResource(R.string.session_end_time_apply, timeText(sheet.endedAt)),
            onFinish,
            Modifier.fillMaxWidth(),
            enabled = valid && !busy,
        )
    }
}

/**
 * 끝난 시각 휠의 후보. 시작 시각이 든 분부터 확인 화면을 연 시각이 든 분까지 1분 간격이다(하루 넘게 이어진 운동은 마지막 24시간).
 * 같은 분 안에서는 범위 아래 끝([floor])과 지금의 초까지 살린다. 그래서 "오후 7:51"을 고르면 7:51:23에 끝낸 마지막 세트와 같은 시각이 된다
 */
internal class EndTimeChoices(
    startedAt: Instant,
    private val openedAt: Instant,
    private val floor: Instant,
    private val zone: ZoneId,
) {
    private val first = maxOf(startedAt, openedAt.minusSeconds(DAY_SECONDS)).truncatedTo(ChronoUnit.MINUTES)
    private val last = openedAt.truncatedTo(ChronoUnit.MINUTES)
    val minutes: List<Instant> =
        generateSequence(first) { it.plusSeconds(MINUTE_SECONDS) }.takeWhile { it <= last }.toList().ifEmpty { listOf(last) }

    /** 고른 시각이 든 분의 자리. 범위 밖이면 가장 가까운 끝이다 */
    fun indexOf(instant: Instant): Int {
        val minute = instant.truncatedTo(ChronoUnit.MINUTES)
        return minutes.indexOf(minute).takeIf { it >= 0 } ?: if (minute < minutes.first()) 0 else minutes.lastIndex
    }

    private fun local(index: Int) = minutes[index.coerceIn(minutes.indices)].atZone(zone)

    /** 0 오전, 1 오후 */
    fun periodOf(index: Int): Int = local(index).hour / HALF_DAY

    fun hourOf(index: Int): Int = (local(index).hour % HALF_DAY).let { if (it == 0) HALF_DAY else it }

    fun minuteOf(index: Int): Int = local(index).minute

    fun periods(): List<Int> = minutes.indices.map { periodOf(it) }.distinct()

    fun hours(period: Int): List<Int> =
        minutes.indices
            .filter { periodOf(it) == period }
            .map { hourOf(it) }
            .distinct()

    fun minutes(
        period: Int,
        hour: Int,
    ): List<Int> =
        minutes.indices
            .filter { periodOf(it) == period && hourOf(it) == hour }
            .map { minuteOf(it) }
            .distinct()

    /** 고른 오전·오후, 시, 분에 맞는 가장 늦은 후보. 없으면 그 오전·오후(와 시) 안에서 가장 가까운 것이다 */
    fun pick(
        period: Int,
        hour: Int,
        minute: Int,
    ): Instant {
        val inPeriod = minutes.indices.filter { periodOf(it) == period }.ifEmpty { minutes.indices.toList() }
        val inHour =
            inPeriod.filter { hourOf(it) == hour }.ifEmpty {
                listOf(
                    inPeriod.minBy {
                        kotlin.math.abs(
                            hourOf(it) % HALF_DAY - hour % HALF_DAY,
                        )
                    },
                )
            }
        val sameHour = inPeriod.filter { hourOf(it) == hourOf(inHour.first()) }
        val index = sameHour.lastOrNull { minuteOf(it) == minute } ?: sameHour.minBy { kotlin.math.abs(minuteOf(it) - minute) }
        val chosen = minutes[index]
        return when {
            chosen == last -> openedAt
            chosen < floor && chosen.plusSeconds(MINUTE_SECONDS) > floor -> floor
            else -> chosen
        }
    }

    private companion object {
        const val HALF_DAY = 12
        const val MINUTE_SECONDS = 60L
        const val DAY_SECONDS = 86_400L
    }
}

/** `.sheet` 안의 제목 `<b style="font-size:17px">` */
private val SheetTitle
    @Composable get() = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)

/** 예: 오후 10:42 */
internal fun timeText(instant: Instant): String = TIME_FORMAT.format(instant.atZone(SEOUL))

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
