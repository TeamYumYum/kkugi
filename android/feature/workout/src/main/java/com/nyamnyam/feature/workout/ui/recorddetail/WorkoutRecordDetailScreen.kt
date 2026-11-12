package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.recordlist.RecordChipSkipped
import com.nyamnyam.feature.workout.ui.recordlist.RecordFaint
import com.nyamnyam.feature.workout.ui.recordlist.RecordGrayPill
import com.nyamnyam.feature.workout.ui.recordlist.RecordLineIcon
import com.nyamnyam.feature.workout.ui.recordlist.RecordNewPill
import com.nyamnyam.feature.workout.ui.recordlist.RecordOldCard
import com.nyamnyam.feature.workout.ui.recordlist.RecordPinkFill
import com.nyamnyam.feature.workout.ui.recordlist.RecordPinkInk
import com.nyamnyam.feature.workout.ui.recordlist.RecordPinkLine
import com.nyamnyam.feature.workout.ui.recordlist.RecordStat
import com.nyamnyam.feature.workout.ui.recordlist.RecordStatCard
import com.nyamnyam.feature.workout.ui.recordlist.RecordStatusChip
import com.nyamnyam.feature.workout.ui.recordlist.koreaDate
import com.nyamnyam.feature.workout.ui.recordlist.recordDate
import com.nyamnyam.feature.workout.ui.recordlist.recordDuration
import com.nyamnyam.feature.workout.ui.recordlist.recordFullDate
import com.nyamnyam.feature.workout.ui.recordlist.recordPerformedRange
import com.nyamnyam.feature.workout.ui.recordlist.recordThousands
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import com.nyamnyam.feature.workout.ui.recordlist.withJosa
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import com.nyamnyam.feature.workout.ui.recordlist.gFailedNotice as FailedNotice

/**
 * 운동 기록 상세(화면 설계 2 W9′-1·W9′-2·W9′a). 제목과 전송 상태 칩, 예정일과 실제 수행 시각, 고칠 수 없다는 줄,
 * 완료 세트·총 볼륨·새 기록, 종목마다 목표와 실제를 나란히 둔 세트 표, 맨 아래 고칠 수 없는 이유와 루틴 편집으로 가는 길을 보인다.
 * 조회만 하며 고치기·지우기 버튼은 두지 않는다(REQ-WORKOUT-30, D46). 상태와 콜백만 받는다(규칙 screen-no-viewmodel-param).
 *
 * @param onOpenExercise 종목 이름 줄의 ">"(W54·W57). null이면 화살표를 그리지 않는다
 * @param onOpenRoutine "{루틴} 편집하기"(D51 최근 기록 불러오기). null이거나 자유 운동이면 그리지 않는다
 */
@Composable
fun WorkoutRecordDetailScreen(
    uiState: WorkoutRecordDetailUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOpenExercise: ((Long) -> Unit)? = null,
    onOpenRoutine: ((Long) -> Unit)? = null,
) {
    val session = uiState.session
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(
            title = stringResource(R.string.record_open),
            modifier = Modifier.padding(horizontal = GTheme.spacing.gutter),
            onBack = onBack,
        )
        when {
            session != null -> detailBody(session, uiState, onOpenExercise, onOpenRoutine)
            uiState.isLoading -> detailLoading()
            uiState.failure == RecordDetailFailure.OFFLINE -> FailedNotice(stringResource(R.string.record_detail_offline), onRetry)
            uiState.failure == RecordDetailFailure.NOT_FOUND -> FailedNotice(stringResource(R.string.record_not_found), onRetry = null)
            else -> FailedNotice(stringResource(R.string.record_load_failed), onRetry)
        }
    }
}

