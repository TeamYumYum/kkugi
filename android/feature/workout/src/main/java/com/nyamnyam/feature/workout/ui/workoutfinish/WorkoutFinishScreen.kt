package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.Role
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
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.SEOUL
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.recordlist.RecordChipGray
import com.nyamnyam.feature.workout.ui.recordlist.RecordFaint
import com.nyamnyam.feature.workout.ui.recordlist.RecordLineIcon
import com.nyamnyam.feature.workout.ui.recordlist.RecordOutline
import com.nyamnyam.feature.workout.ui.recordlist.RecordPinkInk
import com.nyamnyam.feature.workout.ui.recordlist.RecordPinkLine
import com.nyamnyam.feature.workout.ui.recordlist.RecordSoftFill
import com.nyamnyam.feature.workout.ui.recordlist.RecordStat
import com.nyamnyam.feature.workout.ui.recordlist.RecordStatCard
import com.nyamnyam.feature.workout.ui.recordlist.RecordStatusChip
import com.nyamnyam.feature.workout.ui.recordlist.recordThousands
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import com.nyamnyam.feature.workout.ui.recordlist.withJosa
import com.nyamnyam.feature.workout.ui.workouthome.WorkoutLength
import com.nyamnyam.feature.workout.ui.workouthome.workoutLength
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 운동 완료 화면(화면 설계 2 W8′-1·W8′-2·W40·W41·W42). 상태와 콜백만 받는다(규칙 screen-no-viewmodel-param).
 * 연결이 없으면 맨 위에 안내 띠, 불꽃과 운동 스트릭 문장, 최근 5주, 전송 상태 줄, 운동 시간·완료 세트·총 볼륨, 새 기록,
 * 루틴 반영 줄, "기록 보기"와 "확인" 순서로 보인다. 소모 칼로리는 그리지 않는다.
 *
 * @param onOpenRoutine 반영 결과 시트(W40)의 "루틴 보기". 루틴 편집(W3)으로 간다. null이면 단추를 그리지 않는다
 */
@Composable
fun WorkoutFinishScreen(
    uiState: WorkoutFinishUiState,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onApplyToRoutine: () -> Unit = {},
    onApplyConfirmed: () -> Unit = {},
    onApplyDismissed: () -> Unit = {},
    onOpenRecord: ((String) -> Unit)? = null,
    onAppliedSheetDismissed: () -> Unit = {},
    onOpenRoutine: ((Long) -> Unit)? = null,
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background)) {
        GCharacter("heart", Modifier.fillMaxWidth().padding(top = 40.dp).size(150.dp), contentDescription = null)
    }
    GSheet(onDismiss = onDone) {
        val result = uiState.result
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                uiState.isLoading -> Unit
                result == null -> finishNotFound()
                else -> finishResult(result, uiState)
            }
            if (result != null) finishRoutineApply(uiState.routineApply, onApplyToRoutine)
        }
        if (!uiState.isLoading) {
            val confirm = stringResource(if (result == null) R.string.finish_go_home else R.string.finish_confirm)
            // 결과에서 바로 이번 기록 상세로 간다(화면 설계 2 W8′-1, 흐름 점검 "W8 → W9 1탭")
            if (result != null && onOpenRecord != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                    GButton(
                        stringResource(R.string.finish_open_record),
                        { onOpenRecord(result.clientId) },
                        Modifier.weight(1f),
                        tone = GButtonTone.Neutral,
                    )
                    GButton(confirm, onDone, Modifier.weight(1.3f))
                }
            } else {
                GButton(confirm, onDone, Modifier.fillMaxWidth())
            }
        }
    }
    val apply = uiState.routineApply
    if (apply.confirming) {
        GConfirmDialog(
            title = stringResource(R.string.w_finish_confirm_title, apply.routineName.withJosa("이", "가")),
            confirmLabel = stringResource(R.string.w_finish_confirm_apply),
            onConfirm = onApplyConfirmed,
            dismissLabel = stringResource(R.string.finish_apply_cancel),
            onDismiss = onApplyDismissed,
            message = confirmMessage(apply.confirmChanges),
        )
    }
    apply.applied?.let { plan ->
        finishAppliedSheet(apply.routineName, plan, uiState.result?.routineId, onAppliedSheetDismissed, onOpenRoutine)
    }
    uiState.result?.let { result ->
        var badgeIndex by rememberSaveable(result.clientId) { mutableIntStateOf(0) }
        result.newBadges.getOrNull(badgeIndex)?.let { badge ->
            key(badgeIndex) {
                GBadgeEarnedSheet(
                    title = "${badge.name} 배지를 받았어요",
                    newLabel = stringResource(R.string.finish_badge_new_label),
                    description = badge.description,
                    earnedOn = OffsetDateTime.parse(badge.earnedAt).format(DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)),
                    onDismiss = { badgeIndex++ },
                    badgeCode = badge.code,
                )
            }
        }
    }
}

