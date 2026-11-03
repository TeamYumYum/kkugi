package com.nyamnyam.feature.workout.ui.routinelist

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * 상태를 생명주기에 맞춰 수집해 [RoutineListScreen]에 넘긴다. 편집 화면에서 돌아오면 사본을 다시 읽는다.
 *
 * @param consumeRoutineGone 편집 화면이 "없는 루틴"으로 돌아왔는지 한 번 소비한다. :app이 SavedStateHandle로 연결한다
 * @param consumeRoutineCreated 편집 화면이 새 루틴을 저장하고 돌아왔는지 한 번 소비한다. 목표가 없으면 선택 시트를 연다(S15P31E101-358)
 */
@Composable
fun RoutineListRoute(
    onBack: () -> Unit,
    onOpenRoutine: (Long) -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier = Modifier,
    onStartRoutine: (Long) -> Unit = {},
    consumeRoutineGone: () -> Boolean = { false },
    consumeRoutineCreated: () -> Boolean = { false },
    viewModel: RoutineListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        when {
            consumeRoutineGone() -> viewModel.onRoutineGone()
            consumeRoutineCreated() -> viewModel.onRoutineCreated()
            else -> viewModel.onResume()
        }
    }
    GTheme {
        GRoutineListScreen(
            uiState = uiState,
            onBack = onBack,
            onRefresh = viewModel::onRefresh,
            onOpenRoutine = onOpenRoutine,
            onCreateRoutine = onCreateRoutine,
            onStartRoutine = onStartRoutine,
            onOpenGoalSheet = viewModel::onOpenGoalSheet,
            onRetryGoal = viewModel::onRetryGoal,
            onGoalSelected = viewModel::onGoalSelected,
            onGoalSave = viewModel::onGoalSave,
            onGoalSheetDismissed = viewModel::onGoalSheetDismissed,
            modifier = modifier,
        )
    }
}
