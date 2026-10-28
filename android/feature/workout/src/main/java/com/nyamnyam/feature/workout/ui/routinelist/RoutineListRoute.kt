package com.nyamnyam.feature.workout.ui.routinelist

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * 상태를 생명주기에 맞춰 수집해 [RoutineListScreen]에 넘긴다. 편집 화면에서 돌아오면 사본을 다시 읽는다.
 *
 * @param consumeRoutineGone 편집 화면이 "없는 루틴"으로 돌아왔는지 한 번 소비한다. :app이 SavedStateHandle로 연결한다
 */
@Composable
fun RoutineListRoute(
    onBack: () -> Unit,
    onOpenRoutine: (Long) -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier = Modifier,
    onStartRoutine: (Long) -> Unit = {},
    consumeRoutineGone: () -> Boolean = { false },
    viewModel: RoutineListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (consumeRoutineGone()) viewModel.onRoutineGone() else viewModel.onResume()
    }
    RoutineListScreen(
        uiState = uiState,
        onBack = onBack,
        onRefresh = viewModel::onRefresh,
        onOpenRoutine = onOpenRoutine,
        onCreateRoutine = onCreateRoutine,
        onStartRoutine = onStartRoutine,
        modifier = modifier,
    )
}