/**
 * 스트릭을 받은 시각(W8′-2 "· 오후 6:12"). 오늘 받았으면 시각만, 다른 날이면 "11월 12일 오후 6:12"처럼 날짜를 붙인다(S15P31E101-668)
 */
internal fun checkedAtText(
    checkedAt: Instant,
    zone: ZoneId = SEOUL,
    today: LocalDate = LocalDate.now(zone),
): String {
    val local = checkedAt.atZone(zone)
    return (if (local.toLocalDate() == today) CHECKED_TIME else CHECKED_DATE_TIME).format(local)
}

private val CHECKED_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
private val CHECKED_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 a h:mm", Locale.KOREAN)

/** 확인한 서버 스트릭인가. 대기·반영 중이면 회색 불꽃과 "확인 중"으로 보인다(W8′-2) */
private val FinishStreak?.confirmed: Boolean get() = this?.status == StreakStatus.SHOWN

@Composable
private fun finishResult(
    result: FinishResult,
    uiState: WorkoutFinishUiState,
) {
    val streak = uiState.streak
    val offline = result.uploadState == WorkoutSessionState.PENDING_UPLOAD
    if (offline) GOfflineBanner(Modifier.fillMaxWidth(), message = stringResource(R.string.w_finish_offline_banner))
    finishStreakHero(streak)
    uiState.weeks?.let { finishWeekMarks(it, streak) }
    if (!streak.confirmed && result.uploadState != WorkoutSessionState.NEEDS_ATTENTION) finishWaitingRow(result.uploadState)
    RecordStatCard(
        stats =
            listOf(
                RecordStat(stringResource(R.string.finish_duration_label), finishElapsed(result.elapsed)),
                RecordStat(
                    stringResource(R.string.w_record_completed_sets),
                    stringResource(R.string.w_record_sets_value, result.completedSets, result.totalSets),
                ),
                stringResource(R.string.workout_volume_value, result.totalVolumeKg.recordThousands()).let { volume ->
                    // 보조기술에는 무게 운동 기준임을 함께 읽는다(REQ-WORKOUT-23)
                    RecordStat(
                        stringResource(R.string.workout_volume_label),
                        volume,
                        weight = 1.15f,
                        description = stringResource(R.string.workout_volume_description, volume),
                    )
                },
            ),
        caption = stringResource(R.string.w_record_summary_weight_only),
        color = RecordSoftFill,
        shadow = false,
    )
    when (result.uploadState) {
        WorkoutSessionState.SAVED -> if (result.newRecords.isNotEmpty()) finishNewRecords(result)
        WorkoutSessionState.NEEDS_ATTENTION -> finishRejected(result.rejectCode)
        // 새 기록은 서버의 이전 기록과 견줘야 해서 올린 뒤에 알린다(W8′-2)
        WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.UPLOADING, WorkoutSessionState.IN_PROGRESS -> finishNewRecordsWaiting()
    }
}

/**
 * 시안 `flameN`: 불꽃 64 위에 32px 900 숫자. 확인한 서버 값이면 분홍, 대기·반영 중이면 회색이며 폰에서 늘리지 않는다(REQ-WORKOUT-25).
 * 아래 문장은 "4주 연속 운동했어요!" 또는 "3주 연속 운동하고 있어요"이고, 스트릭을 모르거나 0이면 "운동을 마쳤어요"만 보인다
 */
