package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeSize
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.g.GBadgeEarnedSheet
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GSectionHeading
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.g.GWorkoutListItem
import com.nyamnyam.feature.workout.ui.g.GWorkoutVolumeCard
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 운동 완료 화면(시안 S15P31E101-102 1판). 상태와 콜백만 받는다(규칙 screen-no-viewmodel-param).
 * 운동 시간, 운동 스트릭(S15P31E101-358 시안 3장), 완료 세트 요약, 전송 상태를 보인다. PR 같은 제공값이 없는 자리는 그리지 않는다(플랜 결정 5).
 */
@Composable
fun GWorkoutFinishScreen(
    uiState: WorkoutFinishUiState,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onApplyToRoutine: () -> Unit = {},
    onApplyConfirmed: () -> Unit = {},
    onApplyDismissed: () -> Unit = {},
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background)) {
        GCharacter("heart", Modifier.fillMaxWidth().padding(top = 40.dp).size(150.dp), contentDescription = null)
    }
    GSheet(onDismiss = onDone, title = stringResource(R.string.finish_title)) {
        val result = uiState.result
        when {
            uiState.isLoading -> Unit
            result == null -> gNotFound()
            else -> gResultContent(result, uiState.streak)
        }
        if (result != null) gRoutineApply(uiState.routineApply, onApplyToRoutine)
        if (!uiState.isLoading) {
            GButton(
                stringResource(if (result == null) R.string.finish_go_home else R.string.finish_confirm),
                onDone,
                Modifier.fillMaxWidth(),
            )
        }
    }
    if (uiState.routineApply.confirming) {
        KkugiAlertDialog(
            title = stringResource(R.string.finish_apply_confirm_title),
            description = stringResource(R.string.finish_apply_confirm_description),
            onDismissRequest = onApplyDismissed,
            confirmText = stringResource(R.string.finish_apply_confirm),
            onConfirm = onApplyConfirmed,
        )
    }
    uiState.result?.let { result ->
        var badgeIndex by rememberSaveable(result.clientId) { mutableIntStateOf(0) }
        result.newBadges.getOrNull(badgeIndex)?.let { badge ->
            key(badgeIndex) {
                GBadgeEarnedSheet(
                    title = "${badge.name} 뱃지를 받았어요",
                    description = badge.description,
                    earnedOn = OffsetDateTime.parse(badge.earnedAt).format(DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)),
                    onDismiss = { badgeIndex++ },
                )
            }
        }
    }
}

/** "루틴에 반영하기"와 결과 안내(D51, S15P31E101-491). 루틴이 삭제되면 버튼 없이 안내만 남는다 */
@Composable
private fun gRoutineApply(
    apply: RoutineApply,
    onApply: () -> Unit,
) {
    val modifier = Modifier.fillMaxWidth()
    apply.notice?.let { GCallout(text = stringResource(it.message()), modifier = modifier) }
    if (apply.visible) {
        GButton(stringResource(R.string.finish_apply_routine), onApply, modifier, enabled = apply.enabled, tone = GButtonTone.Outline)
    }
}

private fun RoutineApplyNotice.message(): Int =
    when (this) {
        RoutineApplyNotice.APPLIED -> R.string.finish_apply_applied
        RoutineApplyNotice.SAME -> R.string.finish_apply_same
        RoutineApplyNotice.NO_MATCH -> R.string.finish_apply_no_match
        RoutineApplyNotice.GONE -> R.string.finish_apply_gone
        RoutineApplyNotice.CONNECTION -> R.string.finish_apply_connection
        RoutineApplyNotice.FAILED -> R.string.finish_apply_failed
    }

