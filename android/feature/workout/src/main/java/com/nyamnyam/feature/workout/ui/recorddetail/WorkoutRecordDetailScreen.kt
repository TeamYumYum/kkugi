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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiSegmentedButton
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.recordlist.FailedNotice
import com.nyamnyam.feature.workout.ui.recordlist.RecordStateBadge
import com.nyamnyam.feature.workout.ui.recordlist.recordDate
import com.nyamnyam.feature.workout.ui.recordlist.recordDateTime
import com.nyamnyam.feature.workout.ui.recordlist.recordDuration
import com.nyamnyam.feature.workout.ui.recordlist.recordPerformedEnd
import com.nyamnyam.feature.workout.ui.recordlist.rejectReasonRes
import com.nyamnyam.feature.workout.ui.workoutsession.actualText
import com.nyamnyam.feature.workout.ui.workoutsession.targetText
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

/**
 * 운동 기록 상세(시안 S15P31E101-117 3장). 수행 기록(종료 당시 구성)과 시작 당시 계획을 나눠 보이고, 예정일과 수행 시각을 다른 줄에 둔다.
 * 조회만 하며 삭제·수정 행동은 없다(REQ-WORKOUT-30, D46). 상태와 콜백만 받는 무상태 화면이다.
 */
@Composable
fun WorkoutRecordDetailScreen(
    uiState: WorkoutRecordDetailUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onShowPlan: (Boolean) -> Unit = {},
) {
    val session = uiState.session
    val title =
        when {
            session == null -> stringResource(R.string.record_open)
            else -> session.source?.routineName ?: stringResource(R.string.record_free_workout)
        }
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(title = title, onBack = onBack)
        when {
            session != null -> RecordBody(session, uiState.canShowPlan, uiState.showPlan, onShowPlan, uiState.totalVolumeKg)
            uiState.isLoading -> LoadingCards()
            uiState.failure == RecordDetailFailure.OFFLINE ->
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KkugiCallout(text = stringResource(R.string.record_detail_offline), tone = KkugiCalloutTone.Informative)
                    KkugiButton(
                        text = stringResource(R.string.record_retry),
                        onClick = onRetry,
                        size = KkugiButtonSize.XSmall,
                        variant = KkugiButtonVariant.NeutralWeak,
                    )
                }
            uiState.failure == RecordDetailFailure.NOT_FOUND -> FailedNotice(stringResource(R.string.record_not_found), onRetry = null)
            else -> FailedNotice(stringResource(R.string.record_load_failed), onRetry)
        }
    }
}

@Composable
private fun RecordBody(
    session: WorkoutSession,
    canShowPlan: Boolean,
    showPlan: Boolean,
    onShowPlan: (Boolean) -> Unit,
    totalVolumeKg: Long?,
) {
    val exercises = if (showPlan) session.startExercises else session.performedExercises
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { InfoCard(session) }
        totalVolumeKg?.let {
            item {
                val volume = stringResource(R.string.workout_volume_value, NumberFormat.getIntegerInstance(Locale.KOREA).format(it))
                val description = stringResource(R.string.workout_volume_description, volume)
                KkugiCard(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .semantics(mergeDescendants = true) { contentDescription = description },
                ) {
                    Text(stringResource(R.string.workout_volume_label), style = KkugiTheme.typography.t4)
                    Text(volume, style = KkugiTheme.typography.t9)
                    Text(stringResource(R.string.workout_volume_hint), style = KkugiTheme.typography.t3)
                }
            }
        }
        if (session.state == WorkoutSessionState.NEEDS_ATTENTION) {
            item {
                KkugiCallout(
                    text = stringResource(rejectReasonRes(session.rejectCode) ?: R.string.record_needs_attention),
                    tone = KkugiCalloutTone.Warning,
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
            ExerciseCard(
                exercise = exercise,
                plan = showPlan,
                added = !showPlan && canShowPlan && exercise.originStartOrder == null,
            )
        }
        item { Spacer(Modifier.padding(bottom = 12.dp)) }
    }
}

@Composable
private fun InfoCard(session: WorkoutSession) {
    val endedAt = session.endedAt ?: session.startedAt
    KkugiCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            InfoRow(stringResource(R.string.record_detail_performed)) {
                Text(
                    text =
                        stringResource(
                            R.string.record_detail_performed_value,
                            session.startedAt.recordDateTime(),
                            recordPerformedEnd(session.startedAt, endedAt),
                        ),
                    style = KkugiTheme.typography.t4,
                )
            }
            InfoRow(stringResource(R.string.record_detail_duration)) {
                Text(text = recordDuration(session.startedAt, endedAt), style = KkugiTheme.typography.t4)
            }
            session.source?.scheduledDate?.let { date ->
                InfoRow(stringResource(R.string.record_detail_scheduled)) {
                    Text(text = date.recordDate(), style = KkugiTheme.typography.t4)
                }
            }
            InfoRow(stringResource(R.string.record_detail_state)) { RecordStateBadge(session.state) }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = label,
            modifier = Modifier.width(64.dp),
            style = KkugiTheme.typography.t3,
            color = KkugiTheme.colors.fgNeutralMuted,
        )
        value()
    }
}

