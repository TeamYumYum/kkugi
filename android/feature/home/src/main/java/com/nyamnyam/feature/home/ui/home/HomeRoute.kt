package com.nyamnyam.feature.home.ui.home

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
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
 * ViewModel 상태를 생명주기에 맞춰 수집해 [GHomeScreen]에 넘기고, 일회성 이벤트(알림 이동, 안내)를 처리한다.
 * 화면이 다시 보일 때(RESUMED) ViewModel에 알려 스트릭을 다시 불러오게 한다(D6).
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 홈 탭 경로에 등록한다(ADR-0028).
 * E05부터 홈에는 촬영 입구가 없다. 식사 촬영은 식사 탭에서 시작한다.
 *
 * @param onOpenDevMenu 상단 스트릭 줄을 길게 눌렀을 때. null이면 길게 누르기를 달지 않는다. :app이 디버그 빌드에서만 넘긴다(D10)
 * @param onLastMeal 마지막 끼니 카드의 "이대로 기록". 보던 장의 음식을 모두 넘긴다
 * @param onOpenWeeklyReport 레일의 "리포트". 최신 리포트의 주 시작일을 넘긴다(S15P31E101-601)
 * @param onOpenNotifications 상단 줄 종 아이콘. :app이 알림함(H4)을 연다(S15P31E101-615)
 * @param onOpenMy 상단 줄 꾸기 그림 단추. :app이 마이를 연다(S15P31E101-654)
 * @param onOpenChat 레일의 "꾸기에게 묻기". :app이 영양 대화를 연다
 */
@Composable
fun HomeRoute(
    onOpenDevMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    onOpenDietStreak: () -> Unit = {},
    onOpenGrowth: () -> Unit = {},
    onLastMeal: (List<HomeLastMealFood>) -> Unit = {},
    onOpenWeeklyReport: (LocalDate) -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenMy: () -> Unit = {},
    onOpenChat: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOpenReport by rememberUpdatedState(onOpenWeeklyReport)
    val currentOpenGrowth by rememberUpdatedState(onOpenGrowth)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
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
                    onOpenDevMenu = onOpenDevMenu,
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
            onOpenDietStreak = onOpenDietStreak,
            onOpenWeeklyReport = { week ->
                viewModel.onWeeklyReportOpened()
                onOpenWeeklyReport(week)
            },
            onOpenNotifications = onOpenNotifications,
            onOpenMy = onOpenMy,
            onOpenChat = onOpenChat,
            onLastMeal = onLastMeal,
            onLastMealRefresh = viewModel::onLastMealRefresh,
            onLastMealPageSelected = viewModel::onLastMealPageSelected,
        )
    }
}
