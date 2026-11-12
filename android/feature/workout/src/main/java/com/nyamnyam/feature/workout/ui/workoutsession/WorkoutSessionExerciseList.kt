package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession

/** 종목 목록(시안 밖): 종목을 골라 보거나 옮기고, 순서·건너뛰기 시트를 열고, 종목을 더한다 */
@Composable
internal fun ExerciseListSheet(
    uiState: WorkoutSessionUiState,
    session: WorkoutSession,
    actions: WorkoutSessionActions,
) {
    GSheet(onDismiss = { actions.onExerciseList(false) }, title = stringResource(R.string.session_exercise_list_title)) {
        session.performedExercises.forEachIndexed { index, exercise ->
            val completed = exercise.sets.count { it.status == SetStatus.COMPLETED }
            val planned = if (exercise.skipped) exercise.sets.size else exercise.sets.count { it.status != SetStatus.SKIPPED }
            val current = exercise.sortOrder == uiState.displayedExercise?.sortOrder
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { actions.onViewExercise(exercise.sortOrder) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GText("%02d".format(index + 1), style = GTheme.typography.small.gNum(), color = GTheme.colors.muted)
                Column(Modifier.weight(1f)) {
                    GText(exercise.exerciseName, style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold))
                    GText(
                        stringResource(exercise.progressText(), completed, planned),
                        style = GTheme.typography.small,
                        color = GTheme.colors.muted,
                    )
                }
                if (current) {
                    GText(
                        stringResource(R.string.session_exercise_current),
                        style = GTheme.typography.tag,
                        color = GTheme.colors.primaryInk,
                    )
                }
                TextAction(stringResource(R.string.session_exercise_edit), { actions.onExerciseSheet(exercise.sortOrder) })
            }
        }
        GButton(
            stringResource(R.string.routine_add_exercise),
            {
                actions.onExerciseList(false)
                actions.onAddExercise()
            },
            Modifier.fillMaxWidth(),
            tone = GButtonTone.Line,
        )
    }
}