@Composable
private fun ExerciseCard(
    exercise: SessionExercise,
    plan: Boolean,
    added: Boolean,
) {
    KkugiCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = exercise.exerciseName,
                    modifier = Modifier.weight(1f, fill = false),
                    style = KkugiTheme.typography.t6.copy(fontWeight = FontWeight.Bold),
                )
                if (!plan && exercise.skipped) {
                    KkugiBadge(text = stringResource(R.string.record_exercise_skipped), tone = KkugiBadgeTone.Warning)
                }
                if (added) KkugiBadge(text = stringResource(R.string.record_exercise_added), tone = KkugiBadgeTone.Informative)
            }
            exercise.sets.forEach { set -> if (plan) PlanSet(exercise, set) else PerformedSet(exercise, set) }
        }
    }
}

@Composable
private fun PerformedSet(
    exercise: SessionExercise,
    set: SessionSet,
) {
    val actual = set.actual
    val done = set.status == SetStatus.COMPLETED && actual != null
    val colors = KkugiTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .background(if (done) colors.bgPositiveWeak else colors.bgLayerDefault, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SetNo(set.setNo)
        Text(
            text = targetText(exercise, set.target),
            modifier = Modifier.weight(1f),
            style = KkugiTheme.typography.t3,
            color = colors.fgNeutralMuted,
        )
        Text(
            text =
                when {
                    done -> actualText(exercise, actual)
                    set.status == SetStatus.SKIPPED -> stringResource(R.string.record_exercise_skipped)
                    else -> stringResource(R.string.record_set_not_done)
                },
            style = KkugiTheme.typography.t5.copy(fontWeight = if (done) FontWeight.Medium else FontWeight.Normal),
            color = if (done) colors.fgPositiveContrast else colors.fgNeutralMuted,
        )
    }
}

@Composable
private fun PlanSet(
    exercise: SessionExercise,
    set: SessionSet,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SetNo(set.setNo)
        // 계획은 목표뿐이라 "목표" 없이 값만 쓴다
        Text(text = actualText(exercise, set.target), style = KkugiTheme.typography.t5)
    }
}

@Composable
private fun SetNo(setNo: Int) {
    Text(
        text = stringResource(R.string.record_set_no, setNo),
        modifier = Modifier.width(44.dp),
        style = KkugiTheme.typography.t4,
        color = KkugiTheme.colors.fgNeutralMuted,
    )
}

@Composable
private fun LoadingCards() {
    val description = stringResource(R.string.record_loading_description)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 96.dp))
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 140.dp))
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun WorkoutRecordDetailPreview() {
    val start = Instant.parse("2026-10-27T10:02:00Z")
    val bench =
        SessionExercise(
            sortOrder = 1,
            originStartOrder = 1,
            exerciseId = 1,
            exerciseName = "풀업",
            recordType = RecordType.WEIGHT_REPS,
            weightType = WeightType.ASSISTANCE,
            restSeconds = 90,
            skipped = true,
            sets =
                listOf(
                    SessionSet(1, 1, SetValues(BigDecimal(20), 8), SetValues(BigDecimal(20), 8), SetStatus.COMPLETED, start),
                    SessionSet(2, 2, SetValues(BigDecimal(20), 8), null, SetStatus.SKIPPED, null),
                ),
        )
    KkugiTheme {
        WorkoutRecordDetailScreen(
            uiState =
                WorkoutRecordDetailUiState(
                    isLoading = false,
                    session =
                        WorkoutSession(
                            clientId = "preview",
                            startedAt = start,
                            source = SessionSource(1, "상체 A", 3, LocalDate.of(2026, 10, 26)),
                            startExercises = listOf(bench.copy(originStartOrder = null, skipped = false)),
                            performedExercises = listOf(bench),
                            state = WorkoutSessionState.SAVED,
                            endedAt = start.plusSeconds(3900),
                        ),
                ),
        )
    }
}
