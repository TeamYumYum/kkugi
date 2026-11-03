package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiSnackbarTone
import com.nyamnyam.designsystem.component.KkugiSnackbarVisuals
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.R
import kotlinx.coroutines.launch

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [MealHomeScreen]에 넘기고, 다시 부르기 실패를 스낵바로 알린다.
 * 화면이 다시 보일 때(RESUMED) ViewModel에 알려 고른 날짜를 다시 불러오게 한다(D5).
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 식사 탭 경로에 등록한다(ADR-05).
 *
 * @param onSearchFoods "기록하기"를 눌렀고 기록할 수 있을 때. :app이 음식 검색으로 보낸다(S15P31E101-236).
 *   오프라인이면 부르지 않고 이유를 스낵바로 알린다(REQ-MEAL-13)
 * @param onOpenMeal 식사 줄을 눌렀을 때. :app이 그 식사의 상세로 보낸다(S15P31E101-255)
 */
@Composable
fun MealHomeRoute(
    onSearchFoods: () -> Unit,
    onOpenMeal: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val networkMessage = stringResource(R.string.meal_home_network_failed)
    val refreshMessage = stringResource(R.string.meal_home_refresh_failed)
    val retryLabel = stringResource(R.string.meal_home_retry)
    val recordOfflineMessage = stringResource(R.string.meal_home_record_offline_reason)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MealHomeEvent.RefreshFailed ->
                    launch {
                        // 다시 보일 때마다 실패해도 안내가 줄지어 쌓이지 않게 떠 있는 안내를 닫고 새로 띄운다
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val message = if (event.reason == MealHomeFailure.NETWORK) networkMessage else refreshMessage
                        val result =
                            snackbarHostState.showSnackbar(
                                KkugiSnackbarVisuals(message = message, actionLabel = retryLabel, tone = KkugiSnackbarTone.Critical),
                            )
                        if (result == SnackbarResult.ActionPerformed) viewModel.onRetry()
                    }
                MealHomeEvent.NavigateToSearch -> onSearchFoods()
                MealHomeEvent.RecordUnavailable ->
                    launch {
                        // 연타해도 안내가 줄지어 쌓이지 않게 떠 있는 안내를 닫고 새로 띄운다
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(KkugiSnackbarVisuals(message = recordOfflineMessage))
                    }
            }
        }
    }

    GTheme {
        GMealHomeScreen(
            uiState = uiState,
            actions =
                MealHomeActions(
                    onDateSelected = viewModel::onDateSelected,
                    onPreviousWeek = viewModel::onPreviousWeek,
                    onNextWeek = viewModel::onNextWeek,
                    onToday = viewModel::onToday,
                    onRetry = viewModel::onRetry,
                    onRecord = viewModel::onRecordClicked,
                    onOpenMeal = onOpenMeal,
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}
