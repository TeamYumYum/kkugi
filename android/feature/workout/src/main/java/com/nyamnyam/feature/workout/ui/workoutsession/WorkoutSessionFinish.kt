package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.SEOUL
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.ui.workouthome.WorkoutLength
import com.nyamnyam.feature.workout.ui.workouthome.workoutLength
import java.time.Duration
import java.time.format.DateTimeFormatter
import java.util.Locale

// 끝내기 전 운동 전체 확인(시안 2판 W31, REQ-WORKOUT-17). 기존 끝내기 확인(W12)과 종료 시트를 이 화면 하나로 바꿨다

/**
 * W31 "운동 끝내기": 날짜와 시작 시각, 루틴 이름과 "끝낸 세트 13 / 17", 종목마다 한 줄(이름·완료/부분 수행/건너뜀/안 함·세트 값 요약·"N / M세트"·꺾쇠),
 * 시작한 시각과 끝난 시각("지금"·"앞당기기") 카드, 안내 한 줄, 운동 시간을 적은 "운동 끝내기 · 1시간 28분".
 * 종목 줄을 누르면 그 종목의 끝낸 세트가 펼쳐지고, 세트를 누르면 고치기 창(W5′-2)이 열린다. "끝난 시각" 줄은 끝난 시각 고치기(W32)를 연다.
 * 왼쪽 위 뒤로는 운동으로 돌아간다
 */
@Composable
internal fun FinishReviewContent(
    uiState: WorkoutSessionUiState,
    session: WorkoutSession,
    sheet: FinishSheet,
    actions: WorkoutSessionActions,
) {
    val colors = GTheme.colors
    var expanded by rememberSaveable { mutableStateOf(listOf<Int>()) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp)) {
            SessionBackBar(stringResource(R.string.session_finish_workout), actions.onFinishDismiss)
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GTheme.spacing.gutter)
                .padding(top = 10.dp, bottom = GTheme.spacing.gap),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                GText(
                    stringResource(
                        R.string.session_review_started,
                        DATE_TIME_FORMAT.format(session.startedAt.atZone(SEOUL)),
                    ),
                    style = GTheme.typography.lbl,
                    color = colors.muted,
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    GText(
                        session.source?.routineName ?: stringResource(R.string.workout_free_title),
                        Modifier.weight(1f),
                        style = GTheme.typography.heading.copy(fontSize = 20.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    DoneSets(session)
                }
            }
            ReviewCard {
                session.performedExercises.forEachIndexed { index, exercise ->
                    if (index > 0) Divider()
                    val open = exercise.sortOrder in expanded
                    ReviewExercise(exercise, open, actions) {
                        expanded = if (open) expanded - exercise.sortOrder else expanded + exercise.sortOrder
                    }
                }
            }
            ReviewCard {
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    GText(stringResource(R.string.session_review_started_at), Modifier.weight(1f), style = RowText)
                    GText(timeText(session.startedAt), style = RowText.copy(fontWeight = FontWeight.SemiBold).gNum())
                    Spacer(Modifier.width(13.dp))
                }
                Divider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable(enabled = !uiState.busy, role = Role.Button) { actions.onEndTimePicker(true) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GText(stringResource(R.string.session_finish_end_time), Modifier.weight(1f), style = RowText)
                    if (sheet.endedAt == sheet.openedAt) {
                        StatusChip(stringResource(R.string.session_review_now), colors.primarySoft, colors.primaryInk)
                    }
                    GText(
                        timeText(sheet.endedAt),
                        style = RowText.copy(fontWeight = FontWeight.Bold).gNum(),
                        color = if (sheet.invalid) colors.danger else colors.text,
                    )
                    GText(
                        stringResource(R.string.session_review_earlier),
                        style = GTheme.typography.small.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primaryInk,
                    )
                    GIcon("chev", null, tint = colors.disabled, size = 13.dp)
                }
            }
            GText(
                stringResource(R.string.session_review_hint),
                style = GTheme.typography.small.copy(fontSize = 11.5.sp),
                color = colors.muted,
            )
            val message =
                when {
                    sheet.failed -> R.string.session_finish_failed
                    sheet.invalid -> R.string.session_finish_end_time_invalid
                    else -> null
                }
            message?.let { GText(stringResource(it), style = GTheme.typography.small, color = colors.danger) }
        }
        GFootBar {
            // 운동 끝내기 단추와 같은 자리라 연타가 확정으로 넘어오지 않게 조용한 뒤에만 받는다(S15P31E101-700)
            GButton(
                stringResource(R.string.session_review_confirm, durationText(Duration.between(session.startedAt, sheet.endedAt))),
                rememberQuietClick(actions.onFinishConfirm),
                Modifier.fillMaxWidth(),
                enabled = !uiState.busy,
            )
        }
    }
}

