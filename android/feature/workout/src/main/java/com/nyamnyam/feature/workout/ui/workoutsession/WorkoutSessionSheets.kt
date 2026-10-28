package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiDialogLossList
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiQuantityPicker
import com.nyamnyam.designsystem.component.KkugiQuantityPickerSize
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.tabularNumbers
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.endTimeRange
import com.nyamnyam.feature.workout.data.model.exerciseAt
import com.nyamnyam.feature.workout.data.model.lastCompletedAt
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// 진행 중 변경과 종료의 시트·대화상자(S15P31E101-99). 배치는 시안 1판(plans/S15P31E101-99-screens.html) 2·3·4장이다

/** 종목 "변경" 시트(시안 2-1·2-5). 옮길 수 없는 방향은 비활성이다 */
@Composable
internal fun ExerciseEditSheet(
    session: WorkoutSession,
    exerciseOrder: Int,
    onDismiss: () -> Unit,
    onMove: (Int, Boolean) -> Unit,
    onSkip: (Int) -> Unit,
    onUnskip: (Int) -> Unit,
) {
    val exercise = session.exerciseAt(exerciseOrder) ?: return
    val orders = session.performedExercises.map { it.sortOrder }
    val completed = exercise.sets.count { it.status == SetStatus.COMPLETED }
    val planned = if (exercise.skipped) exercise.sets.size else exercise.sets.count { it.status != SetStatus.SKIPPED }
    KkugiBottomSheet(
        onDismissRequest = onDismiss,
        title = exercise.exerciseName,
        description =
            stringResource(
                if (exercise.skipped) R.string.session_exercise_sheet_progress_skipped else R.string.session_exercise_sheet_progress,
                completed,
                planned,
            ),
    ) {
        KkugiListItem(
            title = stringResource(R.string.session_exercise_move_up),
            onClick = { onMove(exerciseOrder, true) },
            enabled = orders.first() != exerciseOrder,
        )
        KkugiListItem(
            title = stringResource(R.string.session_exercise_move_down),
            onClick = { onMove(exerciseOrder, false) },
            enabled = orders.last() != exerciseOrder,
        )
        if (exercise.skipped) {
            KkugiListItem(title = stringResource(R.string.session_exercise_unskip), onClick = { onUnskip(exerciseOrder) })
        } else {
            KkugiListItem(
                title = stringResource(R.string.session_exercise_skip),
                detail = if (completed > 0) stringResource(R.string.session_exercise_skip_keeps, completed) else null,
                onClick = { onSkip(exerciseOrder) },
                enabled = exercise.sets.any { it.status == SetStatus.PENDING },
            )
        }
    }
}