@Composable
private fun detailBody(
    session: WorkoutSession,
    uiState: WorkoutRecordDetailUiState,
    onOpenExercise: ((Long) -> Unit)?,
    onOpenRoutine: ((Long) -> Unit)?,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val endedAt = session.endedAt ?: session.startedAt
    val rejected = session.state == WorkoutSessionState.NEEDS_ATTENTION
    // 자유 운동은 목표가 없어 실제 값만 보인다(W9′a)
    val free = session.source == null
    val exercises = session.performedExercises.sortedBy { it.sortOrder }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        item(key = "head") { detailTitle(session) }
        if (rejected) item(key = "reject") { detailRejectCard(session.rejectCode) }
        item(key = "meta") { detailMetaCard(session, endedAt) }
        if (!rejected) {
            item(key = "lock") {
                detailLockLine { scope.launch { listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1) } }
            }
        }
        item(key = "summary") { detailSummary(session, uiState) }
        items(exercises, key = { "ex-${it.sortOrder}" }) { exercise ->
            detailExerciseCard(
                number = exercises.indexOf(exercise) + 1,
                exercise = exercise,
                free = free,
                added = !free && exercise.originStartOrder == null,
                newRecord = exercise.exerciseId in uiState.newRecordExerciseIds,
                onOpen = onOpenExercise?.let { { it(exercise.exerciseId) } },
            )
        }
        if (!rejected) item(key = "why") { detailLockCard(session, onOpenRoutine) }
    }
}

/** 시안 `titleBlk`: 12px 회색 날짜와 오른쪽 상태 칩, 아래 20px 제목 */
@Composable
private fun detailTitle(session: WorkoutSession) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            GText(
                session.startedAt.koreaDate().recordFullDate(),
                Modifier.weight(1f),
                style = GTheme.typography.lbl,
                color = GTheme.colors.muted,
            )
            RecordStatusChip(session.state)
        }
        GText(
            session.source?.routineName ?: stringResource(R.string.record_free_workout),
            Modifier.semantics { heading() },
            style = GTheme.typography.heading.copy(fontSize = 20.sp),
        )
    }
}

/** W9′a 분홍 카드: 서버가 거절한 이유를 사람이 읽는 말로 적고, 폰에 남고 다시 보내지 않는다는 것을 함께 적는다(D43) */
@Composable
private fun detailRejectCard(rejectCode: String?) {
    val shape = RoundedCornerShape(GTheme.radius.card)
    GCard(
        modifier = Modifier.fillMaxWidth().border(1.5.dp, RecordPinkLine, shape),
        color = RecordPinkFill,
        shadow = false,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
        verticalSpacing = 4.dp,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RecordLineIcon("alert", RecordPinkInk, 16.dp, stroke = 2.2f)
            GText(
                stringResource(R.string.w_record_reject_title),
                style = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = RecordPinkInk,
            )
        }
        GText(
            stringResource(rejectReasonRes(rejectCode) ?: R.string.record_needs_attention),
            style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
            color = GTheme.colors.subtleText,
        )
        GText(
            stringResource(R.string.w_record_reject_note),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
            color = GTheme.colors.muted,
        )
    }
}

/** 시안 `metaCard`: 예정일과 실제 수행을 두 칸으로 나눈다(REQ-WORKOUT-03). 늦게 했으면 두 칸의 날짜가 다르다 */
@Composable
private fun detailMetaCard(
    session: WorkoutSession,
    endedAt: Instant,
) {
    val scheduled = session.source?.scheduledDate?.recordDate() ?: stringResource(R.string.w_record_no_schedule)
    val performed = "${recordPerformedRange(session.startedAt, endedAt)} · ${recordDuration(session.startedAt, endedAt)}"
    GCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            detailMetaCell(stringResource(R.string.record_detail_scheduled), scheduled, Modifier.weight(1f))
            detailMetaCell(stringResource(R.string.w_record_performed), performed, Modifier.weight(1.3f))
        }
    }
}

@Composable
private fun detailMetaCell(
    label: String,
    value: String,
    modifier: Modifier,
) {
    Column(modifier.clearAndSetSemantics { contentDescription = "$label $value" }) {
        GText(label, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted)
        GText(
            value,
            style =
                GTheme.typography.body
                    .copy(fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    .gNum(),
        )
    }
}

/** 시안 `lockLine`: 끝낸 기록은 고치거나 지울 수 없다는 것을 먼저 알리고, "왜요?"로 맨 아래 설명으로 내려간다(D46) */
@Composable
private fun detailLockLine(onWhy: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 0.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon("lock", null, tint = GTheme.colors.muted, size = 13.dp)
        GText(
            stringResource(R.string.w_record_locked),
            Modifier.weight(1f),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
            color = GTheme.colors.muted,
        )
        GText(
            stringResource(R.string.w_record_why),
            Modifier.clickable(role = Role.Button, onClick = onWhy).padding(vertical = 2.dp),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
            color = GTheme.colors.primaryInk,
        )
    }
}