@Composable
private fun gResultContent(
    result: FinishResult,
    streak: FinishStreak?,
) {
    val spacing = GTheme.spacing
    val colors = GTheme.colors
    val typography = GTheme.typography
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = spacing.medium),
        verticalArrangement = Arrangement.spacedBy(spacing.gap),
    ) {
        Column(modifier = Modifier.padding(start = spacing.gutter, end = spacing.gutter, top = spacing.medium)) {
            Text(
                text = stringResource(R.string.finish_heading),
                modifier = Modifier.semantics { heading() },
                style = typography.hero.copy(fontWeight = FontWeight.Bold),
                color = colors.text,
            )
            Text(
                text = result.routineName ?: stringResource(R.string.workout_free_title),
                modifier = Modifier.padding(top = spacing.tiny),
                style = typography.body,
                color = colors.muted,
            )
        }
        GCard(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
            color = GTheme.colors.primarySoft,
        ) {
            Text(stringResource(R.string.finish_duration_label), style = typography.body.copy(fontWeight = FontWeight.Bold))
            Text(gFormatElapsed(result.elapsed), style = typography.hero.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
            Text(
                text = stringResource(R.string.finish_time_range, G_TIME.format(result.startedAt), G_TIME.format(result.endedAt)),
                style = typography.caption.copy(fontFeatureSettings = "tnum"),
                color = colors.muted,
            )
        }
        GWorkoutVolumeCard(result.totalVolumeKg, Modifier.padding(horizontal = spacing.gutter))
        if (result.newRecords.isNotEmpty()) {
            GSectionHeading(title = stringResource(R.string.finish_new_records))
            result.newRecords.forEach { record ->
                val description =
                    stringResource(R.string.personal_record_description, record.exerciseName, record.reps, record.weightKg.toString())
                GCard(
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = spacing.gutter).clearAndSetSemantics {
                            contentDescription =
                                description
                        },
                    color = colors.primarySoft,
                ) {
                    Text(record.exerciseName, style = typography.section)
                    Text(stringResource(R.string.personal_record_value, record.reps, record.weightKg.toString()), style = typography.body)
                }
            }
        }
        streak?.let { gStreakCard(it) }
        Column {
            GSectionHeading(
                title = stringResource(R.string.finish_sets_title),
                trailing = {
                    Text(
                        text = stringResource(R.string.finish_sets_summary, result.exercises.size, result.completedSets),
                        style = typography.caption,
                        color = colors.muted,
                    )
                },
            )
            result.exercises.forEach { exercise ->
                GWorkoutListItem(
                    title = exercise.name,
                    suffix = {
                        Text(
                            text = stringResource(R.string.routine_set_label, exercise.completedSets),
                            style = typography.body,
                            color = colors.muted,
                        )
                    },
                )
            }
        }
        gUploadCard(result.uploadState, result.rejectCode)
    }
}

/** 전송 상태는 배지 글자가 상태 이름이라 색만으로 구분하지 않는다(DESIGN 7장) */
@Composable
private fun gUploadCard(
    state: WorkoutSessionState,
    rejectCode: String?,
) {
    val (label, description, tone) =
        when (state) {
            WorkoutSessionState.UPLOADING ->
                Triple(R.string.finish_upload_uploading, R.string.finish_upload_uploading_description, KkugiBadgeTone.Informative)
            WorkoutSessionState.SAVED ->
                Triple(R.string.finish_upload_saved, R.string.finish_upload_saved_description, KkugiBadgeTone.Positive)
            WorkoutSessionState.NEEDS_ATTENTION ->
                Triple(
                    R.string.finish_upload_needs_attention,
                    rejectReasonRes(rejectCode) ?: R.string.finish_upload_needs_attention_description,
                    KkugiBadgeTone.Warning,
                )
            // 진행 중은 결과가 되지 않는다(toResult)
            WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.IN_PROGRESS ->
                Triple(R.string.finish_upload_pending, R.string.finish_upload_pending_description, KkugiBadgeTone.Neutral)
        }
    val icon =
        when (state) {
            WorkoutSessionState.SAVED -> KkugiIcons.checkmarkCircleFill
            WorkoutSessionState.NEEDS_ATTENTION -> KkugiIcons.exclamationmarkCircleFill
            else -> null
        }
    val spacing = GTheme.spacing
    GCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.tiny)) {
            Text(stringResource(R.string.finish_upload_label), style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
            KkugiBadge(text = stringResource(label), tone = tone, size = KkugiBadgeSize.Large, prefixIcon = icon)
            Text(
                text = stringResource(description),
                modifier = Modifier.padding(top = spacing.tiny),
                style = GTheme.typography.body,
                color = GTheme.colors.muted,
            )
        }
    }
}