/** 종료 시트(시안 3-1-3-3). 끝난 시각은 5분씩 바꾸며 범위 끝에서 멈춘다(D23) */
@Composable
internal fun FinishSheetContent(
    session: WorkoutSession,
    sheet: FinishSheet,
    busy: Boolean,
    onDismiss: () -> Unit,
    onStep: (Boolean) -> Unit,
    onLastSet: () -> Unit,
    onConfirm: () -> Unit,
    onDiscard: () -> Unit,
) {
    val range = session.endTimeRange(sheet.openedAt)
    val lastCompleted = session.lastCompletedAt()
    val minutes = Duration.between(session.startedAt, sheet.endedAt).toMinutes().coerceAtLeast(0)
    val endTime = timeText(sheet.endedAt)
    val atFloor = sheet.endedAt <= range.start
    KkugiBottomSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.session_finish_title),
        description = stringResource(R.string.session_finish_description),
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
                KkugiButton(
                    text = stringResource(R.string.session_finish_workout),
                    onClick = onConfirm,
                    loading = busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                KkugiButton(
                    text = stringResource(R.string.session_discard),
                    onClick = onDiscard,
                    enabled = !busy,
                    size = KkugiButtonSize.Medium,
                    variant = KkugiButtonVariant.Ghost,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3)) {
            SummaryRow(
                stringResource(R.string.session_finish_duration),
                stringResource(R.string.session_finish_duration_value, minutes / 60, minutes % 60),
            )
            SummaryRow(
                stringResource(R.string.session_finish_completed),
                stringResource(R.string.session_finish_completed_value, session.completedCount()),
            )
            Text(text = stringResource(R.string.session_finish_end_time), style = KkugiTheme.typography.t5)
            KkugiQuantityPicker(
                value = endTime,
                onDecrease = { onStep(false) },
                onIncrease = { onStep(true) },
                size = KkugiQuantityPickerSize.Large,
                // 저장 중에는 시각을 바꿀 수 없다(리뷰 F1)
                enabled = !busy,
                decreaseEnabled = !atFloor,
                increaseEnabled = sheet.endedAt < range.endInclusive,
                isError = sheet.invalid,
                decreaseLabel = stringResource(R.string.session_finish_end_time_decrease),
                increaseLabel = stringResource(R.string.session_finish_end_time_increase),
                valueContentDescription = "${stringResource(R.string.session_finish_end_time)}, $endTime",
                modifier = Modifier.fillMaxWidth(),
            )
            if (lastCompleted != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.session_finish_last_set, timeText(lastCompleted)),
                        style = KkugiTheme.typography.t4,
                        color = KkugiTheme.colors.fgNeutralMuted,
                        modifier = Modifier.weight(1f),
                    )
                    KkugiButton(
                        text = stringResource(R.string.session_finish_use_last_set),
                        onClick = onLastSet,
                        enabled = !busy,
                        size = KkugiButtonSize.XSmall,
                        variant = KkugiButtonVariant.NeutralOutline,
                    )
                }
            }
            val message =
                when {
                    sheet.failed -> R.string.session_finish_failed
                    sheet.invalid -> R.string.session_finish_end_time_invalid
                    atFloor && lastCompleted != null && lastCompleted == range.start -> R.string.session_finish_end_time_floor
                    else -> null
                }
            message?.let {
                Text(
                    text = stringResource(it),
                    style = KkugiTheme.typography.t4,
                    color =
                        if (it ==
                            R.string.session_finish_end_time_floor
                        ) {
                            KkugiTheme.colors.fgNeutralMuted
                        } else {
                            KkugiTheme.colors.fgCritical
                        },
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = KkugiTheme.typography.t5, color = KkugiTheme.colors.fgNeutralMuted, modifier = Modifier.weight(1f))
        Text(
            text = value,
            style =
                KkugiTheme.typography.t5
                    .copy(fontWeight = FontWeight.Bold)
                    .tabularNumbers(),
        )
    }
}

/** 빈 기록 취소(시안 4-1)와 폐기(4-2) 확인. 취소 버튼은 운동 취소와 헷갈리지 않게 "돌아가기"다 */
@Composable
internal fun CancelConfirmDialog(
    dialog: CancelDialog,
    completed: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    when (dialog) {
        CancelDialog.EMPTY ->
            KkugiAlertDialog(
                title = stringResource(R.string.session_cancel_empty_title),
                description = stringResource(R.string.session_cancel_empty_description),
                onDismissRequest = onDismiss,
                confirmText = stringResource(R.string.session_cancel_empty_confirm),
                onConfirm = onConfirm,
                dismissText = stringResource(R.string.session_back),
                destructive = false,
            )
        CancelDialog.DISCARD ->
            KkugiAlertDialog(
                title = stringResource(R.string.session_discard_title),
                description = stringResource(R.string.session_discard_description),
                onDismissRequest = onDismiss,
                confirmText = stringResource(R.string.session_discard),
                onConfirm = onConfirm,
                dismissText = stringResource(R.string.session_back),
            ) {
                KkugiDialogLossList(listOf(KkugiIcons.dumbbell to stringResource(R.string.session_discard_loss, completed)))
            }
    }
}

/** 예: 오후 10:42 */
private fun timeText(instant: Instant): String = TIME_FORMAT.format(instant.atZone(ZoneId.systemDefault()))

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
