package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import java.time.Instant

/**
 * 상태를 수집해 [WorkoutSessionScreen]에 넘긴다. 휴식 중에는 1초마다 지금 시각을 갱신해 남은 시간을 다시 계산한다(플랜 결정 18).
 * 화면이 앞에 있는 동안 휴식이 끝나면 권한이 필요 없는 화면 햅틱을 한 번 준다(Q3). 백그라운드 진동·알림은 하지 않는다.
 * 종목 추가 결과는 검색 화면이 이 화면 항목의 SavedStateHandle에 둔 ID를 복귀 때 [consumeSelectedExerciseId]로 한 번 받는다.
 * 운동을 끝내면 [onFinished]를 끝낸 세션 ID로(S15P31E101-102), 취소하면 [onExit]를 한 번 부른다(S15P31E101-99).
 */
@Composable
fun WorkoutSessionRoute(
    onBack: () -> Unit,
    onAddExercise: () -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    onExit: () -> Unit,
    onFinished: (clientId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WorkoutSessionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !imeVisible, onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
    }
    LaunchedEffect(uiState.exited) {
        if (uiState.exited) uiState.finishedClientId?.let(onFinished) ?: onExit()
    }
    var now by remember { mutableStateOf(Instant.now()) }
    val rest = uiState.session?.rest
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(rest) {
        while (rest != null) {
            now = Instant.now()
            if (rest.isOver(now)) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.onRestFinished()
                break
            }
            // 다음 초 경계에서 다시 계산한다
            delay(MILLIS_PER_SECOND - now.toEpochMilli() % MILLIS_PER_SECOND)
        }
    }
    WorkoutSessionScreen(
        uiState = uiState,
        now = now,
        onBack = onBack,
        onStep = viewModel::onStep,
        onInputChanged = viewModel::onInputChanged,
        onEditField = viewModel::onEditField,
        onCompleteSet = viewModel::onCompleteSet,
        onSetSelected = viewModel::onSetSelected,
        onUncomplete = viewModel::onUncomplete,
        onRestExtend = viewModel::onRestExtend,
        onRestSkip = viewModel::onRestSkip,
        onAddSet = viewModel::onAddSet,
        onAddExercise = onAddExercise,
        onRetrySave = viewModel::onRetrySave,
        editActions =
            remember(viewModel) {
                SessionEditActions(
                    onSkipSet = viewModel::onSkipSet,
                    onUnskipSet = viewModel::onUnskipSet,
                    onExerciseSheet = viewModel::onExerciseSheet,
                    onMoveExercise = viewModel::onMoveExercise,
                    onSkipExercise = viewModel::onSkipExercise,
                    onUnskipExercise = viewModel::onUnskipExercise,
                    onFinishRequest = viewModel::onFinishRequest,
                    onEndTimeStep = viewModel::onEndTimeStep,
                    onEndTimeLastSet = viewModel::onEndTimeLastSet,
                    onFinishDismiss = viewModel::onFinishDismiss,
                    onFinishConfirm = viewModel::onFinishConfirm,
                    onDiscardRequest = viewModel::onDiscardRequest,
                    onCancelDialogDismiss = viewModel::onCancelDialogDismiss,
                    onCancelConfirm = viewModel::onCancelConfirm,
                )
            },
        modifier = modifier,
    )
}

private const val MILLIS_PER_SECOND = 1000L
