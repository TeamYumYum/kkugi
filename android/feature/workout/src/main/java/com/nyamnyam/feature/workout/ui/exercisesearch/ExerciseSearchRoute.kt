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

@Composable
fun ExerciseSearchRoute(
    onBack: () -> Unit,
    onExerciseSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExerciseSearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnSelected by rememberUpdatedState(onExerciseSelected)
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
    GTheme {
        GExerciseSearchScreen(
            uiState = uiState,
            onBack = onBack,
            onKeywordChanged = viewModel::onKeywordChanged,
            onBodyPartSelected = viewModel::onBodyPartSelected,
            onRefresh = viewModel::onRefresh,
            onExerciseSelected = viewModel::onExerciseSelected,
            modifier = modifier,
        )
    }
}
