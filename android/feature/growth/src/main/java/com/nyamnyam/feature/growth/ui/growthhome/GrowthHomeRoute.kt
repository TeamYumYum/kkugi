package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
 * 배지 획득 시트(S15P31E101-301)도 G 부품으로 옮겼다(S15P31E101-463). 그래서 시트를 [GTheme] 안에서 띄운다.
 * 띄우는 조건은 S15P31E101-301이 정한 그대로다.
 */
@Composable
fun GrowthHomeRoute(
    modifier: Modifier = Modifier,
    onOpenStreak: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
    viewModel: GrowthHomeViewModel = hiltViewModel(),
    // 탭 루트로 열리면 null이다. 기본값을 {}로 되돌리면 성장 탭에 뒤로가기가 생긴다(S15P31E101-654 리뷰 F2)
    onBack: (() -> Unit)? = null,
    // 성장 홈 위쪽 카드 자리. 받은 Modifier(좌우 여백)를 카드에 그대로 쓴다. 그릴 것이 없으면 아무것도 내지 않는다(S15P31E101-461 D2, 리뷰 W2)
    topCard: @Composable (Modifier) -> Unit = {},
    // 배지 알림을 눌러 들어왔는지. true이면 주간 운동 축하를 미룬다(S15P31E101-704). 들어올 때 한 번만 읽는다
    fromBadgeNotice: Boolean = false,
    onBadgeNoticeHandled: () -> Unit = {},
) {
    LaunchedEffect(Unit) {
        if (fromBadgeNotice) viewModel.onEnteredFromBadgeNotice()
        onBadgeNoticeHandled()
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val openBadges = {
        viewModel.onBadgeCollectionOpened()
        onOpenBadges()
    }
    GTheme {
        GGrowthHomeScreen(
            uiState = uiState,
            onRefresh = viewModel::onRefresh,
            onOpenStreak = onOpenStreak,
            onOpenBadges = openBadges,
            onWalkFinished = viewModel::onWalkFinished,
            onCelebrationDismissed = viewModel::onCelebrationDismissed,
            onNewsDismissed = viewModel::onNewsDismissed,
            modifier = modifier,
            onBack = onBack,
            topCard = topCard,
        )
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
}
