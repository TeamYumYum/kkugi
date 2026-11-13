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
 * 종목 추가 결과는 검색 화면이 이 화면 항목의 SavedStateHandle에 둔 ID 목록을 복귀 때 [consumeSelectedExerciseIds]로 한 번 받는다
 * (-95 Q1, W4 복수 선택 S15P31E101-645). 종목 상세가 열려 있으면 뒤로 가기는 상세만 닫는다.
 *
 * 저장하지 않은 수정이 있으면 목록에서 뒤로 갈 때 버릴지 묻는다. 루틴으로 운동을 시작하는 곳은 운동 탭의 "오늘" 카드뿐이다.
 * 기기의 연결 상태를 보고 연결이 없으면 들어오자마자 편집을 막는다(W3′-3). "일정" 줄은 날짜 고르기 시트(W22c)를 연다.
 */
@Composable
fun RoutineEditorRoute(
    onBack: () -> Unit,
    onFinished: (RoutineEditorResult) -> Unit,
    onAddExercise: () -> Unit,
    consumeSelectedExerciseIds: () -> List<Long>?,
    modifier: Modifier = Modifier,
    viewModel: RoutineEditorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline = rememberIsOnline()
    val currentOnFinished by rememberUpdatedState(onFinished)
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // 저장하지 않은 수정이 있으면 목록에서 뒤로 갈 때 버릴지 묻는다. 종목 상세의 뒤로 가기는 초안을 지키므로 묻지 않는다
    val back = {
        when {
            uiState.openedExerciseIndex != null -> viewModel.onCloseExercise()
            uiState.isDirty -> viewModel.onDiscardRequested()
            else -> onBack()
        }
    }
    BackHandler(enabled = !imeVisible, onBack = back)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseIds()?.let(viewModel::onExercisesSelected)
    }
    LaunchedEffect(uiState.result) {
        uiState.result?.let { result ->
            viewModel.onResultConsumed()
            currentOnFinished(result)
        }
    }
    GTheme {
        RoutineEditorScreen(
            uiState = uiState,
            isOnline = isOnline,
            onOpenSchedule = viewModel::onOpenDates,
            onBack = back,
            onNameChanged = viewModel::onNameChanged,
            onRestChanged = viewModel::onRestChanged,
            onTargetChanged = viewModel::onTargetChanged,
            onAddSet = viewModel::onAddSet,
            onCopySet = viewModel::onCopySet,
            onRemoveSet = viewModel::onRemoveSet,
            onRemoveExercise = viewModel::onRemoveExercise,
            onOpenExercise = viewModel::onOpenExercise,
            onAddExercise = onAddExercise,
            onSave = viewModel::onSave,
            onDeleteRequested = viewModel::onDeleteRequested,
            onDeleteDismissed = viewModel::onDeleteDismissed,
            onDeleteConfirmed = viewModel::onDeleteConfirmed,
            onRetryLoad = viewModel::onRetryLoad,
            onLoadRecent = viewModel::onLoadRecent,
            onDiscardConfirmed = {
                viewModel.onDiscardDismissed()
                onBack()
            },
            onDiscardDismissed = viewModel::onDiscardDismissed,
            onNoticeDismissed = viewModel::onNoticeDismissed,
            onUndoRemove = viewModel::onUndoRemove,
            onRemovedDismissed = viewModel::onRemovedDismissed,
            onToggleDate = viewModel::onToggleDate,
            onConfirmDates = viewModel::onConfirmDates,
            onDatesDismissed = viewModel::onDatesDismissed,
            onScheduledDismissed = viewModel::onScheduledConsumed,
            modifier = modifier,
        )
    }
}
