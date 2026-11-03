package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.ui.badges.nextAfter

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [GGrowthHomeScreen]에 넘긴다.
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * 뱃지 획득 시트(S15P31E101-301)는 아직 G 화면으로 옮기지 않았다. 그래서 기존 [GrowthHomeScreen]과 같은 조건으로
 * G 화면 밖에서 띄운다. 시트를 G로 옮기는 일은 android/G-UI-MIGRATION.md에 남겨 두었다.
 */
@Composable
fun GrowthHomeRoute(
    modifier: Modifier = Modifier,
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
    viewModel: GrowthHomeViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val openBadges = {
        viewModel.onBadgeCollectionOpened()
        onOpenBadges()
    }
    GTheme {
        GGrowthHomeScreen(
            uiState = uiState,
            onRefresh = viewModel::onRefresh,
            onOpenDietStreak = onOpenDietStreak,
            onOpenWorkoutStreak = onOpenWorkoutStreak,
            onOpenBadges = openBadges,
            onWalkFinished = viewModel::onWalkFinished,
            onCelebrationDismissed = viewModel::onCelebrationDismissed,
            onNewsDismissed = viewModel::onNewsDismissed,
            modifier = modifier,
            onBack = onBack,
        )
    }
    uiState.earnedBadge?.let { badge ->
        key(badge.code) {
            BadgeEarnedSheet(
                badge = badge,
                next =
                    uiState.content
                        ?.badges
                        .orEmpty()
                        .nextAfter(badge),
                onDismiss = viewModel::onEarnedBadgeDismissed,
                onOpenCollection = openBadges,
            )
        }
    }
}
