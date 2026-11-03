package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [WorkoutHomeScreen]에 넘긴다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 */
@Composable
fun WorkoutHomeRoute(
    modifier: Modifier = Modifier,
    onSearchExercises: () -> Unit = {},
    onOpenRoutines: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onStartFree: () -> Unit = {},
    onResumeSession: () -> Unit = {},
    onFinishSession: (clientId: String) -> Unit = {},
    onCancelSession: (clientId: String) -> Unit = {},
    onOpenRecords: () -> Unit = {},
    consumeSelectedExerciseId: () -> Long? = { null },
    viewModel: WorkoutHomeViewModel = hiltViewModel(),
    onCreateRoutine: () -> Unit = {},
    onOpenRoutine: (Long) -> Unit = {},
    onStartSchedule: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val overview by viewModel.gOverview.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
        viewModel.onResume()
        viewModel.onGResume()
    }
    GTheme {
        GWorkoutHomeScreen(
            overview = overview,
            onCreateRoutine = onCreateRoutine,
            onOpenRoutine = onOpenRoutine,
            onStartSchedule = onStartSchedule,
            uiState = uiState,
            onSearchExercises = onSearchExercises,
            onOpenRoutines = onOpenRoutines,
            onOpenSchedule = onOpenSchedule,
            onStartFree = onStartFree,
            onResumeSession = onResumeSession,
            onFinishSession = onFinishSession,
            onCancelSession = onCancelSession,
            onOpenRecords = onOpenRecords,
            modifier = modifier,
        )
    }
}
