package com.nyamnyam.feature.workout.ui.schedule

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R

/** 일정 화면의 시트와 대화상자(시안 S15P31E101-332 1판 2-1·2-3·3-1·3-2). 보내는 중에는 줄을 끈다 */
@Composable
internal fun ScheduleSheetHost(
    sheet: ScheduleSheet,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onMoveClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onRoutinePicked: (Long) -> Unit,
) {
    when (sheet) {
        is ScheduleSheet.Edit ->
            KkugiBottomSheet(
                onDismissRequest = onDismiss,
                title = sheet.item.routineName ?: stringResource(R.string.schedule_routine_missing),
                description = stringResource(R.string.schedule_edit_sheet_description, MONTH_DAY_FORMAT.format(sheet.date)),
            ) {
                KkugiListItem(title = stringResource(R.string.schedule_move), showChevron = true, onClick = onMoveClick)
                KkugiListItem(title = stringResource(R.string.schedule_delete), onClick = onDeleteClick)
            }
        is ScheduleSheet.DeleteConfirm ->
            KkugiAlertDialog(
                title = stringResource(R.string.schedule_delete_title),
                description =
                    stringResource(
                        R.string.schedule_delete_description,
                        sheet.item.routineName ?: stringResource(R.string.schedule_routine_missing),
                        MONTH_DAY_FORMAT.format(sheet.date),
                    ),
                onDismissRequest = onDismiss,
                confirmText = stringResource(R.string.schedule_delete),
                onConfirm = onDeleteConfirm,
                dismissText = stringResource(R.string.schedule_cancel),
            )
        is ScheduleSheet.Add ->
            KkugiBottomSheet(
                onDismissRequest = onDismiss,
                title = stringResource(R.string.schedule_add_sheet_title, MONTH_DAY_FORMAT.format(sheet.date)),
            ) {
                if (sheet.routines.isEmpty()) {
                    KkugiCallout(
                        text = stringResource(R.string.schedule_add_no_routine),
                        modifier = Modifier.padding(horizontal = KkugiTheme.spacing.globalGutter),
                    )
                }
                sheet.routines.forEach { routine ->
                    KkugiListItem(
                        title = routine.name,
                        detail = stringResource(R.string.schedule_routine_summary, routine.exerciseCount, routine.setCount),
                        showChevron = true,
                        onClick = { onRoutinePicked(routine.id) },
                        enabled = !isSubmitting,
                    )
                }
            }
    }
}
