package com.nyamnyam.feature.workout.ui.airecommend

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
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult

/**
 * AI 추천 결과를 생명주기에 맞춰 연결한다. 운동 바꾸기는 규칙 추천처럼 검색 화면으로 가고, 돌아오면 고른 운동 ID를 한 번 소비한다.
 *
 * @param onBack 설문으로 돌아간다. "설문 고쳐서 다시 받기"도 같다(입력은 설문에 남아 있다)
 * @param onFinished 저장했거나 "내 루틴 보기"를 눌렀다. :app이 결과를 내 루틴에 넘기고 추천 흐름을 닫는다
 */
@Composable
fun AiRoutineResultRoute(
    onBack: () -> Unit,
    onSearchExercise: (BodyPart, Boolean) -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    onFinished: (RoutineRecommendResult) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiRoutineResultViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSearch by rememberUpdatedState(onSearchExercise)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val back = { if (viewModel.onBack()) onBack() }
    BackHandler(onBack = back)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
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
        GAiRoutineResultScreen(
            uiState = uiState,
            onBack = back,
            onExpand = viewModel::onExpand,
            onToggleRoutine = viewModel::onToggleRoutine,
            onSwapExercise = viewModel::onSwapExercise,
            onRemoveExercise = viewModel::onRemoveExercise,
            onRestoreExercise = viewModel::onRestoreExercise,
            onRetry = viewModel::onRetry,
            onOpenRoutines = viewModel::onOpenRoutines,
            onRetakeSurvey = back,
            onSave = viewModel::onSave,
            modifier = modifier,
        )
    }
}
