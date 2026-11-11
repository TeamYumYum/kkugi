package com.nyamnyam.feature.workout.ui.workouthome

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

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [WorkoutHomeScreen]에 넘긴다(시안 G W1·W14).
 * 화면이 보일 때마다(RESUMED) 사본과 목표를 다시 읽는다. 운동 화면에서 시작하거나 이어 한 결과가 반영된다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onOpenRecords 앱바 달력 단추. 운동 기록 목록(W10)으로 간다
 * @param onOpenSchedule "01 오늘" 오른쪽 링크와 이번 주 일정 타일. 날짜별 일정 화면으로 간다
 * @param onOpenRoutines "02 이번 주" 오른쪽 "루틴 N개". 루틴 목록(목표 바꾸기 포함)으로 간다
 * @param onOpenRecommend 추천 타일·단추. 값은 추천에 쓸 주당 횟수다
 */
@Composable
fun WorkoutHomeRoute(
    modifier: Modifier = Modifier,
    onOpenRoutines: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onStartFree: () -> Unit = {},
    onResumeSession: () -> Unit = {},
    onFinishSession: (clientId: String) -> Unit = {},
    onCancelSession: (clientId: String) -> Unit = {},
    onOpenRecords: () -> Unit = {},
    onCreateRoutine: () -> Unit = {},
    onOpenRoutine: (Long) -> Unit = {},
    onStartSchedule: (Long) -> Unit = {},
    onOpenRecommend: (Int) -> Unit = {},
    viewModel: WorkoutHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnOpenRecommend by rememberUpdatedState(onOpenRecommend)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    LaunchedEffect(uiState.openRecommend) {
        uiState.openRecommend?.let { times ->
            viewModel.onRecommendOpened()
            currentOnOpenRecommend(times)
        }
    }
    GTheme {
        WorkoutHomeScreen(
            uiState = uiState,
            actions =
                WorkoutHomeActions(
                    onOpenRecords = onOpenRecords,
                    onOpenSchedule = onOpenSchedule,
                    onOpenRoutines = onOpenRoutines,
                    onOpenRoutine = onOpenRoutine,
                    onCreateRoutine = onCreateRoutine,
                    onStartSchedule = onStartSchedule,
                    onStartFree = onStartFree,
                    onResumeSession = onResumeSession,
                    onFinishSession = onFinishSession,
                    onCancelSession = onCancelSession,
                    onRecommend = viewModel::onRecommend,
                    onGoalSelected = viewModel::onGoalSelected,
                    onRetry = viewModel::onRetry,
                ),
            modifier = modifier,
        )
    }
}
