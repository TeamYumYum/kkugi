package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeSize
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 운동 완료 화면(시안 S15P31E101-102 1판). 상태와 콜백만 받는다(규칙 screen-no-viewmodel-param).
 * 운동 시간, 운동 스트릭(S15P31E101-358 시안 3장), 완료 세트 요약, 전송 상태를 보인다. PR 같은 제공값이 없는 자리는 그리지 않는다(플랜 결정 5).
 */
@Composable
fun WorkoutFinishScreen(
    uiState: WorkoutFinishUiState,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(title = stringResource(R.string.finish_title))
        val result = uiState.result
        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                uiState.isLoading -> Unit
                result == null -> NotFound()
                else -> ResultContent(result, uiState.streak)
            }
        }
        if (!uiState.isLoading) {
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                KkugiButton(
                    text = stringResource(if (result == null) R.string.finish_go_home else R.string.finish_confirm),
                    onClick = onDone,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ResultContent(
    result: FinishResult,
    streak: FinishStreak?,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = spacing.x4),
        verticalArrangement = Arrangement.spacedBy(spacing.componentDefault),
    ) {
        Column(modifier = Modifier.padding(start = spacing.globalGutter, end = spacing.globalGutter, top = spacing.navToTitle)) {
            Text(
                text = stringResource(R.string.finish_heading),
                modifier = Modifier.semantics { heading() },
                style = typography.t9.copy(fontWeight = FontWeight.Bold),
                color = colors.fgNeutral,
            )
            Text(
                text = result.routineName ?: stringResource(R.string.workout_free_title),
                modifier = Modifier.padding(top = spacing.betweenText),
                style = typography.t5,
                color = colors.fgNeutralMuted,
            )
        }
        KkugiCard(style = KkugiCardStyle.BrandTint, modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter)) {
            Text(stringResource(R.string.finish_duration_label), style = typography.t4.copy(fontWeight = FontWeight.Bold))
            Text(formatElapsed(result.elapsed), style = typography.t9.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
            Text(
                text = stringResource(R.string.finish_time_range, TIME.format(result.startedAt), TIME.format(result.endedAt)),
                style = typography.t3.copy(fontFeatureSettings = "tnum"),
                color = colors.fgNeutralMuted,
            )
        }
        val volume =
            stringResource(R.string.workout_volume_value, NumberFormat.getIntegerInstance(Locale.KOREA).format(result.totalVolumeKg))
        val description = stringResource(R.string.workout_volume_description, volume)
        KkugiCard(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.globalGutter)
                    .semantics(mergeDescendants = true) { contentDescription = description },
        ) {
            Text(stringResource(R.string.workout_volume_label), style = typography.t4.copy(fontWeight = FontWeight.Bold))
            Text(volume, style = typography.t9.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
            Text(stringResource(R.string.workout_volume_hint), style = typography.t3, color = colors.fgNeutralMuted)
        }
        streak?.let { StreakCard(it) }
        Column {
            KkugiSectionHeader(
                title = stringResource(R.string.finish_sets_title),
                trailing = {
                    Text(
                        text = stringResource(R.string.finish_sets_summary, result.exercises.size, result.completedSets),
                        style = typography.t3,
                        color = colors.fgNeutralMuted,
                    )
                },
            )
            result.exercises.forEach { exercise ->
                KkugiListItem(
                    title = exercise.name,
                    suffix = {
                        Text(
                            text = stringResource(R.string.routine_set_label, exercise.completedSets),
                            style = typography.t5,
                            color = colors.fgNeutralMuted,
                        )
                    },
                )
            }
        }
        UploadCard(result.uploadState, result.rejectCode)
    }
}

/** 전송 상태는 배지 글자가 상태 이름이라 색만으로 구분하지 않는다(DESIGN 7장) */
@Composable
private fun UploadCard(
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
    val spacing = KkugiTheme.spacing
    KkugiCard(modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.x1)) {
            Text(stringResource(R.string.finish_upload_label), style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Bold))
            KkugiBadge(text = stringResource(label), tone = tone, size = KkugiBadgeSize.Large, prefixIcon = icon)
            Text(
                text = stringResource(description),
                modifier = Modifier.padding(top = spacing.x1),
                style = KkugiTheme.typography.t4,
                color = KkugiTheme.colors.fgNeutralMuted,
            )
        }
    }
}

