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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import com.nyamnyam.feature.workout.ui.routinerecommend.SwapRequest
import kotlinx.coroutines.flow.first

/**
 * AI 추천 결과를 생명주기에 맞춰 연결한다. 운동 바꾸기는 규칙 추천처럼 검색 화면으로 가고, 돌아오면 고른 운동 ID를 한 번 소비한다.
 *
 * @param onBack 설문으로 돌아간다. "설문 고쳐서 다시 받기"도 같다(입력은 설문에 남아 있다).
 *   결과가 보이면 확인 창에서 나가기를 고른 뒤에만 부른다(S15P31E101-733)
 * @param onFinished 가져왔거나(가져온 수와 함께) 저장됐는지 모르는 화면에서 뒤로 갔다(수 0).
 *   :app이 결과와 수를 넘기고 추천 흐름을 닫는다. 추천을 연 화면이 "루틴 N개를 가져왔어요" 알림을 띄운다
 * @param onOpenRoutineList 저장됐는지 모를 때 "내 루틴 보기"를 눌렀다. :app이 결과를 넘기고 추천 흐름을 닫은 뒤 내 루틴 목록을 연다
 * @param onCreateRoutine 저장 실패 화면의 "루틴 직접 만들기"
 */
@Composable
fun AiRoutineResultRoute(
    onBack: () -> Unit,
    onSearchExercise: (SwapRequest) -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    onFinished: (RoutineRecommendResult, Int) -> Unit,
    onOpenRoutineList: (RoutineRecommendResult) -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiRoutineResultViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSearch by rememberUpdatedState(onSearchExercise)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnOpenRoutineList by rememberUpdatedState(onOpenRoutineList)
    val back = { if (viewModel.onBack()) onBack() }
    val retake = { if (viewModel.onRetakeSurvey()) onBack() }
    BackHandler(onBack = back)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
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
        GAiRoutineResultScreen(
            uiState = uiState,
            actions =
                AiRoutineResultActions(
                    onBack = back,
                    onToggleRoutine = viewModel::onToggleRoutine,
                    onExerciseClick = viewModel::onExerciseClick,
                    onSheetDismissed = viewModel::onSheetDismissed,
                    onSwapExercise = viewModel::onSwapExercise,
                    onRemoveExercise = viewModel::onRemoveExercise,
                    onRetry = viewModel::onRetry,
                    onOpenRoutines = viewModel::onOpenRoutines,
                    onCreateRoutine = onCreateRoutine,
                    onRetakeSurvey = retake,
                    onLeaveConfirm = { if (viewModel.onLeaveConfirmed()) onBack() },
                    onLeaveDismiss = viewModel::onLeaveDismissed,
                    onSave = viewModel::onSave,
                ),
            modifier = modifier,
        )
    }
}
