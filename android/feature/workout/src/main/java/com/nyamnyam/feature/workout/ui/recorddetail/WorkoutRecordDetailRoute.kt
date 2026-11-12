package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * 상태를 수집해 [WorkoutRecordDetailScreen]에 넘긴다. 경로 인자는 [WorkoutRecordDetailNavigation]이다.
 *
 * @param onOpenExercise 종목 이름 줄. 그 운동의 변화와 PR(W54·W57)로 간다. 값은 운동 ID다
 * @param onOpenRoutine 맨 아래 "{루틴} 편집하기". 루틴 편집(W3)으로 간다. 값은 루틴 ID다
 */
@Composable
fun WorkoutRecordDetailRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenExercise: ((Long) -> Unit)? = null,
    onOpenRoutine: ((Long) -> Unit)? = null,
    viewModel: WorkoutRecordDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GTheme {
        WorkoutRecordDetailScreen(
            uiState = uiState,
            modifier = modifier,
            onBack = onBack,
            onRetry = viewModel::onRetry,
            onOpenExercise = onOpenExercise,
            onOpenRoutine = onOpenRoutine,
        )
    }
}
