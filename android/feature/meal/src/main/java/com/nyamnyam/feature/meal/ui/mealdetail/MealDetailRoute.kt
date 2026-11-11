package com.nyamnyam.feature.meal.ui.mealdetail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [MealDetailScreen](HTML M8)에 넘긴다.
 * 화면이 다시 보일 때(RESUMED) ViewModel에 알려 상세를 다시 불러오게 한다(D6).
 * ViewModel은 Hilt가 [mealId]를 보조 주입해 만든다(ADR-06). :app의 내비게이션 그래프가 [MealDetailNavigation.ROUTE]에 등록한다(ADR-05).
 *
 * @param onBack 뒤로 가기와 없어진 기록의 "목록으로"
 * @param onEdit "고치기". null이면 버튼을 끈다. 수정 화면(S15P31E101-256)이 연결한다
 * @param onDelete 휴지통. null이면 그리지 않는다. 삭제 확인(S15P31E101-256)이 연결한다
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

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }

    GTheme {
        MealDetailScreen(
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
        )
    }
}
