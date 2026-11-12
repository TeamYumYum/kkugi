package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * 상태를 수집해 [WorkoutFinishScreen]에 넘긴다. "확인"과 시스템 뒤로가기는 모두 [onDone]이다.
 * 진행 화면은 이미 백스택에서 빠졌으므로 :app이 운동 홈까지 꺼낸다(플랜 결정 7).
 *
 * @param onOpenRecord "기록 보기". 값은 이번 세션 ID다. null이면 단추를 그리지 않는다
 * @param onOpenRoutine 반영 결과 시트의 "루틴 보기". 값은 루틴 ID다
 */
@Composable
fun WorkoutFinishRoute(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenRecord: ((String) -> Unit)? = null,
    onOpenRoutine: ((Long) -> Unit)? = null,
    viewModel: WorkoutFinishViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onDone)
    // 스트릭 재조회는 화면이 보이는 동안만 돈다(S15P31E101-358 리뷰 F4)
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }
    GTheme {
        WorkoutFinishScreen(
            uiState = uiState,
            onDone = onDone,
            modifier = modifier,
            onApplyToRoutine = viewModel::onApplyToRoutine,
            onApplyConfirmed = viewModel::onApplyConfirmed,
            onApplyDismissed = viewModel::onApplyDismissed,
            onOpenRecord = onOpenRecord,
            onAppliedSheetDismissed = viewModel::onAppliedSheetDismissed,
            onOpenRoutine = onOpenRoutine,
        )
    }
}
