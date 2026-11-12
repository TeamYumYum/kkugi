package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal

/**
 * 루틴 추천 화면을 생명주기에 맞춰 연결한다. 운동 바꾸기는 검색 화면으로 가고, 돌아오면 고른 운동 ID를 한 번 소비한다.
 *
 * @param onSearchExercise 검색 화면을 연다. 처음 부위와 부위 고정을 넘긴다
 * @param onFinished 저장했거나 "내 루틴 보기"를 눌렀다. :app이 결과를 내 루틴에 넘기고 돌아간다
 * @param onOpenAiSurvey AI 설문을 연다. 주 횟수와 건강 목표(받기 전이면 null)를 처음 값으로 넘긴다(S15P31E101-575)
 */
@Composable
fun RoutineRecommendRoute(
    onBack: () -> Unit,
    onSearchExercise: (BodyPart, Boolean) -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    onCreateRoutine: () -> Unit,
    onFinished: (RoutineRecommendResult) -> Unit,
    onOpenAiSurvey: (Int, HealthGoal?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RoutineRecommendViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSearch by rememberUpdatedState(onSearchExercise)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val back = { if (viewModel.onBack()) onBack() }
    BackHandler(onBack = back)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
        viewModel.loadAiUsage()
    }
    LaunchedEffect(uiState.swapRequest) {
        uiState.swapRequest?.let {
            viewModel.onSwapRequestConsumed()
            currentOnSearch(it.bodyPart, it.lockBodyPart)
        }
    }
    LaunchedEffect(uiState.result) {
        uiState.result?.let {
            viewModel.onResultConsumed()
            currentOnFinished(it)
        }
    }
    GTheme {
        GRoutineRecommendScreen(
            uiState = uiState,
            onBack = back,
            onStyleSelected = viewModel::onStyleSelected,
            onExpand = viewModel::onExpand,
            onToggleRoutine = viewModel::onToggleRoutine,
            onSwapExercise = viewModel::onSwapExercise,
            onRemoveExercise = viewModel::onRemoveExercise,
            onRestoreExercise = viewModel::onRestoreExercise,
            onRetry = viewModel::onRetry,
            onCreateRoutine = onCreateRoutine,
            onOpenRoutines = viewModel::onOpenRoutines,
            onSave = viewModel::onSave,
            onOpenAiSurvey = { onOpenAiSurvey(uiState.timesPerWeek, uiState.healthGoal) },
            onAiRetry = viewModel::loadAiUsage,
            modifier = modifier,
        )
    }
}