/**
 * 시안 `sumCard`: 완료 세트(끝낸 세트 / 전체 세트), 총 볼륨, 새 기록. 서버에 올리기 전 기록은 새 기록을 "—"로 두고
 * 폰에서 센 값이라고 적는다(W9′a). 서버 기록은 무게 운동만 센 볼륨이라고 적고 빠진 횟수·시간 종목 이름을 붙인다
 */
@Composable
private fun detailSummary(
    session: WorkoutSession,
    uiState: WorkoutRecordDetailUiState,
) {
    val exercises = session.performedExercises
    val done = exercises.sumOf { exercise -> exercise.sets.count { it.status == SetStatus.COMPLETED } }
    val total = exercises.sumOf { it.sets.size }
    val saved = session.state == WorkoutSessionState.SAVED
    val dash = stringResource(R.string.w_record_none)
    val volume = uiState.totalVolumeKg?.let { stringResource(R.string.workout_volume_value, it.recordThousands()) } ?: dash
    val records = if (saved) stringResource(R.string.w_record_new_count, uiState.newRecordExerciseIds.size) else dash
    val excluded =
        exercises
            .filter { it.recordType != RecordType.WEIGHT_REPS && it.sets.any { set -> set.status == SetStatus.COMPLETED } }
            .map { it.exerciseName }
            .distinct()
    val caption =
        when {
            !saved -> stringResource(R.string.w_record_summary_local)
            excluded.isEmpty() -> stringResource(R.string.w_record_summary_weight_only)
            else ->
                stringResource(
                    R.string.w_record_summary_excluded,
                    excluded.joinToString(", ").withJosa("은", "는"),
                )
        }
    RecordStatCard(
        stats =
            listOf(
                RecordStat(stringResource(R.string.w_record_completed_sets), stringResource(R.string.w_record_sets_value, done, total)),
                RecordStat(
                    stringResource(R.string.workout_volume_label),
                    volume,
                    weight = 1.15f,
                    // 보조기술에는 무게 운동 기준임을 함께 읽는다(REQ-WORKOUT-23)
                    description = uiState.totalVolumeKg?.let { stringResource(R.string.workout_volume_description, volume) },
                ),
                RecordStat(stringResource(R.string.record_new_record), records),
            ),
        caption = caption,
    )
}

/**
 * 시안 `exCard`: "01" 순번, 종목 이름, 배지(새 기록·부분 수행 2/3·건너뜀), ">"와 세트 표.
 * 통째로 건너뛴 종목은 카드를 흐리게 하고 목표만 적는다(W9′-2). 횟수·시간 기록은 볼륨에 들어가지 않는다고 적는다
 */
@Composable
private fun detailExerciseCard(
    number: Int,
    exercise: SessionExercise,
    free: Boolean,
    added: Boolean,
    newRecord: Boolean,
    onOpen: (() -> Unit)?,
) {
    val completed = exercise.sets.count { it.status == SetStatus.COMPLETED }
    val total = exercise.sets.size
    val dim = completed == 0
    GCard(
        modifier = Modifier.fillMaxWidth(),
        color = if (dim) RecordOldCard else GTheme.colors.surface,
        shadow = !dim,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 10.dp),
        verticalSpacing = 0.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 24.dp)
                .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GText(
                "%02d".format(number),
                Modifier.width(16.dp),
                style =
                    GTheme.typography.caption
                        .copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        .gNum(),
                color = GTheme.colors.primaryInk,
            )
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    exercise.exerciseName,
                    Modifier.weight(1f, fill = false),
                    style = GTheme.typography.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                    color = if (dim) GTheme.colors.muted else GTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when {
                    dim -> RecordGrayPill(stringResource(R.string.record_exercise_skipped), fill = RecordChipSkipped)
                    completed < total -> RecordGrayPill(stringResource(R.string.w_record_partial, completed, total))
                    newRecord -> RecordNewPill()
                }
                if (added) RecordGrayPill(stringResource(R.string.record_exercise_added))
            }
            if (onOpen != null) GIcon("chev", null, tint = RecordFaint, size = 13.dp)
        }
        val notes =
            listOfNotNull(
                if (dim) exercise.goalSummary() else null,
                if (!dim && free) stringResource(R.string.w_record_free_note) else null,
                if (!dim && exercise.recordType == RecordType.REPS) stringResource(R.string.w_record_reps_note) else null,
                if (!dim && exercise.recordType == RecordType.DURATION) stringResource(R.string.w_record_duration_note) else null,
            )
        notes.forEach {
            GText(
                it,
                Modifier.padding(start = 22.dp, top = 1.dp),
                style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                color = GTheme.colors.muted,
            )
        }
        if (!dim) detailSetTable(exercise, showTarget = !free)
    }
}

