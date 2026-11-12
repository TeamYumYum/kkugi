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
import com.nyamnyam.feature.workout.ui.workouthome.rememberMinuteClock
import com.nyamnyam.feature.workout.ui.workoutstart.PendingStart

/**
 * 상태를 생명주기에 맞춰 수집해 [GWorkoutScheduleScreen]에 넘긴다(시안 W22b). 운동 화면에서 돌아오면 일정 상태를 다시 읽는다.
 *
 * @param onOpenRecords 오른쪽 위 "기록 목록"
 * @param onOpenRecord 끝낸 일정 줄과 일정 없이 한 운동 줄. 세션 ID와 서버 ID(모르면 null)로 기록 상세를 연다
 * @param onCreateRoutine W23에서 루틴이 없을 때의 "직접 만들기"
 * @param onSaveAndStart W27 "저장하고 … 시작". 진행 중 세션을 끝내기 확인으로 열고, 끝난 뒤 그 일정을 시작하게 한다
 * @param onDiscardAndStart W27 "버리고 … 시작". 진행 중 세션을 운동 취소 확인으로 열고, 버린 뒤 그 일정을 시작하게 한다
 */
@Composable
fun WorkoutScheduleRoute(
    onBack: () -> Unit,
    onStartSchedule: (Long) -> Unit,
    onResumeSession: () -> Unit,
    onFinishSession: (clientId: String) -> Unit,
    onCancelSession: (clientId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenRecords: () -> Unit = {},
    onOpenRecord: (clientId: String, serverId: Long?) -> Unit = { _, _ -> },
    onCreateRoutine: () -> Unit = {},
    onSaveAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    onDiscardAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    viewModel: WorkoutScheduleViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val now = rememberMinuteClock(uiState.active?.startedAt)
    BackHandler(onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    GTheme {
        GWorkoutScheduleScreen(
            uiState = uiState,
            actions =
                WorkoutScheduleActions(
                    onBack = onBack,
                    onOpenRecords = onOpenRecords,
                    onOpenRecord = onOpenRecord,
                    onPreviousMonth = viewModel::onPreviousMonth,
                    onNextMonth = viewModel::onNextMonth,
                    onDateSelected = viewModel::onDateSelected,
                    onStartSchedule = onStartSchedule,
                    onResumeSession = onResumeSession,
                    onFinishSession = onFinishSession,
                    onCancelSession = onCancelSession,
                    onSaveAndStart = onSaveAndStart,
                    onDiscardAndStart = onDiscardAndStart,
                    onCreateRoutine = onCreateRoutine,
                    onRefresh = viewModel::onRefresh,
                    onScheduleClick = viewModel::onScheduleClick,
                    onAddClick = viewModel::onAddClick,
                    onRoutinePicked = viewModel::onRoutinePicked,
                    onAddConfirm = viewModel::onAddConfirm,
                    onMoveClick = viewModel::onMoveClick,
                    onMoveDateSelected = viewModel::onMoveDateSelected,
                    onMoveConfirm = viewModel::onMoveConfirm,
                    onDeleteClick = viewModel::onDeleteClick,
                    onDeleteConfirm = viewModel::onDeleteConfirm,
                    onSheetDismissed = viewModel::onSheetDismissed,
                    onNoticeDismissed = viewModel::onNoticeDismissed,
                ),
            now = now,
            modifier = modifier,
        )
    }
}
