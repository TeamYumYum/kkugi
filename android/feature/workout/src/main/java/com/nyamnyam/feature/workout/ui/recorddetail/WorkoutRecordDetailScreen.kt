package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.designsystem.component.KkugiSegmentedButton
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.g.GWorkoutMetric
import com.nyamnyam.feature.workout.ui.g.GWorkoutMetrics
import com.nyamnyam.feature.workout.ui.g.volumeMetric
import com.nyamnyam.feature.workout.ui.recordlist.RecordStateBadge
import com.nyamnyam.feature.workout.ui.recordlist.koreaDate
import com.nyamnyam.feature.workout.ui.recordlist.recordDate
import com.nyamnyam.feature.workout.ui.recordlist.recordDetailPerformed
import com.nyamnyam.feature.workout.ui.recordlist.recordDuration
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import java.math.BigDecimal
import java.time.Instant
import com.nyamnyam.feature.workout.ui.recordlist.gFailedNotice as FailedNotice

/**
 * 운동 기록 상세(시안 G W9, 플랜 S15P31E101-644 결정 6-10). 수행 시각, 루틴 이름, 시간·볼륨, 종목별 세트를 보인다.
 * 값이 모두 같은 종목은 한 줄로 줄이고, 아니면 세트·무게·횟수 표로 보인다. 새 PR을 세운 종목에는 "새 기록"을 붙인다.
 * 시작 당시 계획 보기와 종목별 최고 기록 시트를 유지한다. 조회만 하며 삭제·수정 행동은 없다(REQ-WORKOUT-30, D46).
 */
@Composable
fun WorkoutRecordDetailScreen(
    uiState: WorkoutRecordDetailUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onShowPlan: (Boolean) -> Unit = {},
    onExerciseClick: (Long, String) -> Unit = { _, _ -> },
    onPersonalRecordsDismiss: () -> Unit = {},
    onPersonalRecordsRetry: () -> Unit = {},
) {
    val session = uiState.session
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(title = stringResource(R.string.record_open), onBack = onBack)
        when {
            session != null -> detailBody(session, uiState, onShowPlan, onExerciseClick)
            uiState.isLoading -> detailLoading()
            uiState.failure == RecordDetailFailure.OFFLINE -> FailedNotice(stringResource(R.string.record_detail_offline), onRetry)
            uiState.failure == RecordDetailFailure.NOT_FOUND -> FailedNotice(stringResource(R.string.record_not_found), onRetry = null)
            else -> FailedNotice(stringResource(R.string.record_load_failed), onRetry)
        }
    }
    uiState.personalRecords?.let { personalRecordsSheet(it, onPersonalRecordsDismiss, onPersonalRecordsRetry) }
}

@Composable
private fun detailBody(
    session: WorkoutSession,
    uiState: WorkoutRecordDetailUiState,
    onShowPlan: (Boolean) -> Unit,
    onExerciseClick: (Long, String) -> Unit,
) {
    val showPlan = uiState.showPlan
    val exercises = if (showPlan) session.startExercises else session.performedExercises
    val endedAt = session.endedAt ?: session.startedAt
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "head") { detailHeader(session, endedAt) }
        item(key = "metrics") {
            val metrics =
                listOfNotNull(
                    GWorkoutMetric(stringResource(R.string.record_metric_time), recordDuration(session.startedAt, endedAt)),
                    uiState.totalVolumeKg?.let { volumeMetric(stringResource(R.string.record_metric_volume), it) },
                )
            GWorkoutMetrics(metrics, centered = true)
        }
        if (session.state == WorkoutSessionState.NEEDS_ATTENTION) {
            item(key = "reject") {
                GCallout(text = stringResource(rejectReasonRes(session.rejectCode) ?: R.string.record_needs_attention))
            }
        }
        if (uiState.canShowPlan) {
            item(key = "toggle") {
                KkugiSegmentedButton(
                    options = listOf(stringResource(R.string.record_detail_tab_performed), stringResource(R.string.record_detail_tab_plan)),
                    selectedIndex = if (showPlan) 1 else 0,
                    onSelect = { onShowPlan(it == 1) },
                )
            }
        }
        items(exercises, key = { "${if (showPlan) "plan" else "done"}-${it.sortOrder}" }) { exercise ->
            detailExerciseCard(
                exercise = exercise,
                plan = showPlan,
                added = !showPlan && uiState.canShowPlan && exercise.originStartOrder == null,
                newRecord = !showPlan && exercise.exerciseId in uiState.newRecordExerciseIds,
                onClick = { onExerciseClick(exercise.exerciseId, exercise.exerciseName) },
            )
        }
    }
}