/** 건너뛴 종목의 목표 "목표 3세트 · 12kg × 12회". 첫 세트의 목표로 적는다 */
@Composable
private fun SessionExercise.goalSummary(): String {
    val first = sets.firstOrNull()?.target ?: return stringResource(R.string.w_record_goal_sets, sets.size)
    return stringResource(R.string.w_record_goal_summary, sets.size, actualText(first))
}

/**
 * 시안 `setTbl`: 세트·목표·실제 세 열(자유 운동은 목표 없이 둘). 목표는 회색, 실제는 굵게 두고, 목표와 다르면 "+2kg −2회"처럼
 * 차이를 작게 붙인다. 하지 않은 세트는 건너뛰기 아이콘과 "건너뜀"이다
 */
@Composable
private fun detailSetTable(
    exercise: SessionExercise,
    showTarget: Boolean,
) {
    val muted = GTheme.colors.muted
    val head = GTheme.typography.caption.copy(fontSize = 11.5.sp)
    val cell = GTheme.typography.body.copy(fontSize = 12.5.sp, lineHeight = 23.sp)
    Column(Modifier.padding(top = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 23.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            GText(stringResource(R.string.record_column_set), Modifier.width(SET_COLUMN), style = head, color = muted)
            if (showTarget) {
                GText(
                    stringResource(R.string.w_record_column_target),
                    Modifier.weight(TARGET_WEIGHT),
                    style = head,
                    color = muted,
                )
            }
            GText(stringResource(R.string.w_record_column_actual), Modifier.weight(ACTUAL_WEIGHT), style = head, color = muted)
        }
        exercise.sets.sortedBy { it.setNo }.forEach { set ->
            val actual = set.actual?.takeIf { set.status == SetStatus.COMPLETED }
            val target = exercise.targetText(set.target)
            val actualText = actual?.let { exercise.actualText(it) }
            val diff = actual?.let { exercise.diffText(set, it) }
            val skipped = stringResource(R.string.record_exercise_skipped)
            val description =
                listOfNotNull(
                    stringResource(R.string.record_set_no, set.setNo),
                    if (showTarget) stringResource(R.string.w_record_target_description, target) else null,
                    actualText ?: skipped,
                    diff,
                ).joinToString(", ")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 23.dp).clearAndSetSemantics { contentDescription = description },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GText(set.setNo.toString(), Modifier.width(SET_COLUMN), style = cell.copy(fontSize = 12.sp).gNum(), color = muted)
                if (showTarget) {
                    GText(target, Modifier.weight(TARGET_WEIGHT), style = cell.gNum(), color = muted, maxLines = 1)
                }
                Row(Modifier.weight(ACTUAL_WEIGHT), verticalAlignment = Alignment.CenterVertically) {
                    if (actualText == null) {
                        RecordLineIcon("skip", RecordFaint, 11.dp, stroke = 2.2f)
                        GText(skipped, Modifier.padding(start = 3.dp), style = cell, color = RecordFaint, maxLines = 1)
                    } else {
                        GText(actualText, style = cell.copy(fontWeight = FontWeight.Bold).gNum(), maxLines = 1)
                        if (diff != null) {
                            GText(
                                diff,
                                Modifier.padding(start = 4.dp),
                                style = cell.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium).gNum(),
                                color = muted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 시안 W9′-2 맨 아래 회색 카드: 고칠 수 없는 이유와 다음 목표를 바꾸는 방법, 루틴 편집으로 가는 길(D46·D51) */
@Composable
private fun detailLockCard(
    session: WorkoutSession,
    onOpenRoutine: ((Long) -> Unit)?,
) {
    GCard(
        modifier = Modifier.fillMaxWidth(),
        color = GTheme.colors.neutral,
        shadow = false,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalSpacing = 6.dp,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            GIcon("lock", null, size = 15.dp)
            GText(
                stringResource(R.string.w_record_locked),
                style = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            )
        }
        GText(
            stringResource(R.string.w_record_locked_reason),
            style = GTheme.typography.body.copy(fontSize = 12.sp, lineHeight = 18.sp),
            color = GTheme.colors.subtleText,
        )
        val source = session.source
        if (source != null && onOpenRoutine != null) {
            Row(
                Modifier.clickable(role = Role.Button) { onOpenRoutine(source.routineId) }.padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GText(
                    stringResource(R.string.w_record_edit_routine, source.routineName),
                    style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = GTheme.colors.primaryInk,
                )
                GIcon("chev", null, tint = GTheme.colors.primaryInk, size = 12.dp)
            }
        }
    }
}

/** 목표 칸 "80 × 8"(무게·횟수), "10회"(횟수), "60초"(시간) */
@Composable
private fun SessionExercise.targetText(values: SetValues): String =
    when (recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.w_record_target_weight_reps,
                weightType.prefix() + values.weightKg?.weightText().orEmpty(),
                values.reps ?: 0,
            )
        RecordType.REPS -> stringResource(R.string.record_value_reps, values.reps ?: 0)
        RecordType.DURATION -> stringResource(R.string.record_value_duration, values.durationSeconds ?: 0)
    }

/** 실제 칸 "80kg × 8회" */
@Composable
private fun SessionExercise.actualText(values: SetValues): String =
    when (recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.w_record_actual_weight_reps,
                weightType.prefix() + values.weightKg?.weightText().orEmpty(),
                values.reps ?: 0,
            )
        RecordType.REPS -> stringResource(R.string.record_value_reps, values.reps ?: 0)
        RecordType.DURATION -> stringResource(R.string.record_value_duration, values.durationSeconds ?: 0)
    }

/** 목표와의 차이 "+2kg −2회". 같으면 null */
@Composable
private fun SessionExercise.diffText(
    set: SessionSet,
    actual: SetValues,
): String? {
    val target = set.target
    val parts = mutableListOf<String>()
    if (recordType == RecordType.WEIGHT_REPS) {
        val a = actual.weightKg
        val t = target.weightKg
        if (a != null && t != null && a.compareTo(t) != 0) {
            parts += stringResource(R.string.w_record_diff_kg, signed(a.subtract(t)))
        }
    }
    if (recordType != RecordType.DURATION) {
        val a = actual.reps
        val t = target.reps
        if (a != null && t != null && a != t) parts += stringResource(R.string.w_record_diff_reps, signed((a - t).toBigDecimal()))
    } else {
        val a = actual.durationSeconds
        val t = target.durationSeconds
        if (a != null && t != null && a != t) parts += stringResource(R.string.w_record_diff_seconds, signed((a - t).toBigDecimal()))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
}

/** "+2", "−2"(시안의 빼기 기호 U+2212) */
private fun signed(value: BigDecimal): String {
    val text = value.abs().stripTrailingZeros().toPlainString()
    return if (value.signum() < 0) "−$text" else "+$text"
}

@Composable
private fun WeightType.prefix(): String =
    when (this) {
        WeightType.ADDITIONAL -> stringResource(R.string.session_weight_prefix_additional)
        WeightType.ASSISTANCE -> stringResource(R.string.session_weight_prefix_assistance)
        WeightType.EXTERNAL, WeightType.NONE -> ""
    }

private fun BigDecimal.weightText(): String = stripTrailingZeros().toPlainString()

@Composable
private fun detailLoading() {
    val description = stringResource(R.string.record_loading_description)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter).semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 56.dp))
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 64.dp))
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 140.dp))
    }
}

private val SET_COLUMN = 30.dp
private const val TARGET_WEIGHT = 0.85f
private const val ACTUAL_WEIGHT = 1.3f
