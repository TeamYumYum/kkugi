package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/** app이 이 경로를 등록하고, 성장 탭 뱃지 줄에서 여기로 이동한다(플랜 S15P31E101-260 설계 결정 8). */
object BadgeCollectionNavigation {
    const val ROUTE = "growth-badges"
}

@Composable
fun BadgeCollectionRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BadgeCollectionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GTheme {
        GBadgeCollectionScreen(
            uiState = uiState,
            onBack = onBack,
            onRefresh = viewModel::onRefresh,
            modifier = modifier,
        )
    }
}
