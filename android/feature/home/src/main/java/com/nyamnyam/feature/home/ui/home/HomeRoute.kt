package com.nyamnyam.feature.home.ui.home

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiSnackbarVisuals
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.ui.notification.NotificationInboxEvent
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [GHomeScreen]에 넘기고, 일회성 이벤트(촬영 이동, 안내)를 처리한다.
 * 화면이 다시 보일 때(RESUMED) ViewModel에 알려 스트릭을 다시 불러오게 한다(D6).
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 홈 탭 경로에 등록한다(ADR-0028).
 *
 * @param onCapture 촬영 버튼을 눌렀고 기록할 수 있을 때. :app이 식사 사진 화면을 연다(D8, S15P31E101-209)
 * @param onOpenDevMenu 상단 "N일 연속" 줄을 길게 눌렀을 때. null이면 길게 누르기를 달지 않는다. :app이 디버그 빌드에서만 넘긴다(D10)
 * @param onOpenWeeklyReport 요약 시트의 "지난주 리포트". 최신 리포트의 주 시작일을 넘긴다(S15P31E101-601)
 * @param onOpenNotifications 상단 줄 종 아이콘. :app이 알림함(H4)을 연다(S15P31E101-615)
 * @param onOpenMy 상단 줄 꾸기 그림 단추. :app이 마이를 연다(S15P31E101-654)
 */
@Composable
fun HomeRoute(
    onCapture: () -> Unit,
    onOpenDevMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
    onOpenGrowth: () -> Unit = {},
    onLastMeal: (HomeLastMealFood) -> Unit = {},
    onOpenTargetCalorie: (() -> Unit)? = null,
    onOpenWeeklyReport: (LocalDate) -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenMy: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onCaptureActionChanged: ((() -> Unit)?, Boolean) -> Unit = { _, _ -> },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOpenReport by rememberUpdatedState(onOpenWeeklyReport)
    val currentOpenGrowth by rememberUpdatedState(onOpenGrowth)
    val currentOnCapture by rememberUpdatedState(onCapture)
    val currentCaptureActionChanged by rememberUpdatedState(onCaptureActionChanged)

    // The shell's central action uses the same offline guard and snackbar as the screen.
    DisposableEffect(viewModel, uiState.isCaptureUnavailable) {
        currentCaptureActionChanged(viewModel::onCaptureClicked, !uiState.isCaptureUnavailable)
        onDispose { currentCaptureActionChanged(null, true) }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                HomeEvent.NavigateToCapture -> currentOnCapture()
                is HomeEvent.OpenNotification ->
                    when (val destination = event.destination) {
                        is NotificationInboxEvent.OpenWeeklyReport -> currentOpenReport(destination.weekStartDate)
                        NotificationInboxEvent.OpenGrowth -> currentOpenGrowth()
                        NotificationInboxEvent.BackToHome -> Unit
                    }
                is HomeEvent.ShowMessage ->
                    launch {
                        // 연타해도 안내가 줄지어 쌓이지 않게 떠 있는 안내를 닫고 새로 띄운다
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(KkugiSnackbarVisuals(message = event.message))
                    }
            }
        }
    }

    GTheme {
        GHomeScreen(
            uiState = uiState,
            actions =
                HomeActions(
                    onRefresh = viewModel::onRefresh,
                    onRetry = viewModel::onRetry,
                    onCapture = viewModel::onCaptureClicked,
                    onOpenDevMenu = onOpenDevMenu,
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
            onOpenDietStreak = onOpenDietStreak,
            onOpenWorkoutStreak = onOpenWorkoutStreak,
            onOpenGrowth = onOpenGrowth,
            onLastMeal = onLastMeal,
            onOpenTargetCalorie = onOpenTargetCalorie,
            onOpenWeeklyReport = onOpenWeeklyReport,
            onOpenNotifications = onOpenNotifications,
            onOpenMy = onOpenMy,
            onOpenChat = onOpenChat,
            onNotificationClick = viewModel::onNotificationClicked,
        )
    }
}
