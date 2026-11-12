package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.nyamnyam.designsystem.g.GTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

/**
 * @param onExerciseSelected 단일 선택 결과(세션·홈·추천 바꾸기)
 * @param onExercisesSelected 복수 선택 결과(루틴 편집). 고른 순서의 ID 목록이다(S15P31E101-645)
 */
@Composable
fun ExerciseSearchRoute(
    onBack: () -> Unit,
    onExerciseSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onExercisesSelected: (List<Long>) -> Unit = {},
    viewModel: ExerciseSearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnSelected by rememberUpdatedState(onExerciseSelected)
    val currentOnSelectedList by rememberUpdatedState(onExercisesSelected)
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !imeVisible, onBack = onBack)
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.uiState
                .map { it.pendingSelectedExerciseId }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { id ->
                    currentOnSelected(id)
                    viewModel.onSelectionConsumed()
                }
        }
    }
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.uiState
                .map { it.pendingSelectedExerciseIds }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { ids ->
                    currentOnSelectedList(ids)
                    viewModel.onSelectedExercisesConsumed()
                }
        }
    }
    GTheme {
        ExerciseSearchScreen(
            uiState = uiState,
            onBack = onBack,
            onKeywordChanged = viewModel::onKeywordChanged,
            onBodyPartSelected = viewModel::onBodyPartSelected,
            onRefresh = viewModel::onRefresh,
            onExerciseSelected = viewModel::onExerciseSelected,
            onExerciseToggled = viewModel::onExerciseToggled,
            onAddSelected = viewModel::onAddSelected,
            onSwapPicked = viewModel::onSwapPicked,
            onSwapConfirmed = viewModel::onSwapConfirmed,
            modifier = modifier,
        )
    }
}
