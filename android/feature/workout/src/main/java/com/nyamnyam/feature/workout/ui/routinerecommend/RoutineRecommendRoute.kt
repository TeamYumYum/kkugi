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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.HealthGoal
import kotlinx.coroutines.flow.first

/**
 * 루틴 추천 화면을 생명주기에 맞춰 연결한다. 운동 바꾸기는 검색 화면으로 가고, 돌아오면 고른 운동 ID를 한 번 소비한다.
 *
 * @param onSearchExercise 검색 화면을 연다. 처음 부위와 부위 고정을 넘긴다
 * @param onFinished 가져왔거나(SAVED와 가져온 수) 저장됐는지 모르는 화면에서 뒤로 갔다(UNKNOWN과 0).
 *   :app이 결과와 수를 연 화면에 넘기고 돌아간다. 연 화면이 "루틴 N개를 가져왔어요" 알림을 띄운다
 * @param onOpenRoutineList 저장됐는지 모를 때 "내 루틴 보기"를 눌렀다. :app이 결과를 넘기고 내 루틴 목록으로 간다
 * @param onOpenAiSurvey AI 설문을 연다. 주 횟수와 건강 목표(받기 전이면 null)를 처음 값으로 넘긴다(S15P31E101-575)
 */
@Composable
fun RoutineRecommendRoute(
    onBack: () -> Unit,
    onSearchExercise: (SwapRequest) -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    onCreateRoutine: () -> Unit,
    onFinished: (RoutineRecommendResult, Int) -> Unit,
    onOpenRoutineList: (RoutineRecommendResult) -> Unit,
    onOpenAiSurvey: (Int, HealthGoal?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RoutineRecommendViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSearch by rememberUpdatedState(onSearchExercise)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnOpenRoutineList by rememberUpdatedState(onOpenRoutineList)
    val back = { if (viewModel.onBack()) onBack() }
    BackHandler(onBack = back)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
        viewModel.loadAiUsage()
    }
    LaunchedEffect(uiState.swapRequest) {
        uiState.swapRequest?.let {
            viewModel.onSwapRequestConsumed()
            currentOnSearch(it)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(uiState.result) {
        uiState.result?.let {
            // 저장 중에 다른 화면(AI 설문, 종목 바꾸기)으로 갔다가 돌아오는 전환 중이면 화면을 꺼낼 수 없다.
            // 결과를 먼저 소비하면 화면이 닫히지 않고 남으므로 RESUMED가 된 뒤에 소비한다
            lifecycle.currentStateFlow.first { state -> state.isAtLeast(Lifecycle.State.RESUMED) }
            val toList = uiState.openRoutineList
            val count = uiState.savedCount
            viewModel.onResultConsumed()
            if (toList) currentOnOpenRoutineList(it) else currentOnFinished(it, count)
        }
    }
    GTheme {
        GRoutineRecommendScreen(
            uiState = uiState,
            actions =
                RoutineRecommendActions(
                    onBack = back,
                    onToggleRoutine = viewModel::onToggleRoutine,
                    onExerciseClick = viewModel::onExerciseClick,
                    onSheetDismissed = viewModel::onSheetDismissed,
                    onSwapExercise = viewModel::onSwapExercise,
                    onRemoveExercise = viewModel::onRemoveExercise,
                    onRetry = viewModel::onRetry,
                    onRetrySection = viewModel::onRetrySection,
                    onCreateRoutine = onCreateRoutine,
                    onOpenRoutines = viewModel::onOpenRoutines,
                    onSave = viewModel::onSave,
                    onOpenAiSurvey = { if (!uiState.isSaving) onOpenAiSurvey(uiState.timesPerWeek, uiState.healthGoal) },
                    onAiRetry = viewModel::loadAiUsage,
                    onShuffle = viewModel::onShuffle,
                    onShuffleNoticeShown = viewModel::onShuffleNoticeShown,
                ),
            modifier = modifier,
        )
    }
}
