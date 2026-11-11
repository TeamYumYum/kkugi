package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/** 상태를 수집해 [WorkoutRecordDetailScreen]에 넘긴다. 경로 인자는 [WorkoutRecordDetailNavigation]이다 */
@Composable
fun WorkoutRecordDetailRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WorkoutRecordDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GTheme {
        GWorkoutRecordDetailScreen(
            uiState = uiState,
            modifier = modifier,
            onBack = onBack,
            onRetry = viewModel::onRetry,
            onShowPlan = viewModel::onShowPlan,
            onExerciseClick = viewModel::onExerciseClick,
            onPersonalRecordsDismiss = viewModel::onPersonalRecordsDismiss,
            onPersonalRecordsRetry = viewModel::onPersonalRecordsRetry,
        )
    }
}