/** "끝낸 세트 13 / 17"(`.t3`, 끝낸 수만 굵게) */
@Composable
private fun DoneSets(session: WorkoutSession) {
    val style =
        GTheme.typography.body
            .copy(fontWeight = FontWeight.Medium)
            .gNum()
    Row(Modifier.padding(bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        GText(stringResource(R.string.session_review_done_label) + " ", style = style, color = GTheme.colors.subtleText)
        GText(session.completedCount().toString(), style = style.copy(fontWeight = FontWeight.Bold), color = GTheme.colors.subtleText)
        GText(
            stringResource(R.string.session_review_done_total, session.totalSetCount()),
            style = style,
            color = GTheme.colors.subtleText,
        )
    }
}

/** `.card`(흰 바탕, 모서리 16, 좌우 14) */
@Composable
private fun ReviewCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(GTheme.colors.surface, RoundedCornerShape(GTheme.radius.card))
            .padding(horizontal = 14.dp),
    ) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
}

/**
 * 종목 한 줄(`.lv` 높이 50): 이름(13.5px 600)과 상태 표시, 세트 값 요약(11px, 한 줄), "N / M세트", 꺾쇠.
 * 누르면 끝낸 세트 줄이 펼쳐지고 꺾쇠가 아래를 본다. 세트 줄을 누르면 고치기 창(W5′-2)을 연다
 */
@Composable
private fun ReviewExercise(
    exercise: SessionExercise,
    expanded: Boolean,
    actions: WorkoutSessionActions,
    onToggle: () -> Unit,
) {
    val colors = GTheme.colors
    val completed = exercise.sets.count { it.status == SetStatus.COMPLETED }
    val total = exercise.listSetCount()
    val done = exercise.visibleSets().filter { it.value.status == SetStatus.COMPLETED }
    val state = stringResource(if (expanded) R.string.session_review_collapse else R.string.session_review_expand)
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clickable(enabled = done.isNotEmpty(), role = Role.Button, onClickLabel = state, onClick = onToggle)
                .semantics { if (done.isNotEmpty()) stateDescription = state },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GText(
                        exercise.exerciseName,
                        Modifier.weight(1f, fill = false),
                        style = GTheme.typography.body.copy(fontSize = 13.5.sp, lineHeight = 17.5.sp, fontWeight = FontWeight.SemiBold),
                        color = if (completed == 0) colors.muted else colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    when {
                        completed == 0 && exercise.skipped ->
                            StatusChip(stringResource(R.string.session_exercise_skipped), colors.neutral, colors.muted)
                        completed == 0 -> StatusChip(stringResource(R.string.session_review_status_not_done), colors.neutral, colors.muted)
                        completed == total ->
                            StatusChip(stringResource(R.string.session_review_status_done), colors.primarySoft, colors.primaryInk)
                        else -> StatusChip(stringResource(R.string.session_exercise_partial), colors.trophySoft, SessionColors.partialInk)
                    }
                }
                GText(
                    reviewSummary(exercise, done.map { it.value.actual ?: it.value.target }, completed, total),
                    style =
                        GTheme.typography.small
                            .copy(fontSize = 11.sp, lineHeight = 14.5.sp)
                            .gNum(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GText(
                stringResource(R.string.session_list_progress, completed, total),
                style =
                    GTheme.typography.small
                        .copy(fontSize = 11.5.sp)
                        .gNum(),
                color = colors.muted,
            )
            GIcon("chev", null, Modifier.rotate(if (expanded) 90f else 0f), tint = colors.disabled, size = 13.dp)
        }
        if (expanded) {
            Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                done.forEach { (number, set) ->
                    SetRow(
                        number = number,
                        exercise = exercise,
                        set = set,
                        added = false,
                        onClick = { actions.onSetSelected(SessionPosition(exercise.sortOrder, set.setNo)) },
                        baseColor = colors.surface,
                    )
                }
            }
        }
    }
}

