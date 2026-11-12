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
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import com.nyamnyam.feature.workout.ui.routinerecommend.SwapRequest

/**
 * AI 추천 결과를 생명주기에 맞춰 연결한다. 운동 바꾸기는 규칙 추천처럼 검색 화면으로 가고, 돌아오면 고른 운동 ID를 한 번 소비한다.
 *
 * @param onBack 설문으로 돌아간다. "설문 고쳐서 다시 받기"도 같다(입력은 설문에 남아 있다)
 * @param onFinished 저장 뒤 화면이나 저장됐는지 모르는 화면에서 뒤로 갔다. :app이 결과를 넘기고 추천 흐름을 닫는다
 * @param onOpenRoutineList "내 루틴 보기"를 눌렀다. :app이 결과를 넘기고 추천 흐름을 닫은 뒤 내 루틴 목록을 연다
 * @param onOpenRoutine 저장 뒤 화면(W46)의 "세부 설정"
 * @param onOpenSchedule 저장 뒤 화면의 "일정 잡기"
 * @param onCreateRoutine 저장 실패 화면의 "루틴 직접 만들기"
 */
@Composable
fun AiRoutineResultRoute(
    onBack: () -> Unit,
    onSearchExercise: (SwapRequest) -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    onFinished: (RoutineRecommendResult) -> Unit,
    onOpenRoutineList: (RoutineRecommendResult) -> Unit,
    onOpenRoutine: (Long) -> Unit,
    onOpenSchedule: () -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiRoutineResultViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSearch by rememberUpdatedState(onSearchExercise)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnOpenRoutineList by rememberUpdatedState(onOpenRoutineList)
    val back = { if (viewModel.onBack()) onBack() }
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
    LaunchedEffect(uiState.result) {
        uiState.result?.let {
            val toList = uiState.openRoutineList
            viewModel.onResultConsumed()
            if (toList) currentOnOpenRoutineList(it) else currentOnFinished(it)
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
                    onOpenRoutine = onOpenRoutine,
                    onOpenSchedule = onOpenSchedule,
                    onCreateRoutine = onCreateRoutine,
                    onRetakeSurvey = back,
                    onSave = viewModel::onSave,
                ),
            modifier = modifier,
        )
    }
}
