package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiSegmentedButton
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.g.GWorkoutVolumeCard
import com.nyamnyam.feature.workout.ui.recordlist.RecordStateBadge
import com.nyamnyam.feature.workout.ui.recordlist.recordDate
import com.nyamnyam.feature.workout.ui.recordlist.recordDateTime
import com.nyamnyam.feature.workout.ui.recordlist.recordDuration
import com.nyamnyam.feature.workout.ui.recordlist.recordPerformedEnd
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import com.nyamnyam.feature.workout.ui.workoutsession.actualText
import com.nyamnyam.feature.workout.ui.workoutsession.targetText
import com.nyamnyam.feature.workout.ui.recordlist.gFailedNotice as FailedNotice

/**
 * 운동 기록 상세(시안 S15P31E101-117 3장). 수행 기록(종료 당시 구성)과 시작 당시 계획을 나눠 보이고, 예정일과 수행 시각을 다른 줄에 둔다.
 * 조회만 하며 삭제·수정 행동은 없다(REQ-WORKOUT-30, D46). 상태와 콜백만 받는 무상태 화면이다.
 */
@Composable
fun GWorkoutRecordDetailScreen(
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
    val title =
        when {
            session == null -> stringResource(R.string.record_open)
            else -> session.source?.routineName ?: stringResource(R.string.record_free_workout)
        }
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(
            title = title,
            onBack = onBack,
        )
        when {
            session != null ->
                gRecordBody(
                    session,
                    uiState.canShowPlan,
                    uiState.showPlan,
                    onShowPlan,
                    uiState.totalVolumeKg,
                    onExerciseClick,
                )
            uiState.isLoading -> gLoadingCards()
            uiState.failure == RecordDetailFailure.OFFLINE ->
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GCallout(
                        text = stringResource(R.string.record_detail_offline),
                    )
                    GButton(
                        text = stringResource(R.string.record_retry),
                        onClick = onRetry,
                        tone = GButtonTone.Neutral,
                    )
                }
            uiState.failure == RecordDetailFailure.NOT_FOUND -> FailedNotice(stringResource(R.string.record_not_found), onRetry = null)
            else -> FailedNotice(stringResource(R.string.record_load_failed), onRetry)
        }
    }
    uiState.personalRecords?.let { sheet ->
        GSheet(onDismiss = onPersonalRecordsDismiss, title = sheet.exerciseName) {
            Text(stringResource(R.string.personal_records_title), style = GTheme.typography.section)
            when {
                sheet.isLoading -> Text(stringResource(R.string.personal_records_loading), style = GTheme.typography.body)
                sheet.failed -> {
                    GCallout(text = stringResource(R.string.personal_records_failed))
                    GButton(stringResource(R.string.record_retry), onPersonalRecordsRetry)
                }
                sheet.records.isEmpty() -> Text(stringResource(R.string.personal_records_empty), style = GTheme.typography.body)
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
                        GCard(
                            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
                        ) {
                            Text(
                                stringResource(R.string.personal_record_value, record.reps, record.weightKg.toString()),
                                style = GTheme.typography.section,
                            )
                            Text(
                                stringResource(
                                    when (record.kind) {
                                        PersonalRecordResponse.Kind.RECORD -> R.string.personal_record_broken
                                        PersonalRecordResponse.Kind.BASELINE -> R.string.personal_record_baseline
                                    },
                                ),
                                style = GTheme.typography.body,
                                color = GTheme.colors.muted,
                            )
                        }
                    }
            }
            GButton(stringResource(R.string.personal_records_close), { dismiss() }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun gRecordBody(
    session: WorkoutSession,
    canShowPlan: Boolean,
    showPlan: Boolean,
    onShowPlan: (Boolean) -> Unit,
    totalVolumeKg: Long?,
    onExerciseClick: (Long, String) -> Unit,
) {
    val exercises = if (showPlan) session.startExercises else session.performedExercises
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { gInfoCard(session) }
        totalVolumeKg?.let { item { GWorkoutVolumeCard(it, Modifier.padding(horizontal = 16.dp)) } }
        if (session.state == WorkoutSessionState.NEEDS_ATTENTION) {
            item {
                GCallout(
                    text = stringResource(rejectReasonRes(session.rejectCode) ?: R.string.record_needs_attention),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        if (canShowPlan) {
            item {
                KkugiSegmentedButton(
                    options = listOf(stringResource(R.string.record_detail_tab_performed), stringResource(R.string.record_detail_tab_plan)),
                    selectedIndex = if (showPlan) 1 else 0,
                    onSelect = { onShowPlan(it == 1) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        items(exercises, key = { "${if (showPlan) "plan" else "done"}-${it.sortOrder}" }) { exercise ->
            gExerciseCard(
                exercise = exercise,
                onClick = { onExerciseClick(exercise.exerciseId, exercise.exerciseName) },
                plan = showPlan,
                added = !showPlan && canShowPlan && exercise.originStartOrder == null,
            )
        }
        item { Spacer(Modifier.padding(bottom = 12.dp)) }
    }
}

@Composable
private fun gInfoCard(session: WorkoutSession) {
    val endedAt = session.endedAt ?: session.startedAt
    GCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            gInfoRow(stringResource(R.string.record_detail_performed)) {
                Text(
                    text =
                        stringResource(
                            R.string.record_detail_performed_value,
                            session.startedAt.recordDateTime(),
                            recordPerformedEnd(session.startedAt, endedAt),
                        ),
                    style = GTheme.typography.body,
                )
            }
            gInfoRow(stringResource(R.string.record_detail_duration)) {
                Text(text = recordDuration(session.startedAt, endedAt), style = GTheme.typography.body)
            }
            session.source?.scheduledDate?.let { date ->
                gInfoRow(stringResource(R.string.record_detail_scheduled)) {
                    Text(text = date.recordDate(), style = GTheme.typography.body)
                }
            }
            gInfoRow(stringResource(R.string.record_detail_state)) { RecordStateBadge(session.state) }
        }
    }
}

@Composable
private fun gInfoRow(
    label: String,
    value: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = label,
            modifier = Modifier.width(64.dp),
            style = GTheme.typography.caption,
            color = GTheme.colors.muted,
        )
        value()
    }
}

@Composable
private fun gExerciseCard(
    exercise: SessionExercise,
    plan: Boolean,
    added: Boolean,
    onClick: () -> Unit,
) {
    GCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        onClick = onClick,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = exercise.exerciseName,
                    modifier = Modifier.weight(1f, fill = false),
                    style = GTheme.typography.section.copy(fontWeight = FontWeight.Bold),
                )
                if (!plan && exercise.skipped) {
                    KkugiBadge(text = stringResource(R.string.record_exercise_skipped), tone = KkugiBadgeTone.Warning)
                }
                if (added) KkugiBadge(text = stringResource(R.string.record_exercise_added), tone = KkugiBadgeTone.Informative)
            }
            exercise.sets.forEach { set -> if (plan) gPlanSet(exercise, set) else gPerformedSet(exercise, set) }
        }
    }
}

