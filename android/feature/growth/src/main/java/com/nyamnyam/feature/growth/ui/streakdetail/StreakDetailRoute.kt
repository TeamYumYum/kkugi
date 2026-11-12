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
import java.time.YearMonth

/** 홈과 성장 탭에서 같은 통합 달력을 연다. */
object StreakDetailNavigation {
    const val ROUTE = "growth-streak"
}

@Composable
fun StreakDetailRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StreakDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedMonth by rememberSaveable { mutableStateOf<String?>(null) }
    GTheme {
        GStreakDetailScreen(
            uiState = state,
            onBack = onBack,
            onRefresh = viewModel::onRefresh,
            modifier = modifier,
            selectedMonth = selectedMonth?.let(YearMonth::parse),
            onMonthChange = { selectedMonth = it.toString() },
        )
    }
}
