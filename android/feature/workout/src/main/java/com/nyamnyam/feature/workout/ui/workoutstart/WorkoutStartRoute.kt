package com.nyamnyam.feature.workout.ui.workoutstart

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.ui.workouthome.rememberMinuteClock

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [WorkoutStartScreen]에 넘긴다. 화면이 보일 때마다(RESUMED) 사본을 다시 읽는다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onStartRoutine 루틴 줄의 "시작". 그 루틴으로 운동을 시작한다
 * @param onStartSchedule "오늘 일정"의 "시작". 그 일정으로 운동을 시작한다
 * @param onStartFree "빈 운동으로 시작". 빈 자유 운동을 시작한다
 * @param onCreateRoutine 루틴이 없을 때의 "루틴 만들기". 빈 루틴 편집으로 간다
 * @param onResumeSession 진행 중 줄과 W27의 "돌아가기". 진행 중 세션을 연다
 * @param onSaveAndStart W27 "저장하고 … 시작". 진행 중 세션을 끝내기 확인으로 열고, 끝난 뒤 [PendingStart]를 시작하게 한다
 * @param onDiscardAndStart W27 "버리고 … 시작". 진행 중 세션을 운동 취소 확인으로 열고, 버린 뒤 [PendingStart]를 시작하게 한다
 */
@Composable
fun WorkoutStartRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onStartRoutine: (Long) -> Unit = {},
    onStartSchedule: (Long) -> Unit = {},
    onStartFree: () -> Unit = {},
    onCreateRoutine: () -> Unit = {},
    onResumeSession: () -> Unit = {},
    onSaveAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    onDiscardAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    viewModel: WorkoutStartViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val now = rememberMinuteClock(uiState.active?.startedAt)
    BackHandler(onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    GTheme {
        WorkoutStartScreen(
            uiState = uiState,
            actions =
                WorkoutStartActions(
                    onBack = onBack,
                    onStartRoutine = onStartRoutine,
                    onStartSchedule = onStartSchedule,
                    onStartFree = onStartFree,
                    onCreateRoutine = onCreateRoutine,
                    onResumeSession = onResumeSession,
                    onSaveAndStart = onSaveAndStart,
                    onDiscardAndStart = onDiscardAndStart,
                    onRetry = viewModel::onRetry,
                ),
            now = now,
            modifier = modifier,
        )
    }
}
