package com.nyamnyam.feature.workout.ui.schedule

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/** 상태를 생명주기에 맞춰 수집해 [WorkoutScheduleScreen]에 넘긴다. 운동 화면에서 돌아오면 일정 상태를 다시 읽는다 */
@Composable
fun WorkoutScheduleRoute(
    onBack: () -> Unit,
    onStartSchedule: (Long) -> Unit,
    onResumeSession: () -> Unit,
    onFinishSession: (clientId: String) -> Unit,
    onCancelSession: (clientId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WorkoutScheduleViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    // 옮기기 모드의 뒤로가기는 모드만 끝낸다(플랜 S15P31E101-332 결정 8). 나중에 등록한 쪽이 먼저 받는다
    BackHandler(enabled = uiState.moving != null, onBack = viewModel::onMoveCancel)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    GTheme {
        GWorkoutScheduleScreen(
            uiState = uiState,
            onBack = onBack,
            onRefresh = viewModel::onRefresh,
            onPreviousWeek = viewModel::onPreviousWeek,
            onNextWeek = viewModel::onNextWeek,
            onDateSelected = viewModel::onDateSelected,
            onStartSchedule = onStartSchedule,
            onResumeSession = onResumeSession,
            onFinishSession = onFinishSession,
            onCancelSession = onCancelSession,
            modifier = modifier,
            onScheduleClick = viewModel::onScheduleClick,
            onAddClick = viewModel::onAddClick,
            onRoutinePicked = viewModel::onRoutinePicked,
            onMoveClick = viewModel::onMoveClick,
            onMoveConfirm = viewModel::onMoveConfirm,
            onMoveCancel = viewModel::onMoveCancel,
            onDeleteClick = viewModel::onDeleteClick,
            onDeleteConfirm = viewModel::onDeleteConfirm,
            onSheetDismissed = viewModel::onSheetDismissed,
            onNoticeDismissed = viewModel::onNoticeDismissed,
        )
    }
}