@Composable
private fun finishStreakHero(streak: FinishStreak?) {
    val weeks = streak?.weeks?.takeIf { it > 0 }
    val confirmed = streak.confirmed
    Box(Modifier.size(width = 90.dp, height = 74.dp)) {
        GFlame(
            Modifier.align(Alignment.TopCenter),
            color = if (confirmed) GTheme.colors.weekMark else GTheme.colors.controlBorder,
            size = 64.dp,
        )
        if (weeks != null) {
            GText(
                weeks.toString(),
                Modifier.align(Alignment.BottomCenter).offset(y = 6.dp).clearAndSetSemantics { },
                style = GTheme.typography.streak.copy(fontSize = 32.sp, fontWeight = FontWeight.Black),
                textAlign = TextAlign.Center,
            )
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val bold = weeks?.let { stringResource(R.string.finish_streak_weeks, it) }
        val sentence =
            when {
                bold == null -> stringResource(R.string.finish_heading)
                confirmed -> stringResource(R.string.w_finish_streak_done, bold)
                else -> stringResource(R.string.w_finish_streak_ongoing, bold)
            }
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
            GText(it, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted, textAlign = TextAlign.Center)
        }
    }
}

/** 스트릭 아래 작은 줄. 확인한 서버 값이면 이번 주 진행, 대기 중이면 마지막으로 확인한 값이라는 것을 적는다 */
@Composable
private fun finishStreakNote(streak: FinishStreak): String? =
    when (streak.status) {
        StreakStatus.WAITING ->
            when {
                streak.weeks == null -> stringResource(R.string.finish_streak_unknown)
                streak.checkedAt != null -> stringResource(R.string.w_finish_streak_last_known_at, checkedAtText(streak.checkedAt))
                else -> stringResource(R.string.w_finish_streak_last_known)
            }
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
    return when {
        progress.achieved && progress.countedCount == target -> stringResource(R.string.w_finish_goal_filled_today, target)
        progress.achieved -> stringResource(R.string.w_finish_goal_filled, target)
        else -> stringResource(R.string.finish_streak_this_week_remaining, progress.countedCount, target, target - progress.countedCount)
    }
}

/**
 * 최근 5주(결정 2, 시안 `wdots`): 원 30이 간격 10으로 늘어서고 아래에 주의 월요일 "M/d"를 둔다.
 * 지킨 주는 분홍 바탕에 체크, 빈 주는 회색, 이번 주는 확인한 값이면 분홍 바탕에 불꽃이고 대기 중이면 빈 고리와 시계, "확인 중"이다
 */