/** "10월 27일 화요일 · 오후 7:02 – 7:54"와 루틴 이름. 예정일은 수행 날짜와 다를 때만 따로 적는다(REQ-WORKOUT-28) */
@Composable
private fun detailHeader(
    session: WorkoutSession,
    endedAt: Instant,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        GText(recordDetailPerformed(session.startedAt, endedAt), style = GTheme.typography.lbl, color = GTheme.colors.muted)
        GText(
            session.source?.routineName ?: stringResource(R.string.record_free_workout),
            Modifier.semantics { heading() },
            style = GTheme.typography.heading,
        )
        val scheduled = session.source?.scheduledDate
        if (scheduled != null && scheduled != endedAt.koreaDate()) {
            GText(
                stringResource(R.string.record_detail_scheduled_value, scheduled.recordDate()),
                style = GTheme.typography.caption,
                color = GTheme.colors.muted,
            )
        }
        // 서버에 저장된 기록은 상태를 따로 적지 않는다. 폰에만 있는 기록은 전송 상태를 글자로 알린다(D42)
        if (session.state != WorkoutSessionState.SAVED) {
            Row(Modifier.padding(top = 4.dp)) { RecordStateBadge(session.state) }
        }
    }
}

@Composable
private fun detailExerciseCard(
    exercise: SessionExercise,
    plan: Boolean,
    added: Boolean,
    newRecord: Boolean,
    onClick: () -> Unit,
) {
    val summary = exercise.uniformValues(plan)
    GCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalSpacing = 8.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GText(
                exercise.exerciseName,
                Modifier.weight(1f),
                style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (newRecord) detailPill(stringResource(R.string.record_new_record), GTheme.colors.pinkSoft, GTheme.colors.danger)
        }
        // 이름 줄에는 "새 기록"만 둔다. 상태 알약과 한 줄 요약은 다음 줄에 두어 360dp·큰 글씨에서도 이름이 좁아지지 않는다(리뷰 R2 F3)
        val skipped = !plan && exercise.skipped
        if (skipped || added || summary != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (skipped) detailPill(stringResource(R.string.record_exercise_skipped), GTheme.colors.neutral, GTheme.colors.subtleText)
                if (added) detailPill(stringResource(R.string.record_exercise_added), GTheme.colors.primarySoft, GTheme.colors.primaryInk)
                if (summary != null) {
                    GText(
                        summaryText(exercise, summary, exercise.sets.size),
                        style =
                            GTheme.typography.caption
                                .copy(fontSize = 12.sp)
                                .gNum(),
                        color = GTheme.colors.muted,
                    )
                }
            }
        }
        if (summary == null) detailSetTable(exercise, plan)
    }
}

