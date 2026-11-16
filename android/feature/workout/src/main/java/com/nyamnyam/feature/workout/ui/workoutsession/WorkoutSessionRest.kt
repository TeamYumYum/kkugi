package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.canExtend
import com.nyamnyam.feature.workout.data.model.exerciseAt
import com.nyamnyam.feature.workout.data.model.setAt
import java.time.Duration
import java.time.Instant

// 휴식 화면(시안 2판 W6′-1·W6′-2)

/** W6′-1 휴식: 큰 고리와 남은 시간, +30초, 다음 세트 카드, 방금 끝낸 세트 완료 취소, 휴식 건너뛰기 */
@Composable
internal fun RestContent(
    uiState: WorkoutSessionUiState,
    session: WorkoutSession,
    rest: SessionRest,
    now: Instant,
    restAlert: RestAlertPermission,
    actions: WorkoutSessionActions,
) {
    val remainingMillis = Duration.between(now, rest.endsAt).toMillis().coerceAtLeast(0)
    val startedAt = session.setAt(SessionPosition(rest.exerciseOrder, rest.setNo))?.completedAt
    val remaining = restRemainingSeconds(now, startedAt, rest.endsAt)
    val totalMillis = startedAt?.let { Duration.between(it, rest.endsAt).toMillis() } ?: remainingMillis
    val totalSeconds = ((totalMillis + REST_MILLIS_PER_SECOND / 2) / REST_MILLIS_PER_SECOND).toInt()
    Column(Modifier.fillMaxSize()) {
        // 휴식 중에도 운동을 끝낼 수 있다. 끝내기 확인 화면이 휴식 화면보다 먼저 그려진다(S15P31E101-725)
        SessionAppBar(uiState, now, actions.onBack) { TextAction(stringResource(R.string.session_end), actions.onFinishRequest) }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GTheme.spacing.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GText(
                stringResource(R.string.session_rest_title),
                Modifier.padding(top = 16.dp),
                style = GTheme.typography.lbl,
                color = GTheme.colors.muted,
            )
            RestRing(
                fraction = if (totalMillis > 0) remainingMillis.toFloat() / totalMillis else 0f,
                remaining = remaining,
                totalSeconds = totalSeconds,
            )
            GChip(
                stringResource(R.string.session_rest_extend),
                selected = false,
                onClick = actions.onRestExtend,
                modifier = Modifier.heightIn(min = 34.dp),
                enabled = rest.canExtend(now),
            )
            finishedExercise(session, rest)?.let { (name, sets) -> ExerciseDoneLine(name, sets) }
            NextSetCard(uiState)
            restSetNumber(session, rest)?.let { number ->
                Row(
                    Modifier
                        .heightIn(min = 34.dp)
                        .clickable(role = Role.Button, onClick = actions.onRestUndo)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GIcon("back", null, tint = GTheme.colors.primaryInk, size = 13.dp)
                    GText(
                        stringResource(R.string.session_rest_undo, number),
                        style = GTheme.typography.chip.copy(fontSize = 12.5.sp),
                        color = GTheme.colors.primaryInk,
                    )
                }
            }
            if (restAlert != RestAlertPermission.GRANTED) RestAlertNotice(restAlert, actions.onRestAlertPermission)
        }
        GFootBar {
            GButton(
                stringResource(R.string.session_rest_skip_full),
                actions.onRestSkip,
                Modifier.fillMaxWidth(),
                tone = GButtonTone.Neutral,
            )
        }
    }
}

/**
 * 이 휴식이 한 종목을 다 마친 뒤의 휴식이면 그 종목 이름과 끝낸 세트 수다(W13). 아니면 null이다.
 * 종목 사이에도 휴식을 둔다(D38). 그래서 "N세트를 마쳤어요"를 짧은 알림 대신 휴식 화면에 휴식 내내 남긴다(S15P31E101-663)
 */
internal fun finishedExercise(
    session: WorkoutSession,
    rest: SessionRest,
): Pair<String, Int>? {
    val exercise = session.exerciseAt(rest.exerciseOrder) ?: return null
    if (exercise.sets.any { it.status == SetStatus.PENDING }) return null
    val completed = exercise.sets.count { it.status == SetStatus.COMPLETED }
    return if (completed > 0) exercise.exerciseName to completed else null
}