@Composable
private fun finishWeekMarks(
    weeks: List<FinishWeek>,
    streak: FinishStreak?,
) {
    val colors = GTheme.colors
    val confirmed = streak.confirmed
    val achieved = streak?.goal?.progress?.achieved == true
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        weeks.forEach { week ->
            val month = week.weekStartDate.monthValue
            val day = week.weekStartDate.dayOfMonth
            val checking = week.state == FinishWeekState.CURRENT && !confirmed
            val label =
                if (checking) {
                    stringResource(
                        R.string.w_finish_week_checking,
                    )
                } else {
                    stringResource(R.string.finish_week_label, month, day)
                }
            val description =
                when (week.state) {
                    FinishWeekState.DONE -> stringResource(R.string.finish_week_done, month, day)
                    FinishWeekState.MISSED -> stringResource(R.string.finish_week_missed, month, day)
                    FinishWeekState.NONE -> stringResource(R.string.finish_week_none, month, day)
                    FinishWeekState.CURRENT ->
                        when {
                            checking -> stringResource(R.string.w_finish_week_checking_description)
                            achieved -> stringResource(R.string.finish_week_current_achieved)
                            else -> stringResource(R.string.finish_week_current)
                        }
                }
            Column(
                Modifier.clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val circle = Modifier.size(30.dp)
                when {
                    checking ->
                        Box(
                            circle.background(colors.surface, CircleShape).border(2.dp, colors.controlBorder, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { RecordLineIcon("wait", colors.muted, 15.dp) }
                    week.state == FinishWeekState.CURRENT ->
                        Box(circle.background(colors.weekMark, CircleShape), contentAlignment = Alignment.Center) {
                            GFlame(color = colors.surface, size = 16.dp)
                        }
                    week.state == FinishWeekState.DONE ->
                        Box(circle.background(colors.weekMark, CircleShape), contentAlignment = Alignment.Center) {
                            GIcon("check", null, tint = colors.surface, size = 14.dp)
                        }
                    else -> Box(circle.background(RecordChipGray, CircleShape))
                }
                GText(label, style = GTheme.typography.caption.copy(fontSize = 10.5.sp), color = colors.muted, maxLines = 1)
            }
        }
    }
}

/**
 * 전송 상태 줄(W8′-2): 칩과 할 일. 연결이 없으면 "전송 대기", 올리는 중이거나 저장 뒤 스트릭 판정을 기다리면 "전송 중"이다.
 * 연결되면 자동으로 올리고 이번 주 목표를 다시 확인한다(REQ-WORKOUT-25)
 */
@Composable
private fun finishWaitingRow(state: WorkoutSessionState) {
    val pending = state == WorkoutSessionState.PENDING_UPLOAD
    Row(
        Modifier
            .fillMaxWidth()
            .background(RecordSoftFill, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RecordStatusChip(if (pending) WorkoutSessionState.PENDING_UPLOAD else WorkoutSessionState.UPLOADING)
        GText(
            stringResource(if (pending) R.string.w_finish_waiting_pending else R.string.w_finish_waiting_uploading),
            Modifier.weight(1f),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
            color = GTheme.colors.muted,
        )
    }
}

/** 새 기록 카드(시안 `prCard`): 꾸기와 "새 기록 2개", 종목마다 "벤치프레스 82.5kg × 8회". 업로드 응답의 새 기록만 보인다 */
@Composable
private fun finishNewRecords(result: FinishResult) {
    val lines =
        result.newRecords.map {
            stringResource(R.string.w_finish_new_record_line, it.exerciseName, it.weightKg.weightText(), it.reps)
        }
    val descriptions =
        result.newRecords.map {
            stringResource(R.string.personal_record_description, it.exerciseName, it.reps, it.weightKg.weightText())
        }
    val shape = RoundedCornerShape(GTheme.radius.card)
    GCard(
        modifier =
            Modifier
                .fillMaxWidth()
                .border(1.5.dp, RecordPinkLine, shape)
                .clearAndSetSemantics { contentDescription = descriptions.joinToString(" ") },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        shadow = false,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GCharacter("heart", Modifier.size(38.dp), contentDescription = null)
            Column {
                GText(
                    stringResource(R.string.w_finish_new_records, result.newRecords.size),
                    style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
                )
                lines.forEach {
                    GText(
                        it,
                        style =
                            GTheme.typography.caption
                                .copy(fontSize = 11.5.sp)
                                .gNum(),
                        color = GTheme.colors.muted,
                    )
                }
            }
        }
    }
}

/** 시안 `prWait`: 트로피와 "새 기록은 기록을 올린 뒤에 알려 드려요" */
@Composable
private fun finishNewRecordsWaiting() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(RecordSoftFill, RoundedCornerShape(GTheme.radius.card))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon("trophy", null, size = 18.dp)
        GText(
            stringResource(R.string.w_finish_new_records_waiting),
            style = GTheme.typography.caption.copy(fontSize = 12.sp),
            color = GTheme.colors.muted,
        )
    }
}

