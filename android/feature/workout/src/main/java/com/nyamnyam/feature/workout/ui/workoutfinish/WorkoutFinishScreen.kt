package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GBadgeEarnedSheet
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GWeekMark
import com.nyamnyam.designsystem.g.GWeekMarkState
import com.nyamnyam.designsystem.g.GWeekMarks
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.g.GWorkoutMetric
import com.nyamnyam.feature.workout.ui.g.GWorkoutMetrics
import com.nyamnyam.feature.workout.ui.g.volumeMetric
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import java.math.BigDecimal
import java.time.Duration
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 운동 완료 화면(시안 G W8, 플랜 S15P31E101-644 결정 1-5). 상태와 콜백만 받는다(규칙 screen-no-viewmodel-param).
 * 불꽃과 운동 스트릭 문장, 최근 5주 표시, 운동 시간·총 볼륨, 새 기록, 전송 상태, 루틴 반영, 확인 순서로 보인다.
 * 소모 칼로리와 코칭 문구는 그리지 않는다.
 */
@Composable
fun WorkoutFinishScreen(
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
    GSheet(onDismiss = onDone) {
        val result = uiState.result
        when {
            uiState.isLoading -> Unit
            result == null -> finishNotFound()
            else -> finishResult(result, uiState.streak, uiState.weeks)
        }
        if (result != null) finishRoutineApply(uiState.routineApply, onApplyToRoutine)
        if (!uiState.isLoading) {
            GButton(
                stringResource(if (result == null) R.string.finish_go_home else R.string.finish_confirm),
                onDone,
                Modifier.fillMaxWidth(),
            )
        }
    }
    if (uiState.routineApply.confirming) {
        GConfirmDialog(
            title = stringResource(R.string.finish_apply_confirm_title),
            confirmLabel = stringResource(R.string.finish_apply_confirm),
            onConfirm = onApplyConfirmed,
            dismissLabel = stringResource(R.string.finish_apply_cancel),
            onDismiss = onApplyDismissed,
            message = stringResource(R.string.finish_apply_confirm_description),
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
private fun finishRoutineApply(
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
private fun finishResult(
    result: FinishResult,
    streak: FinishStreak?,
    weeks: List<FinishWeek>?,
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        finishStreakHero(streak)
        weeks?.let { finishWeekMarks(it, streak?.goal?.progress?.achieved == true) }
        GWorkoutMetrics(
            metrics =
                listOf(
                    GWorkoutMetric(stringResource(R.string.finish_duration_label), finishElapsed(result.elapsed)),
                    volumeMetric(stringResource(R.string.workout_volume_label), result.totalVolumeKg),
                ),
            color = GTheme.colors.background,
            shadow = false,
        )
        if (result.newRecords.isNotEmpty()) finishNewRecords(result)
        finishUploadState(result.uploadState, result.rejectCode)
    }
}

/**
 * 불꽃 80 위에 굵은 숫자, 아래에 "N주째 꾸준히 운동하고 있어요!"(결정 1). 숫자는 마지막 서버 값이며 폰에서 늘리지 않는다.
 * 스트릭을 모르거나 0이면 "운동을 마쳤어요"만 보인다. 대기·반영 중 안내는 문장 아래 작은 글자로 둔다(REQ-WORKOUT-25)
 */
@Composable
private fun finishStreakHero(streak: FinishStreak?) {
    val weeks = streak?.weeks?.takeIf { it > 0 }
    Box(Modifier.size(width = 110.dp, height = 92.dp).padding(top = 4.dp)) {
        GFlame(Modifier.align(Alignment.TopCenter), color = GTheme.colors.weekMark, size = 80.dp)
        if (weeks != null) {
            GText(
                weeks.toString(),
                Modifier.align(Alignment.BottomCenter).clearAndSetSemantics { },
                style = GTheme.typography.streak.copy(fontSize = 38.sp, fontWeight = FontWeight.Black),
                textAlign = TextAlign.Center,
            )
        }
    }
    val sentence =
        if (weeks == null) {
            stringResource(R.string.finish_heading)
        } else {
            stringResource(R.string.finish_streak_sentence, stringResource(R.string.finish_streak_weeks_count, weeks))
        }
    val bold = weeks?.let { stringResource(R.string.finish_streak_weeks_count, it) }
    Text(
        text =
            buildAnnotatedString {
                if (bold != null && sentence.startsWith(bold)) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
                    append(sentence.removePrefix(bold))
                } else {
                    append(sentence)
                }
            },
        modifier = Modifier.semantics { heading() },
        style = GTheme.typography.body.copy(fontSize = 14.5.sp),
        color = GTheme.colors.text,
        textAlign = TextAlign.Center,
    )
    streak?.let { finishStreakNote(it) }?.let {
        GText(it, style = GTheme.typography.caption, color = GTheme.colors.muted, textAlign = TextAlign.Center)
    }
}

/** 스트릭 상태 안내. 확인한 서버 값이고 이번 주 진행을 알 수 있으면 진행을 보인다 */
@Composable
private fun finishStreakNote(streak: FinishStreak): String? =
    when (streak.status) {
        StreakStatus.WAITING ->
            stringResource(if (streak.weeks == null) R.string.finish_streak_unknown else R.string.finish_streak_waiting_description)
        StreakStatus.REFLECTING -> stringResource(R.string.finish_streak_reflecting_description)
        StreakStatus.SHOWN -> finishShownGoal(streak)
    }

@Composable
private fun finishShownGoal(streak: FinishStreak): String? {
    if (streak.weeks == null) return stringResource(R.string.finish_streak_unknown)
    val goal = streak.goal ?: return null
    if (!goal.configured) return stringResource(R.string.finish_streak_no_goal)
    val progress = goal.progress ?: return null
    val target = goal.thisWeek?.targetCount ?: return null
    return if (progress.achieved) {
        stringResource(R.string.finish_streak_this_week_achieved, progress.countedCount, target)
    } else {
        stringResource(R.string.finish_streak_this_week_remaining, progress.countedCount, target, target - progress.countedCount)
    }
}

/** 최근 5주(결정 2). 날짜는 주의 월요일 "M/d"이고, 보조기술에는 달성 여부를 글로 읽는다 */
@Composable
private fun finishWeekMarks(
    weeks: List<FinishWeek>,
    currentAchieved: Boolean,
) {
    GWeekMarks(
        weeks.map { week ->
            val month = week.weekStartDate.monthValue
            val day = week.weekStartDate.dayOfMonth
            when (week.state) {
                FinishWeekState.DONE ->
                    GWeekMark(
                        stringResource(R.string.finish_week_label, month, day),
                        GWeekMarkState.Done,
                        stringResource(R.string.finish_week_done, month, day),
                    )
                FinishWeekState.MISSED ->
                    GWeekMark(
                        stringResource(R.string.finish_week_label, month, day),
                        GWeekMarkState.Empty,
                        stringResource(R.string.finish_week_missed, month, day),
                    )
                FinishWeekState.NONE ->
                    GWeekMark(
                        stringResource(R.string.finish_week_label, month, day),
                        GWeekMarkState.Empty,
                        stringResource(R.string.finish_week_none, month, day),
                    )
                FinishWeekState.CURRENT ->
                    GWeekMark(
                        stringResource(R.string.finish_week_label, month, day),
                        GWeekMarkState.Current,
                        stringResource(if (currentAchieved) R.string.finish_week_current_achieved else R.string.finish_week_current),
                    )
            }
        },
    )
}

/** 새 기록 카드(결정 4). 업로드 응답의 새 기록만 보이며 이전 값과의 차이나 다음 무게 제안은 없다 */
@Composable
private fun finishNewRecords(result: FinishResult) {
    val descriptions =
        result.newRecords.map {
            stringResource(R.string.personal_record_description, it.exerciseName, it.reps, it.weightKg.weightText())
        }
    val shape = RoundedCornerShape(GTheme.radius.card)
    GCard(
        modifier =
            Modifier
                .fillMaxWidth()
                .border(1.5.dp, GTheme.colors.pinkSoft, shape)
                .clearAndSetSemantics { contentDescription = descriptions.joinToString(" ") },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        shadow = false,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GCharacter("heart", Modifier.size(44.dp), contentDescription = null)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                result.newRecords.forEach { record ->
                    GText(
                        stringResource(R.string.finish_new_record_title, record.exerciseName, record.weightKg.weightText()),
                        style =
                            GTheme.typography.body
                                .copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                .gNum(),
                    )
                    GText(
                        stringResource(R.string.finish_new_record_reps, record.reps),
                        style = GTheme.typography.body.copy(fontSize = 12.5.sp),
                        color = GTheme.colors.muted,
                    )
                }
            }
        }
    }
}