/** 파란 체크와 "벤치프레스 5세트를 마쳤어요" 한 줄 */
@Composable
private fun ExerciseDoneLine(
    name: String,
    sets: Int,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(18.dp).background(GTheme.colors.primaryInk, CircleShape), contentAlignment = Alignment.Center) {
            GIcon("check", null, tint = GTheme.colors.surface, size = 11.dp)
        }
        GText(
            stringResource(R.string.session_exercise_done_toast, name, sets),
            style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

/** 휴식을 시작한 끝낸 세트의 보이는 번호. 그 세트가 끝낸 세트가 아니면 null이다 */
private fun restSetNumber(
    session: WorkoutSession,
    rest: SessionRest,
): Int? {
    val exercise = session.exerciseAt(rest.exerciseOrder) ?: return null
    if (exercise.sets.find { it.setNo == rest.setNo }?.status != SetStatus.COMPLETED) return null
    return exercise.visibleSets().firstOrNull { it.value.setNo == rest.setNo }?.index
}

/**
 * W6′-2 휴식 끝: 화면을 떠나 있던 사이 끝난 휴식은 다시 시작하지 않고 끝난 시각을 보인다(REQ-WORKOUT-20).
 * 아래 "N세트 하러 가기"가 세트 화면으로 돌아간다
 */
@Composable
internal fun RestEndedContent(
    uiState: WorkoutSessionUiState,
    endedAt: Instant,
    now: Instant,
    restAlert: RestAlertPermission,
    actions: WorkoutSessionActions,
) {
    val colors = GTheme.colors
    Column(Modifier.fillMaxSize()) {
        // 휴식 중에도 운동을 끝낼 수 있다. 끝내기 확인 화면이 휴식 화면보다 먼저 그려진다(S15P31E101-725)
        SessionAppBar(uiState, now, actions.onBack) { TextAction(stringResource(R.string.session_end), actions.onFinishRequest) }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GTheme.spacing.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GText(
                stringResource(R.string.session_rest_ended_label),
                Modifier.padding(top = 16.dp),
                style = GTheme.typography.lbl,
                color = colors.muted,
            )
            Box(Modifier.size(RING_SIZE), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 14.dp.toPx()
                    val inset = stroke / 2
                    drawArc(
                        SessionColors.restEnded,
                        0f,
                        360f,
                        false,
                        Offset(inset, inset),
                        Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    GCharacter("f-wow", Modifier.size(64.dp), contentDescription = null)
                    GText(
                        stringResource(R.string.session_rest_ended_title),
                        style = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    )
                    GText(
                        stringResource(R.string.session_rest_ended_at, timeText(endedAt)),
                        style = GTheme.typography.small,
                        color = colors.muted,
                    )
                }
            }
            // 휴식 끝 알림은 알림 권한이 있을 때만 울린다. 권한이 없으면 진동으로 알렸다고 적지 않는다
            GText(
                if (restAlert == RestAlertPermission.GRANTED) {
                    stringResource(R.string.session_rest_ended_closed) + "\n" + stringResource(R.string.session_rest_ended_vibrated)
                } else {
                    stringResource(R.string.session_rest_ended_closed)
                },
                Modifier.padding(horizontal = 40.dp),
                style = GTheme.typography.small,
                color = colors.muted,
                textAlign = TextAlign.Center,
            )
            NextSetCard(uiState)
        }
        val number =
            uiState.currentExercise
                ?.visibleSets()
                ?.firstOrNull { it.value.setNo == uiState.position?.setNo }
                ?.index
        GFootBar {
            GButton(
                if (number != null) stringResource(R.string.session_rest_go_set, number) else stringResource(R.string.session_back),
                actions.onRestEndedDismiss,
                Modifier.fillMaxWidth(),
            )
        }
    }
}

/** `ring(210,14,…)`: 남은 비율 고리와 가운데 큰 숫자, "1분 30초 중" */
@Composable
private fun RestRing(
    fraction: Float,
    remaining: Int,
    totalSeconds: Int,
) {
    val colors = GTheme.colors
    val description = stringResource(R.string.session_rest_remaining_description, remaining / 60, remaining % 60)
    Box(Modifier.size(RING_SIZE), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val area = Size(size.width - stroke, size.height - stroke)
            drawArc(SessionColors.restTrack, 0f, 360f, false, Offset(inset, inset), area, style = Stroke(stroke))
            val sweep = fraction.coerceIn(0f, 1f) * 360f
            drawArc(
                colors.primary,
                -90f,
                sweep,
                false,
                Offset(inset, inset),
                area,
                style = Stroke(stroke, cap = restRingCap(sweep, stroke, area.width / 2)),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GText(
                stringResource(R.string.session_rest_timer, remaining / 60, remaining % 60),
                Modifier.semantics { contentDescription = description },
                style = GTheme.typography.display.copy(fontSize = 50.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 50.sp),
                maxLines = 1,
            )
            GText(
                stringResource(R.string.session_rest_of_total, durationText(totalSeconds)),
                color = GTheme.colors.muted,
            )
        }
    }
}

