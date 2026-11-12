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
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import com.nyamnyam.feature.workout.ui.workoutstart.PendingStart

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [WorkoutHomeScreen]에 넘긴다(시안 W1′·W14·W17·W29).
 * 화면이 보일 때마다(RESUMED) 사본과 목표를 다시 읽는다. 운동 화면에서 시작하거나 이어 한 결과가 반영된다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onOpenSchedule 오른쪽 위 달력 단추와 이번 주 일정 타일. 한 달 일정 화면(W22b)으로 간다. 기록 목록은 그 화면 오른쪽 위에 있다
 * @param onOpenRoutines "내 루틴 전체 보기". 내 루틴(W18)으로 간다
 * @param onOpenStart 오늘 일정이 있는 날의 "다른 운동으로 시작". 운동 시작 화면으로 간다
 * @param onStartRoutine 일정이 없는 날 루틴 줄의 "시작"과 W27 뒤에 이어 시작할 루틴
 * @param onStartFree "빈 운동으로 시작"(W26)
 * @param onResumeSession 진행 중 카드의 "돌아가기"와 W29 "이어 하기"
 * @param onFinishSession W29 "끝내고 저장하기". 진행 중 세션의 끝내기 전 확인(W31)을 연다
 * @param onCancelSession W29 "기록 버리기". 진행 중 세션의 운동 취소 확인(W28)을 연다
 * @param onOpenRecommend W14 "꾸기에게 추천받기". 값은 추천에 쓸 주당 횟수이며 규칙 추천(W43)으로 간다
 * @param consumeRecommendResult 추천 화면이 남긴 결과를 한 번 소비한다. 루틴 목록과 같은 방식이다(S15P31E101-490)
 * @param consumePendingStart W27에서 고른 "끝내거나 버린 뒤 시작할 운동"을 한 번 소비한다
 */
@Composable
fun WorkoutHomeRoute(
    modifier: Modifier = Modifier,
    onOpenRoutines: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onOpenStart: () -> Unit = {},
    onStartRoutine: (Long) -> Unit = {},
    onStartFree: () -> Unit = {},
    onResumeSession: () -> Unit = {},
    onFinishSession: (clientId: String) -> Unit = {},
    onCancelSession: (clientId: String) -> Unit = {},
    onCreateRoutine: () -> Unit = {},
    onOpenRoutine: (Long) -> Unit = {},
    onStartSchedule: (Long) -> Unit = {},
    onOpenRecommend: (Int) -> Unit = {},
    consumeRecommendResult: () -> RoutineRecommendResult? = { null },
    consumeRecommendCount: () -> Int? = { null },
    consumePendingStart: () -> PendingStart? = { null },
    viewModel: WorkoutHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnOpenRecommend by rememberUpdatedState(onOpenRecommend)
    val currentOnStartRoutine by rememberUpdatedState(onStartRoutine)
    val currentOnStartSchedule by rememberUpdatedState(onStartSchedule)
    val currentOnStartFree by rememberUpdatedState(onStartFree)
    // 진행 중 카드가 있을 때만 "운동 N분째"를 분마다 다시 그린다
    val now = rememberMinuteClock((uiState.today as? TodayTile.Active)?.startedAt)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val recommendResult = consumeRecommendResult()
        val recommendCount = consumeRecommendCount()
        viewModel.onResume(consumePendingStart())
        recommendResult?.let { viewModel.onRecommendResult(it, recommendCount) }
    }
    LaunchedEffect(uiState.openRecommend) {
        uiState.openRecommend?.let { times ->
            viewModel.onRecommendOpened()
            currentOnOpenRecommend(times)
        }
    }
    LaunchedEffect(uiState.startPending) {
        uiState.startPending?.let { next ->
            viewModel.onPendingStartOpened()
            when (next) {
                is PendingStart.Routine -> currentOnStartRoutine(next.routineId)
                is PendingStart.Schedule -> currentOnStartSchedule(next.scheduleId)
                PendingStart.Free -> currentOnStartFree()
            }
        }
    }
    GTheme {
        WorkoutHomeScreen(
            uiState = uiState,
            actions =
                WorkoutHomeActions(
                    onOpenSchedule = onOpenSchedule,
                    onOpenRoutines = onOpenRoutines,
                    onOpenRoutine = onOpenRoutine,
                    onCreateRoutine = onCreateRoutine,
                    onStartSchedule = onStartSchedule,
                    onStartRoutine = onStartRoutine,
                    onStartFree = onStartFree,
                    onOpenStart = onOpenStart,
                    onResumeSession = onResumeSession,
                    onFinishSession = onFinishSession,
                    onCancelSession = onCancelSession,
                    onRecommend = viewModel::onRecommend,
                    onGoalSelected = viewModel::onGoalSelected,
                    onOpenGoalSheet = viewModel::onOpenGoalSheet,
                    onGoalSheetSelected = viewModel::onGoalSheetSelected,
                    onGoalSheetSave = viewModel::onGoalSheetSave,
                    onGoalSheetDismissed = viewModel::onGoalSheetDismissed,
                    onUnfinishedDismissed = viewModel::onUnfinishedDismissed,
                    onRetry = viewModel::onRetry,
                ),
            now = now,
            modifier = modifier,
        )
    }
}
