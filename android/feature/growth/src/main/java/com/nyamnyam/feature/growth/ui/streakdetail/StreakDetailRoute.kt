package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/** app은 두 경로를 각각 등록하고 식단·운동 자세히에서 해당 경로로 이동한다. */
object StreakDetailNavigation {
    const val DIET_ROUTE = "growth-streak-diet"
    const val WORKOUT_ROUTE = "growth-streak-workout"
}

@Composable
fun StreakDetailRoute(
    initialType: StreakType,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StreakDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf(initialType.name) }
    GTheme {
        GStreakDetailScreen(
            uiState = state,
            selectedType = StreakType.valueOf(selected),
            onSelect = { selected = it.name },
            onBack = onBack,
            onRefresh = viewModel::onRefresh,
            modifier = modifier,
        )
    }
}