@Composable
private fun gPerformedSet(
    exercise: SessionExercise,
    set: SessionSet,
) {
    val actual = set.actual
    val done = set.status == SetStatus.COMPLETED && actual != null
    val colors = GTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .background(if (done) colors.primarySoft else colors.surface, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        gSetNo(set.setNo)
        Text(
            text = targetText(exercise, set.target),
            modifier = Modifier.fillMaxWidth(),
            style = GTheme.typography.caption,
            color = colors.muted,
        )
        Text(
            text =
                when {
                    done -> actualText(exercise, actual)
                    set.status == SetStatus.SKIPPED -> stringResource(R.string.record_exercise_skipped)
                    else -> stringResource(R.string.record_set_not_done)
                },
            style = GTheme.typography.body.copy(fontWeight = if (done) FontWeight.Medium else FontWeight.Normal),
            color = if (done) colors.primaryInk else colors.muted,
        )
    }
}

@Composable
private fun gPlanSet(
    exercise: SessionExercise,
    set: SessionSet,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        gSetNo(set.setNo)
        // 계획은 목표뿐이라 "목표" 없이 값만 쓴다
        Text(text = actualText(exercise, set.target), style = GTheme.typography.body)
    }
}

@Composable
private fun gSetNo(setNo: Int) {
    Text(
        text = stringResource(R.string.record_set_no, setNo),
        modifier = Modifier.width(44.dp),
        style = GTheme.typography.body,
        color = GTheme.colors.muted,
    )
}

@Composable
private fun gLoadingCards() {
    val description = stringResource(R.string.record_loading_description)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 96.dp))
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 140.dp))
    }
}
