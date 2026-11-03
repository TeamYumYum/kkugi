package com.nyamnyam.feature.meal.ui.mealdetail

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
 * ViewModel 상태를 생명주기에 맞춰 수집해 [MealDetailScreen]에 넘기고, 다시 부르기 실패를 스낵바로 알린다.
 * 화면이 다시 보일 때(RESUMED) ViewModel에 알려 상세를 다시 불러오게 한다(D6).
 * ViewModel은 Hilt가 [mealId]를 보조 주입해 만든다(ADR-06). :app의 내비게이션 그래프가 [MealDetailNavigation.ROUTE]에 등록한다(ADR-05).
 *
 * @param onBack 뒤로 가기와 없어진 기록의 "목록으로"
 * @param onEdit "수정하기". null이면 버튼을 그리지 않는다. 수정 화면(S15P31E101-256)이 연결한다
 * @param onDelete "삭제". null이면 버튼을 그리지 않는다. 삭제 확인(S15P31E101-256)이 연결한다
 */
@Composable
fun MealDetailRoute(
    mealId: Long,
    onBack: () -> Unit,
    onEdit: ((Long) -> Unit)? = null,
    onDelete: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: MealDetailViewModel =
        hiltViewModel<MealDetailViewModel, MealDetailViewModel.Factory>(
            key = "meal-detail-$mealId",
            creationCallback = { factory -> factory.create(mealId) },
        ),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val networkMessage = stringResource(R.string.meal_detail_network_failed)
    val refreshMessage = stringResource(R.string.meal_detail_refresh_failed)
    val retryLabel = stringResource(R.string.meal_detail_retry)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MealDetailEvent.RefreshFailed ->
                    launch {
                        // 다시 보일 때마다 실패해도 안내가 줄지어 쌓이지 않게 떠 있는 안내를 닫고 새로 띄운다
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val message = if (event.reason == MealDetailFailure.NETWORK) networkMessage else refreshMessage
                        val result =
                            snackbarHostState.showSnackbar(
                                KkugiSnackbarVisuals(message = message, actionLabel = retryLabel, tone = KkugiSnackbarTone.Critical),
                            )
                        if (result == SnackbarResult.ActionPerformed) viewModel.onRetry()
                    }
            }
        }
    }

    GTheme {
        GMealDetailScreen(
            uiState = uiState,
            actions =
                MealDetailActions(
                    onBack = onBack,
                    onRetry = viewModel::onRetry,
                    onRetryPhoto = viewModel::onRetryPhoto,
                    onEdit = onEdit?.let { edit -> { edit(mealId) } },
                    onDelete = onDelete?.let { delete -> { delete(mealId) } },
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}