/** 확인 필요: 서버가 거절한 이유를 적는다(D43). 시안에 없는 상태라 기록 상세의 분홍 글자를 따른다 */
@Composable
private fun finishRejected(rejectCode: String?) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        GText(
            stringResource(R.string.finish_upload_state, stringResource(R.string.finish_upload_needs_attention)),
            style = GTheme.typography.caption.copy(fontWeight = FontWeight.Bold),
            color = RecordPinkInk,
            textAlign = TextAlign.Center,
        )
        GText(
            stringResource(rejectReasonRes(rejectCode) ?: R.string.finish_upload_needs_attention_description),
            style = GTheme.typography.caption,
            color = GTheme.colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 루틴 반영 줄(시안 `refl`, D51). 누를 수 있으면 파란 회전 아이콘과 "푸시 데이에 반영하기", 막혔으면 회색 줄에 이유를 적는다
 * (연결 없음 W8′-2, 삭제 W42). 반영한 뒤에는 체크와 결과를 적는다. 반영 결과·연결 실패 밖의 안내는 줄 아래에 둔다
 */
@Composable
private fun finishRoutineApply(
    apply: RoutineApply,
    onApply: () -> Unit,
) {
    if (apply.visible) {
        val name = apply.routineName
        when {
            apply.blocked == RoutineApplyBlock.DELETED ->
                finishApplyRow(
                    "trash",
                    stringResource(R.string.w_finish_apply_blocked_title),
                    stringResource(R.string.w_finish_apply_deleted, name.withJosa("이", "가")),
                    active = false,
                )
            apply.blocked == RoutineApplyBlock.OFFLINE ->
                finishApplyRow(
                    "wifi",
                    stringResource(R.string.finish_apply_routine),
                    stringResource(R.string.w_finish_apply_offline),
                    active = false,
                )
            apply.notice == RoutineApplyNotice.APPLIED ->
                finishApplyRow(
                    "check",
                    stringResource(R.string.w_finish_applied_title, name),
                    stringResource(R.string.w_finish_applied_subtitle, name),
                    active = true,
                )
            else ->
                finishApplyRow(
                    "sync",
                    stringResource(R.string.w_finish_apply_title, name),
                    stringResource(R.string.w_finish_apply_subtitle),
                    active = true,
                    onClick = onApply.takeIf { apply.enabled },
                )
        }
    }
    val message =
        when (apply.notice) {
            RoutineApplyNotice.SAME -> R.string.finish_apply_same
            RoutineApplyNotice.NO_MATCH -> R.string.finish_apply_no_match
            RoutineApplyNotice.FAILED -> R.string.finish_apply_failed
            RoutineApplyNotice.CONNECTION -> R.string.finish_apply_connection.takeIf { apply.blocked == null }
            else -> null
        }
    message?.let { GCallout(text = stringResource(it), modifier = Modifier.fillMaxWidth()) }
}

@Composable
private fun finishApplyRow(
    icon: String,
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: (() -> Unit)? = null,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(GTheme.radius.card)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (active) Modifier.border(1.5.dp, RecordOutline, shape) else Modifier)
            .background(if (active) colors.surface else RecordSoftFill, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).background(if (active) colors.primarySoft else RecordChipGray, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            GIcon(icon, null, tint = if (active) colors.primaryInk else RecordFaint, size = 15.dp)
        }
        Column(Modifier.weight(1f)) {
            GText(
                title,
                style = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = if (active) colors.text else colors.muted,
            )
            GText(subtitle, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = colors.muted)
        }
        if (onClick != null) GIcon("chev", null, tint = RecordFaint, size = 13.dp)
    }
}

/**
 * 반영 결과 시트(W40): 꾸기와 "푸시 데이에 반영했어요", 바뀐 목표를 줄마다, 바뀌지 않은 것을 아래에 적는다.
 * "루틴 보기"는 루틴 편집(W3)으로 간다. 되돌리기는 요구사항에 없어 두지 않는다
 */
