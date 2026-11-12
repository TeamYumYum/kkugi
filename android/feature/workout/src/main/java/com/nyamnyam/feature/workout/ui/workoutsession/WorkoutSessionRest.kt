package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.canExtend
import com.nyamnyam.feature.workout.data.model.canShorten
import com.nyamnyam.feature.workout.data.model.setAt
import java.time.Duration
import java.time.Instant

// 휴식 화면(시안 G W6, S15P31E101-642)

/** W6 휴식: 큰 고리와 남은 시간, −15초·+15초, 다음 세트 카드, 휴식 건너뛰기 */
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
    val remaining = ((remainingMillis + REST_MILLIS_PER_SECOND - 1) / REST_MILLIS_PER_SECOND).toInt()
    val startedAt = session.setAt(SessionPosition(rest.exerciseOrder, rest.setNo))?.completedAt
    val totalMillis = startedAt?.let { Duration.between(it, rest.endsAt).toMillis() } ?: remainingMillis
    val totalSeconds = ((totalMillis + REST_MILLIS_PER_SECOND / 2) / REST_MILLIS_PER_SECOND).toInt()
    Column(Modifier.fillMaxSize()) {
        GAppBar(title = sessionTitle(uiState, now), onBack = actions.onBack, navigationIcon = "x")
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GTheme.spacing.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GText(
                stringResource(R.string.session_rest_title),
                Modifier.padding(top = 6.dp),
                style = GTheme.typography.lbl,
                color = GTheme.colors.muted,
            )
            RestRing(
                fraction = if (totalMillis > 0) remainingMillis.toFloat() / totalMillis else 0f,
                remaining = remaining,
                totalSeconds = totalSeconds,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GChip(
                    stringResource(R.string.session_rest_minus),
                    selected = false,
                    onClick = { actions.onRestAdjust(false) },
                    enabled = rest.canShorten(now),
                )
                GChip(
                    stringResource(R.string.session_rest_plus),
                    selected = false,
                    onClick = { actions.onRestAdjust(true) },
                    enabled = rest.canExtend(now),
                )
            }
            NextSetCard(uiState)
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

/** `ring(220,14,…)`: 남은 비율 고리와 가운데 큰 숫자, "1분 30초 중" */
@Composable
private fun RestRing(
    fraction: Float,
    remaining: Int,
    totalSeconds: Int,
) {
    val colors = GTheme.colors
    val description = stringResource(R.string.session_rest_remaining_description, remaining / 60, remaining % 60)
    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val area = Size(size.width - stroke, size.height - stroke)
            drawArc(colors.primarySoft, 0f, 360f, false, Offset(inset, inset), area, style = Stroke(stroke))
            drawArc(
                colors.primary,
                -90f,
                fraction.coerceIn(0f, 1f) * 360f,
                false,
                Offset(inset, inset),
                area,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GText(
                stringResource(R.string.session_rest_timer, remaining / 60, remaining % 60),
                Modifier.semantics { contentDescription = description },
                style = GTheme.typography.display.copy(fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 52.sp),
                maxLines = 1,
            )
            GText(
                stringResource(R.string.session_rest_of_total, durationText(totalSeconds)),
                color = GTheme.colors.muted,
            )
        }
    }
}

/** 예: 1분 30초, 2분, 45초 */
@Composable
private fun durationText(seconds: Int): String =
    when {
        seconds < 60 -> stringResource(R.string.session_duration_seconds, seconds)
        seconds % 60 == 0 -> stringResource(R.string.session_duration_minutes, seconds / 60)
        else -> stringResource(R.string.session_duration_minutes_seconds, seconds / 60, seconds % 60)
    }

/** 휴식 뒤에 할 세트: "다음 · 4세트", 종목과 목표, 지난번 값 */
@Composable
private fun NextSetCard(uiState: WorkoutSessionUiState) {
    val exercise = uiState.currentExercise ?: return
    val set = uiState.currentSet?.takeIf { it.status == SetStatus.PENDING } ?: return
    val number = exercise.visibleSets().firstOrNull { it.value.setNo == set.setNo }?.index ?: set.setNo
    GCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                GText(stringResource(R.string.session_rest_next, number), style = GTheme.typography.lbl, color = GTheme.colors.muted)
                GText(
                    stringResource(R.string.session_rest_next_value, exercise.exerciseName, actualText(exercise, set.target)),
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
