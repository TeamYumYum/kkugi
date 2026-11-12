package com.nyamnyam.feature.workout.ui.recordlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary

/** 상태를 수집해 [WorkoutRecordListScreen]에 넘긴다. 화면에 돌아올 때마다 다시 읽는다(플랜 S15P31E101-117 결정 11, S15P31E101-644 결정 13) */
@Composable
fun WorkoutRecordListRoute(
    onBack: () -> Unit,
    onOpenRecord: (WorkoutRecordSummary) -> Unit,
    modifier: Modifier = Modifier,
    onOpenExerciseStats: (() -> Unit)? = null,
    viewModel: WorkoutRecordListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    GTheme {
        WorkoutRecordListScreen(
            uiState = uiState,
            modifier = modifier,
            onBack = onBack,
            onRetry = viewModel::onRetry,
            onLoadMore = viewModel::onLoadMore,
            onOpenRecord = onOpenRecord,
            onOpenExerciseStats = onOpenExerciseStats,
        )
    }
}