@Composable
private fun finishAppliedSheet(
    routineName: String,
    plan: RoutineApplyPlan,
    routineId: Long?,
    onDismiss: () -> Unit,
    onOpenRoutine: ((Long) -> Unit)?,
) {
    GSheet(onDismiss = onDismiss) {
        val sheet = this
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GCharacter("f-smile", Modifier.size(52.dp), contentDescription = null)
            Column {
                GText(
                    stringResource(R.string.w_finish_applied_title, routineName),
                    Modifier.semantics { heading() },
                    style = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                )
                GText(
                    stringResource(R.string.w_finish_applied_subtitle, routineName),
                    style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                    color = GTheme.colors.muted,
                )
            }
        }
        GCard(
            modifier = Modifier.fillMaxWidth(),
            color = RecordSoftFill,
            shadow = false,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            verticalSpacing = 0.dp,
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = 30.dp), contentAlignment = Alignment.CenterStart) {
                GText(
                    stringResource(R.string.w_finish_changed_targets),
                    style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                    color = GTheme.colors.muted,
                )
            }
            plan.changes.forEach { change ->
                HorizontalDivider(thickness = GTheme.spacing.hairline, color = GTheme.colors.line)
                Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
                    GText(
                        stringResource(R.string.w_finish_change_set, change.exerciseName, change.setNo),
                        Modifier.weight(1f),
                        style = GTheme.typography.body.copy(fontSize = 12.5.sp),
                    )
                    GText(
                        change.fromKg?.let { stringResource(R.string.w_finish_change_value, it, change.toKg) }
                            ?: stringResource(R.string.w_finish_change_added, change.toKg),
                        style =
                            GTheme.typography.body
                                .copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                .gNum(),
                    )
                }
            }
        }
        GText(
            appliedNote(plan),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
            color = GTheme.colors.muted,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            if (routineId != null && onOpenRoutine != null) {
                GButton(
                    stringResource(R.string.w_finish_open_routine),
                    {
                        onDismiss()
                        onOpenRoutine(routineId)
                    },
                    Modifier.weight(1f),
                    tone = GButtonTone.Neutral,
                )
            }
            GButton(stringResource(R.string.finish_confirm), { sheet.dismiss() }, Modifier.weight(1.3f))
        }
    }
}

/** W40 아래 설명: 횟수와 휴식은 그대로이고, 건너뛴 세트·종목과 운동 중 더한 종목, 목표와 같았던 종목은 바뀌지 않았다 */
@Composable
private fun appliedNote(plan: RoutineApplyPlan): String {
    val parts = mutableListOf(stringResource(R.string.w_finish_note_kept_reps))
    if (plan.kept.isNotEmpty()) {
        val items =
            plan.kept.map { kept ->
                if (kept.setNos.isEmpty()) {
                    kept.exerciseName
                } else {
                    stringResource(R.string.w_finish_change_sets, kept.exerciseName, kept.setNos.joinToString("·"))
                }
            }
        parts += stringResource(R.string.w_finish_note_skipped, joinWithAnd(items))
    }
    if (plan.addedExercises) parts += stringResource(R.string.w_finish_note_added)
    if (plan.unchangedOthers) parts += stringResource(R.string.w_finish_note_unchanged)
    return parts.joinToString(" ")
}

/** "A와 B", "A, B와 C". 받침이 있으면 "과"다 */
private fun joinWithAnd(items: List<String>): String =
    if (items.size < 2) {
        items.joinToString()
    } else {
        items.dropLast(1).joinToString(", ").withJosa("과", "와") + " " + items.last()
    }

/**
 * 덮어쓰기 확인 문구(W41). 한 종목의 세트들이 같은 무게로 바뀌면 "인클라인 덤벨 프레스 2·3세트 무게가 26kg으로",
 * 아니면 바뀌는 종목과 세트를 늘어놓는다
 */
@Composable
private fun confirmMessage(changes: List<RoutineChange>): String {
    val byExercise = changes.groupBy { it.exerciseName }
    val single = byExercise.size == 1 && changes.map { it.toKg }.distinct().size == 1
    return if (single) {
        val (name, items) = byExercise.entries.first()
        stringResource(R.string.w_finish_confirm_single, name, items.joinToString("·") { it.setNo.toString() }, items.first().toKg)
    } else {
        val list =
            byExercise.entries
                .map { (name, items) ->
                    stringResource(R.string.w_finish_change_sets, name, items.joinToString("·") { it.setNo.toString() })
                }.joinToString(", ")
        stringResource(R.string.w_finish_confirm_many, list)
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

/** 분 단위로 내림한다(플랜 S15P31E101-102 결정 2). 1분이 안 되면 "1분 미만"이다([workoutLength]) */
@Composable
private fun finishElapsed(elapsed: Duration): String =
    when (val length = workoutLength(elapsed)) {
        WorkoutLength.UnderMinute -> stringResource(R.string.finish_duration_under_minute)
        is WorkoutLength.Minutes -> stringResource(R.string.finish_duration_minutes, length.minutes)
        is WorkoutLength.Hours -> stringResource(R.string.finish_duration_hours_minutes, length.hours, length.minutes)
    }

/** 82.50 → 82.5, 110.00 → 110 */
private fun BigDecimal.weightText(): String = stripTrailingZeros().toPlainString()