/**
 * 세트 값 요약. 끝낸 세트를 "80×8 · 80×8 · 82.5×8"(횟수만 "10회", 시간 "0:45")로 잇고, 아직 하지 않은 세트는 "1세트 남음",
 * 종목 건너뛰기로 건너뛴 세트는 "1세트 건너뜀"을 붙인다([reviewRemainder]). 하나도 하지 않았으면 "목표 3세트 · 12kg × 12회"다
 */
@Composable
private fun reviewSummary(
    exercise: SessionExercise,
    values: List<SetValues>,
    completed: Int,
    total: Int,
): String {
    if (completed == 0) {
        val target = exercise.sets.firstOrNull()?.target
        val head = stringResource(R.string.session_review_target_sets, total)
        return if (target == null) head else "$head · ${actualText(exercise, target)}"
    }
    val parts = values.map { compactValue(exercise, it) }.toMutableList()
    val remainder = exercise.reviewRemainder()
    if (remainder.pending > 0) parts += stringResource(R.string.session_review_pending_sets, remainder.pending)
    if (remainder.skipped > 0) parts += stringResource(R.string.session_review_skipped_sets, remainder.skipped)
    return parts.joinToString(" · ")
}

/**
 * 끝내기 확인(W31)에서 끝내지 않은 세트를 둘로 나눈다. [pending]은 아직 하지 않은 세트(미완료)이고,
 * [skipped]는 회원이 종목 건너뛰기로 건너뛴 세트다. 건너뛰지 않은 종목에서 밀어 지운 세트는 "N / M세트"의 M에 들지 않으므로 세지 않는다
 */
internal data class ReviewRemainder(
    val pending: Int,
    val skipped: Int,
)

internal fun SessionExercise.reviewRemainder(): ReviewRemainder =
    ReviewRemainder(
        pending = sets.count { it.status == SetStatus.PENDING },
        skipped = if (skipped) sets.count { it.status == SetStatus.SKIPPED } else 0,
    )

/** 예: 80×8, 보조 20×8, 10회, 0:45 */
@Composable
private fun compactValue(
    exercise: SessionExercise,
    values: SetValues,
): String =
    when (exercise.recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.session_review_compact_weight,
                when (exercise.weightType) {
                    WeightType.ADDITIONAL -> stringResource(R.string.session_weight_prefix_additional)
                    WeightType.ASSISTANCE -> stringResource(R.string.session_weight_prefix_assistance)
                    WeightType.EXTERNAL, WeightType.NONE -> ""
                },
                values.weightKg?.toWeightText().orEmpty(),
                values.reps ?: 0,
            )
        RecordType.REPS -> stringResource(R.string.session_actual_reps, values.reps ?: 0)
        RecordType.DURATION -> clockText(values.durationSeconds ?: 0)
    }

/** `.lv` 글자 13.5px */
private val RowText
    @Composable get() = GTheme.typography.body.copy(fontSize = 13.5.sp)

/** 예: 52분, 1시간 28분, 2시간. 1분이 안 되면 "1분 미만"이다([workoutLength]) */
@Composable
private fun durationText(duration: Duration): String =
    when (val length = workoutLength(duration)) {
        WorkoutLength.UnderMinute -> stringResource(R.string.finish_duration_under_minute)
        is WorkoutLength.Minutes -> stringResource(R.string.session_duration_minutes, length.minutes)
        is WorkoutLength.Hours ->
            if (length.minutes == 0) {
                stringResource(R.string.session_duration_hours, length.hours)
            } else {
                stringResource(R.string.session_duration_hours_minutes, length.hours, length.minutes)
            }
    }

/** 예: 10월 27일 화요일 · 오후 7:02 */
private val DATE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 EEEE · a h:mm", Locale.KOREAN)
