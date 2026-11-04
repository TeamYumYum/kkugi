package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * 상태를 수집해 [RoutineEditorScreen]에 넘기고, 저장·삭제가 끝나거나 루틴이 없어지면(GONE) [onFinished]를 한 번 부른다.
 * 종목 추가 결과는 검색 화면이 이 화면 항목의 SavedStateHandle에 둔 ID를 복귀 때 [consumeSelectedExerciseId]로 한 번 받는다(-95 Q1).
 *
 * @param onStartRoutine "이 루틴으로 시작" 진입점. null이면 버튼을 그리지 않는다. 시작 화면(-98)이 생기면 :app이 연결한다
 */
@Composable
fun RoutineEditorRoute(
    onBack: () -> Unit,
    onFinished: (RoutineEditorResult) -> Unit,
    onAddExercise: () -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    modifier: Modifier = Modifier,
    onStartRoutine: ((Long) -> Unit)? = null,
    viewModel: RoutineEditorViewModel = hiltViewModel(),
    onOpenSchedule: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnFinished by rememberUpdatedState(onFinished)
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !imeVisible, onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
    }
    LaunchedEffect(uiState.result) {
        uiState.result?.let { result ->
            viewModel.onResultConsumed()
            currentOnFinished(result)
        }
    }
    GTheme {
        GRoutineEditorScreen(
            uiState = uiState,
            onOpenSchedule = onOpenSchedule,
            onBack = onBack,
            onNameChanged = viewModel::onNameChanged,
            onRestChanged = viewModel::onRestChanged,
            onTargetChanged = viewModel::onTargetChanged,
            onAddSet = viewModel::onAddSet,
            onCopySet = viewModel::onCopySet,
            onRemoveSet = viewModel::onRemoveSet,
            onRemoveExercise = viewModel::onRemoveExercise,
            onAddExercise = onAddExercise,
            onSave = viewModel::onSave,
            onDeleteRequested = viewModel::onDeleteRequested,
            onDeleteDismissed = viewModel::onDeleteDismissed,
            onDeleteConfirmed = viewModel::onDeleteConfirmed,
            onRetryLoad = viewModel::onRetryLoad,
            onStartRoutine = onStartRoutine,
            onLoadRecent = viewModel::onLoadRecent,
            modifier = modifier,
        )
    }
}
