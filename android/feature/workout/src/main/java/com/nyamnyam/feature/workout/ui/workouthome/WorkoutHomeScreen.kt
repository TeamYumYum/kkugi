package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.feature.workout.R

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집은 [WorkoutHomeRoute]가 맡는다. 다른 feature나 :app이 조립할 공개 Composable이다(ADR-05).
 */
@Composable
fun WorkoutHomeScreen(
    uiState: WorkoutHomeUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onSearchExercises: () -> Unit = {},
    onOpenRoutines: () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "WorkoutHome")
        Button(onClick = onOpenRoutines) {
            Text(text = stringResource(R.string.routine_list_open))
        }
        Button(onClick = onSearchExercises) {
            Text(text = stringResource(R.string.exercise_search_open))
        }
        uiState.lastSelectedExerciseId?.let { id ->
            Text(
                text =
                    uiState.selectedExercise?.let { stringResource(R.string.exercise_selected, it.nameKo, id) }
                        ?: stringResource(R.string.exercise_selection_missing, id),
            )
        }
        if (uiState.isLoading) {
            CircularProgressIndicator()
        }
        Button(onClick = onRefresh, enabled = !uiState.isLoading) {
            Text(text = "새로고침")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WorkoutHomeScreenPreview() {
    WorkoutHomeScreen(
        uiState = WorkoutHomeUiState(),
        onRefresh = {},
    )
}
