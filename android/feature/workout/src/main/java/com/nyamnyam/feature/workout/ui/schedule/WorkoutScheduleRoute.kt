package com.nyamnyam.feature.workout.ui.schedule

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 상태를 생명주기에 맞춰 수집해 [WorkoutScheduleScreen]에 넘긴다. 운동 화면에서 돌아오면 일정 상태를 다시 읽는다 */
@Composable
fun WorkoutScheduleRoute(
    onBack: () -> Unit,
    onStartSchedule: (Long) -> Unit,
    onResumeSession: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WorkoutScheduleViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    WorkoutScheduleScreen(
        uiState = uiState,
        onBack = onBack,
        onRefresh = viewModel::onRefresh,
        onPreviousWeek = viewModel::onPreviousWeek,
        onNextWeek = viewModel::onNextWeek,
        onDateSelected = viewModel::onDateSelected,
        onStartSchedule = onStartSchedule,
        onResumeSession = onResumeSession,
        modifier = modifier,
    )
}
