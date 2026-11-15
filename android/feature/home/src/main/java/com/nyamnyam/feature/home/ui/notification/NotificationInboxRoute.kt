package com.nyamnyam.feature.home.ui.notification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import java.time.Clock
import java.time.LocalDate

/** 알림함 경로. :app의 내비게이션 그래프가 이 이름으로 등록한다(S15P31E101-615) */
object NotificationInboxNavigation {
    const val ROUTE = "notifications"
}

/**
 * 알림함(H4)의 진입점. ViewModel은 Hilt가 만든다(ADR-06). 이동은 :app이 맡는다.
 *
 * @param onOpenWeeklyReport 주간 리포트 알림. 그 주의 리포트를 연다
 * @param onBackToHome 끼니 추천 알림. 홈으로 돌아간다
 * @param onOpenGrowth 새 배지 알림. 성장 탭을 연다
 * @param clock 묶음과 시각 표기의 오늘을 정한다. 테스트가 고정한다
 */
@Composable
fun NotificationInboxRoute(
    onBack: () -> Unit,
    onOpenWeeklyReport: (LocalDate) -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenGrowth: () -> Unit = {},
    viewModel: NotificationInboxViewModel = hiltViewModel(),
    clock: Clock = Clock.systemUTC(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOpenWeeklyReport by rememberUpdatedState(onOpenWeeklyReport)
    val currentBackToHome by rememberUpdatedState(onBackToHome)
    val currentOpenGrowth by rememberUpdatedState(onOpenGrowth)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is NotificationInboxEvent.OpenWeeklyReport -> currentOpenWeeklyReport(event.weekStartDate)
                NotificationInboxEvent.BackToHome -> currentBackToHome()
                NotificationInboxEvent.OpenGrowth -> currentOpenGrowth()
            }
        }
    }

    GTheme {
        NotificationInboxScreen(
            uiState = uiState,
            today = LocalDate.now(clock.withZone(NotificationGrouping.KOREA)),
            onBack = onBack,
            onClick = viewModel::onClick,
            onRetry = viewModel::onRetry,
            onLoadMore = viewModel::onLoadMore,
            modifier = modifier,
        )
    }
}