/** 전송 상태(D42). 색이 아니라 상태 이름 글자로 구분한다(DESIGN 7장) */
@Composable
private fun finishUploadState(
    state: WorkoutSessionState,
    rejectCode: String?,
) {
    val (label, description) =
        when (state) {
            WorkoutSessionState.UPLOADING -> R.string.finish_upload_uploading to R.string.finish_upload_uploading_description
            WorkoutSessionState.SAVED -> R.string.finish_upload_saved to R.string.finish_upload_saved_description
            WorkoutSessionState.NEEDS_ATTENTION ->
                R.string.finish_upload_needs_attention to
                    (rejectReasonRes(rejectCode) ?: R.string.finish_upload_needs_attention_description)
            // 진행 중은 결과가 되지 않는다(toResult)
            WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.IN_PROGRESS ->
                R.string.finish_upload_pending to R.string.finish_upload_pending_description
        }
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GText(
            stringResource(R.string.finish_upload_state, stringResource(label)),
            style = GTheme.typography.caption.copy(fontWeight = FontWeight.Bold),
            color = if (state == WorkoutSessionState.NEEDS_ATTENTION) GTheme.colors.danger else GTheme.colors.subtleText,
            textAlign = TextAlign.Center,
        )
        GText(stringResource(description), style = GTheme.typography.caption, color = GTheme.colors.muted, textAlign = TextAlign.Center)
    }
}

/** 찾을 수 없음: 점선 빈 칸과 한 줄 안내(design-system 4장). 버튼은 시트 아래에 둔다 */
@Composable
private fun finishNotFound() {
    val stroke = GTheme.colors.line
    val radius = GTheme.radius.card
    Column(
        modifier =
            Modifier
                .padding(vertical = GTheme.spacing.small)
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
        GText(text = stringResource(R.string.finish_not_found), color = GTheme.colors.muted)
    }
}

/** 분 단위로 내림한다(플랜 S15P31E101-102 결정 2) */
@Composable
private fun finishElapsed(elapsed: Duration): String {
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

/** 82.50 → 82.5, 110.00 → 110 */
private fun BigDecimal.weightText(): String = stripTrailingZeros().toPlainString()

private const val MINUTES_PER_HOUR = 60L
