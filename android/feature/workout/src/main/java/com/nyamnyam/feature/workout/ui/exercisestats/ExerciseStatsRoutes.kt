package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/** 상태를 수집해 [ExercisePickScreen](W53)에 넘긴다. 줄을 누르면 [onOpenExercise]에 운동 ID를 준다 */
@Composable
fun ExercisePickRoute(
    onBack: () -> Unit,
    onOpenExercise: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExercisePickViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GTheme {
        ExercisePickScreen(
            uiState = uiState,
            modifier = modifier,
            onBack = onBack,
            onQueryChange = viewModel::onQueryChange,
            onRetry = viewModel::onRetry,
            onOpenExercise = onOpenExercise,
        )
    }
}

/**
 * 상태를 수집해 [ExerciseStatsScreen](W54-W57)에 넘긴다. 경로 인자는 [ExerciseStatsNavigation.ARG_EXERCISE_ID]다.
 *
 * @param onOpenRecord 날짜별 줄과 현재 PR 줄. 기록 상세(W9′)를 연다. 값은 세션 ID와 서버 ID다.
 * 현재 PR만 알고 세션 ID를 모르면 세션 ID 자리에 서버 ID로 만든 표시를 넣고, 상세는 서버에서 읽는다
 */
@Composable
fun ExerciseStatsRoute(
    onBack: () -> Unit,
    onOpenRecord: (String, Long?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExerciseStatsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GTheme {
        ExerciseStatsScreen(
            uiState = uiState,
            modifier = modifier,
            onBack = onBack,
            onRetry = viewModel::onRetry,
            onTab = viewModel::onTab,
            onMetric = viewModel::onMetric,
            onSelectDay = viewModel::onSelectDay,
            onRetryPrs = viewModel::onRetryPrs,
            onOpenDay = onOpenRecord,
            onOpenPr = { sessionId -> onOpenRecord(viewModel.clientIdOf(sessionId) ?: "$SERVER_ONLY_PREFIX$sessionId", sessionId) },
        )
    }
}

/** 세션 ID를 모르는 서버 기록. 폰 사본을 찾지 못해 서버 상세를 읽게 된다 */
private const val SERVER_ONLY_PREFIX = "server-"