/** 시안의 세트·무게·횟수 표. 기록 방식에 맞는 열만 두고, 하지 않은 세트는 값 대신 상태를 적는다 */
@Composable
private fun detailSetTable(
    exercise: SessionExercise,
    plan: Boolean,
) {
    val columns = exercise.recordType.columns()
    val muted = GTheme.colors.muted
    val cell = GTheme.typography.body
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GText(stringResource(R.string.record_column_set), Modifier.width(SET_COLUMN), color = muted)
            columns.forEach { GText(stringResource(it), Modifier.weight(1f), color = muted) }
        }
        exercise.sets.forEach { set ->
            val values = if (plan) set.target else set.actual?.takeIf { set.status == SetStatus.COMPLETED }
            val cells = values?.let { exercise.cellTexts(it) }
            val status =
                when {
                    values != null -> null
                    set.status == SetStatus.SKIPPED -> stringResource(R.string.record_exercise_skipped)
                    else -> stringResource(R.string.record_set_not_done)
                }
            val description = listOfNotNull(stringResource(R.string.record_set_no, set.setNo), *(cells ?: listOf(status)).toTypedArray())
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description.joinToString(", ") },
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                GText(set.setNo.toString(), Modifier.width(SET_COLUMN), style = cell.gNum())
                if (cells == null) {
                    GText(status.orEmpty(), Modifier.weight(columns.size.toFloat()), color = muted)
                } else {
                    cells.forEachIndexed { index, text ->
                        GText(
                            text,
                            Modifier.weight(1f),
                            style = (if (index == 0 && columns.size > 1) cell.copy(fontWeight = FontWeight.Bold) else cell).gNum(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun detailPill(
    text: String,
    background: Color,
    content: Color,
) {
    GText(
        text,
        Modifier.background(background, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
        style = GTheme.typography.tag,
        color = content,
        maxLines = 1,
    )
}

/** 표 열 이름. 무게·횟수는 두 열, 횟수와 시간은 한 열이다 */
private fun RecordType.columns(): List<Int> =
    when (this) {
        RecordType.WEIGHT_REPS -> listOf(R.string.record_column_weight, R.string.record_column_reps)
        RecordType.REPS -> listOf(R.string.record_column_reps)
        RecordType.DURATION -> listOf(R.string.record_column_duration)
    }

@Composable
private fun SessionExercise.cellTexts(values: SetValues): List<String> =
    when (recordType) {
        RecordType.WEIGHT_REPS ->
            listOf(
                stringResource(R.string.record_value_weight, weightType.prefix(), values.weightKg?.weightText().orEmpty()),
                stringResource(R.string.record_value_reps, values.reps ?: 0),
            )
        RecordType.REPS -> listOf(stringResource(R.string.record_value_reps, values.reps ?: 0))
        RecordType.DURATION -> listOf(stringResource(R.string.record_value_duration, values.durationSeconds ?: 0))
    }

/** 한 줄 요약 "24kg × 10 · 3세트" */
@Composable
private fun summaryText(
    exercise: SessionExercise,
    values: SetValues,
    sets: Int,
): String =
    when (exercise.recordType) {
        RecordType.WEIGHT_REPS ->
            stringResource(
                R.string.record_summary_weight_reps,
                exercise.weightType.prefix(),
                values.weightKg?.weightText().orEmpty(),
                values.reps ?: 0,
                sets,
            )
        RecordType.REPS -> stringResource(R.string.record_summary_reps, values.reps ?: 0, sets)
        RecordType.DURATION -> stringResource(R.string.record_summary_duration, values.durationSeconds ?: 0, sets)
    }

@Composable
private fun WeightType.prefix(): String =
    when (this) {
        WeightType.ADDITIONAL -> stringResource(R.string.session_weight_prefix_additional)
        WeightType.ASSISTANCE -> stringResource(R.string.session_weight_prefix_assistance)
        WeightType.EXTERNAL, WeightType.NONE -> ""
    }

/**
 * 모든 세트가 같은 값이면 그 값(플랜 결정 8). 수행 기록은 건너뛰지 않은 종목의 모든 세트를 완료했을 때만이다.
 * 하나라도 다르거나 하지 않은 세트가 있으면 null이고 표로 보인다
 */
internal fun SessionExercise.uniformValues(plan: Boolean): SetValues? {
    if (sets.isEmpty()) return null
    val values =
        if (plan) {
            sets.map { it.target }
        } else {
            if (skipped || sets.any { it.status != SetStatus.COMPLETED }) return null
            sets.map { it.actual ?: return null }
        }
    val first = values.first().normalized()
    return values.first().takeIf { values.all { it.normalized() == first } }
}

/** 40과 40.0을 같은 무게로 본다 */
private fun SetValues.normalized() = copy(weightKg = weightKg?.stripTrailingZeros())

private fun BigDecimal.weightText(): String = stripTrailingZeros().toPlainString()

@Composable
private fun personalRecordsSheet(
    sheet: PersonalRecordsSheet,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    GSheet(onDismiss = onDismiss, title = sheet.exerciseName) {
        GText(stringResource(R.string.personal_records_title), style = GTheme.typography.section)
        when {
            sheet.isLoading -> GText(stringResource(R.string.personal_records_loading))
            sheet.failed -> {
                GCallout(text = stringResource(R.string.personal_records_failed))
                GButton(stringResource(R.string.record_retry), onRetry)
            }
            sheet.records.isEmpty() -> GText(stringResource(R.string.personal_records_empty))
            else ->
                sheet.records.forEach { record ->
                    val description =
                        stringResource(
                            when (record.kind) {
                                PersonalRecordResponse.Kind.RECORD -> R.string.personal_record_current_description
                                PersonalRecordResponse.Kind.BASELINE -> R.string.personal_record_baseline_description
                            },
                            sheet.exerciseName,
                            record.reps,
                            record.weightKg.toString(),
                        )
                    GCard(modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
                        GText(
                            stringResource(R.string.personal_record_value, record.reps, record.weightKg.toString()),
                            style = GTheme.typography.section,
                        )
                        GText(
                            stringResource(
                                when (record.kind) {
                                    PersonalRecordResponse.Kind.RECORD -> R.string.personal_record_broken
                                    PersonalRecordResponse.Kind.BASELINE -> R.string.personal_record_baseline
                                },
                            ),
                            color = GTheme.colors.muted,
                        )
                    }
                }
        }
        GButton(stringResource(R.string.personal_records_close), { dismiss() }, Modifier.fillMaxWidth(), tone = GButtonTone.Dark)
    }
}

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

private val SET_COLUMN = 28.dp