/**
 * 남은 고리의 끝 모양. 둥근 끝은 양쪽으로 굵기의 절반씩 튀어나온다. 그래서 남은 빈틈이 굵기보다 좁으면 두 끝이 겹쳐 12시 자리에 홈이 생긴다.
 * 그때는 평평한 끝으로 그린다(S15P31E101-663)
 */
internal fun restRingCap(
    sweepDegrees: Float,
    stroke: Float,
    radius: Float,
): StrokeCap {
    if (radius <= 0f) return StrokeCap.Round
    val gapLength = Math.toRadians((360f - sweepDegrees).toDouble()) * radius
    return if (gapLength < stroke) StrokeCap.Butt else StrokeCap.Round
}

/** 예: 1분 30초, 2분, 45초 */
@Composable
private fun durationText(seconds: Int): String =
    when {
        seconds < 60 -> stringResource(R.string.session_duration_seconds, seconds)
        seconds % 60 == 0 -> stringResource(R.string.session_duration_minutes, seconds / 60)
        else -> stringResource(R.string.session_duration_minutes_seconds, seconds / 60, seconds % 60)
    }

/** 휴식 뒤에 할 세트: "다음 · 4세트", 종목과 시작할 값(휠의 처음 값과 같다), 지난번 값 */
@Composable
private fun NextSetCard(uiState: WorkoutSessionUiState) {
    val exercise = uiState.currentExercise ?: return
    val set = uiState.currentSet?.takeIf { it.status == SetStatus.PENDING } ?: return
    val number = exercise.visibleSets().firstOrNull { it.value.setNo == set.setNo }?.index ?: set.setNo
    // 휠이 시작할 값과 같게 보인다(지난 기록이 있으면 그 값, S15P31E101-676)
    val start = uiState.session?.let { startValues(it, uiState.previous) } ?: set.target
    GCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                GText(stringResource(R.string.session_rest_next, number), style = GTheme.typography.lbl, color = GTheme.colors.muted)
                GText(
                    stringResource(R.string.session_rest_next_value, exercise.exerciseName, actualText(exercise, start)),
                    style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
                )
            }
            (uiState.previousRecord as? PreviousRecord.Value)?.let { record ->
                GText(
                    stringResource(R.string.session_previous_value, actualText(record.exercise, record.values)),
                    style = GTheme.typography.small,
                    color = GTheme.colors.muted,
                )
            }
        }
    }
}

/** 휴식 중 권한이 없을 때의 안내와 버튼(시안 S15P31E101-327 1-1·1-2). 닫기는 없다(Q2) */
@Composable
private fun RestAlertNotice(
    permission: RestAlertPermission,
    onClick: () -> Unit,
) {
    val notificationOff = permission != RestAlertPermission.EXACT_ALARM_OFF
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        GCallout(stringResource(if (notificationOff) R.string.rest_alert_notification_off else R.string.rest_alert_exact_alarm_off))
        GButton(
            stringResource(if (notificationOff) R.string.rest_alert_allow_notification else R.string.rest_alert_open_alarm_settings),
            onClick,
            Modifier.fillMaxWidth(),
            tone = GButtonTone.Outline,
        )
    }
}

private const val REST_MILLIS_PER_SECOND = 1000L

/**
 * 휴식의 남은 초(올림). 끝났으면 0이다. 남은 시간은 휴식 길이([startedAt]~[endsAt])보다 길게 보지 않는다.
 * 화면의 현재 시각은 초 단위로만 바뀌어 완료 직후엔 완료보다 최대 1초 이르다. 자르지 않으면 올림이 겹쳐 120초 휴식이 2:01로 보였다(S15P31E101-676)
 */
internal fun restRemainingSeconds(
    now: Instant,
    startedAt: Instant?,
    endsAt: Instant,
): Int {
    val remaining = Duration.between(now, endsAt).toMillis().coerceAtLeast(0)
    val total = startedAt?.let { Duration.between(it, endsAt).toMillis().coerceAtLeast(0) } ?: remaining
    return ((minOf(remaining, total) + REST_MILLIS_PER_SECOND - 1) / REST_MILLIS_PER_SECOND).toInt()
}

/** `ring(210, 14, …)` */
private val RING_SIZE = 210.dp