/** 숫자는 마지막 서버 값이다. 대기·반영 중은 배지 글자로, 달성은 체크와 글자로 알린다(DESIGN 7장, Q-WORKOUT-19) */
@Composable
private fun gStreakCard(streak: FinishStreak) {
    val spacing = GTheme.spacing
    val typography = GTheme.typography
    GCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            GFlame(Modifier.size(64.dp))
            Text(stringResource(R.string.finish_streak_label), style = typography.body.copy(fontWeight = FontWeight.Bold))
            streak.weeks?.let {
                Text(
                    text = stringResource(R.string.finish_streak_weeks, it),
                    style = typography.hero.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                )
            }
            when (streak.status) {
                StreakStatus.WAITING -> {
                    KkugiBadge(text = stringResource(R.string.finish_streak_waiting), size = KkugiBadgeSize.Large)
                    gStreakText(
                        stringResource(
                            if (streak.weeks == null) R.string.finish_streak_unknown else R.string.finish_streak_waiting_description,
                        ),
                    )
                }
                StreakStatus.REFLECTING -> {
                    KkugiBadge(
                        text = stringResource(R.string.finish_streak_reflecting),
                        tone = KkugiBadgeTone.Informative,
                        size = KkugiBadgeSize.Large,
                    )
                    gStreakText(stringResource(R.string.finish_streak_reflecting_description))
                }
                StreakStatus.SHOWN -> gShownGoal(streak)
            }
        }
    }
}

@Composable
private fun gShownGoal(streak: FinishStreak) {
    if (streak.weeks == null) {
        gStreakText(stringResource(R.string.finish_streak_unknown))
        return
    }
    val goal = streak.goal ?: return
    if (!goal.configured) {
        gStreakText(stringResource(R.string.finish_streak_no_goal))
        return
    }
    val progress = goal.progress ?: return
    val target = goal.thisWeek?.targetCount ?: return
    if (progress.achieved) {
        KkugiBadge(
            text = stringResource(R.string.weekly_goal_achieved),
            tone = KkugiBadgeTone.Positive,
            size = KkugiBadgeSize.Large,
            prefixIcon = KkugiIcons.checkmarkCircleFill,
        )
        gStreakText(stringResource(R.string.finish_streak_this_week, progress.countedCount, target))
    } else {
        gStreakText(
            stringResource(R.string.finish_streak_this_week_remaining, progress.countedCount, target, target - progress.countedCount),
        )
    }
}

@Composable
private fun gStreakText(text: String) = Text(text, style = GTheme.typography.body, color = GTheme.colors.muted)

/** 빈 상태: 점선 빈 칸과 한 줄 안내(design-system 4장). 버튼은 하단 고정 영역에 둔다 */
@Composable
private fun gNotFound() {
    val stroke = GTheme.colors.line
    val radius = GTheme.radius.card
    Column(
        modifier =
            Modifier
                .padding(horizontal = GTheme.spacing.gutter, vertical = GTheme.spacing.small)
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
                }.padding(horizontal = GTheme.spacing.medium, vertical = GTheme.spacing.xlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.finish_not_found), style = GTheme.typography.body, color = GTheme.colors.muted)
    }
}

/** 분 단위로 내림한다(플랜 결정 2) */
@Composable
private fun gFormatElapsed(elapsed: Duration): String {
    val minutes = elapsed.toMinutes()
    return when {
        minutes < 1 -> stringResource(R.string.finish_duration_under_minute)
        minutes < G_MINUTES_PER_HOUR -> stringResource(R.string.finish_duration_minutes, minutes.toInt())
        else ->
            stringResource(
                R.string.finish_duration_hours_minutes,
                (minutes / G_MINUTES_PER_HOUR).toInt(),
                (minutes % G_MINUTES_PER_HOUR).toInt(),
            )
    }
}

private const val G_MINUTES_PER_HOUR = 60L
private val G_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
