package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [GrowthHomeScreen]에 넘긴다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 */
@Composable
fun GrowthHomeRoute(
    modifier: Modifier = Modifier,
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
    viewModel: GrowthHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GrowthHomeScreen(
        uiState = uiState,
        onRefresh = viewModel::onRefresh,
        onOpenDietStreak = onOpenDietStreak,
        onOpenWorkoutStreak = onOpenWorkoutStreak,
        onOpenBadges = {
            viewModel.onBadgeCollectionOpened()
            onOpenBadges()
        },
        onWalkFinished = viewModel::onWalkFinished,
        onCelebrationDismissed = viewModel::onCelebrationDismissed,
        onNewsDismissed = viewModel::onNewsDismissed,
        onEarnedBadgeDismissed = viewModel::onEarnedBadgeDismissed,
        modifier = modifier,
    )
}