/** 숫자는 마지막 서버 값이다. 대기·반영 중은 배지 글자로, 달성은 체크와 글자로 알린다(DESIGN 7장, Q-WORKOUT-19) */
@Composable
private fun StreakCard(streak: FinishStreak) {
    val spacing = KkugiTheme.spacing
    val typography = KkugiTheme.typography
    KkugiCard(modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
            Text(stringResource(R.string.finish_streak_label), style = typography.t4.copy(fontWeight = FontWeight.Bold))
            streak.weeks?.let {
                Text(
                    text = stringResource(R.string.finish_streak_weeks, it),
                    style = typography.t9.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                )
            }
            when (streak.status) {
                StreakStatus.WAITING -> {
                    KkugiBadge(text = stringResource(R.string.finish_streak_waiting), size = KkugiBadgeSize.Large)
                    StreakText(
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
                    StreakText(stringResource(R.string.finish_streak_reflecting_description))
                }
                StreakStatus.SHOWN -> ShownGoal(streak)
            }
        }
    }
}

@Composable
private fun ShownGoal(streak: FinishStreak) {
    if (streak.weeks == null) {
        StreakText(stringResource(R.string.finish_streak_unknown))
        return
    }
    val goal = streak.goal ?: return
    if (!goal.configured) {
        StreakText(stringResource(R.string.finish_streak_no_goal))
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
        StreakText(stringResource(R.string.finish_streak_this_week, progress.countedCount, target))
    } else {
        StreakText(
            stringResource(R.string.finish_streak_this_week_remaining, progress.countedCount, target, target - progress.countedCount),
        )
    }
}

@Composable
private fun StreakText(text: String) = Text(text, style = KkugiTheme.typography.t4, color = KkugiTheme.colors.fgNeutralMuted)

/** 빈 상태: 점선 빈 칸과 한 줄 안내(design-system 4장). 버튼은 하단 고정 영역에 둔다 */
@Composable
private fun NotFound() {
    val stroke = KkugiTheme.colors.strokeNeutralWeak
    val radius = KkugiTheme.radius.r4
    Column(
        modifier =
            Modifier
                .padding(horizontal = KkugiTheme.spacing.globalGutter, vertical = KkugiTheme.spacing.x2)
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
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.finish_not_found), style = KkugiTheme.typography.t5, color = KkugiTheme.colors.fgNeutralMuted)
    }
}

/** 분 단위로 내림한다(플랜 결정 2) */
@Composable
private fun formatElapsed(elapsed: Duration): String {
    val minutes = elapsed.toMinutes()
    return when {
        minutes < 1 -> stringResource(R.string.finish_duration_under_minute)
        minutes < MINUTES_PER_HOUR -> stringResource(R.string.finish_duration_minutes, minutes.toInt())
        else ->
            stringResource(
                R.string.finish_duration_hours_minutes,
                (minutes / MINUTES_PER_HOUR).toInt(),
                (minutes % MINUTES_PER_HOUR).toInt(),
            )
    }
}

private const val MINUTES_PER_HOUR = 60L
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun WorkoutFinishScreenPreview() {
    val start = Instant.parse("2026-10-28T01:00:00Z")
    KkugiTheme {
        WorkoutFinishScreen(
            uiState =
                WorkoutFinishUiState(
                    isLoading = false,
                    result =
                        FinishResult(
                            routineName = "상체 A",
                            startedAt = start,
                            endedAt = start.plusSeconds(3900),
                            elapsed = Duration.ofMinutes(65),
                            exercises = listOf(FinishedExercise("벤치프레스", 4), FinishedExercise("랫 풀다운", 3)),
                            uploadState = WorkoutSessionState.PENDING_UPLOAD,
                        ),
                    streak = FinishStreak(weeks = 2, goal = null, status = StreakStatus.WAITING),
                ),
            onDone = {},
        )
    }
}
