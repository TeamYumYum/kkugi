package com.nyamnyam.feature.meal.ui.mealedit

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 오늘 식사 삭제 확인(와이어프레임 `meal-delete`, REQ-MEAL-09). :app이 식사 상세 위에 띄운다.
 * 서버가 삭제를 받아들인 뒤에만 [onDeleted]를 부른다. 지우는 중에는 닫히지 않는다.
 *
 * @param onDismiss 취소하거나 바깥을 눌렀을 때. 지난 날짜라 지울 수 없을 때의 "확인"도 이것이다
 * @param onDeleted 지웠거나 이미 지워진 기록일 때. 식단 목록으로 돌아가며 목록이 다시 읽는다
 */
@Composable
fun MealDeleteDialog(
    mealId: Long,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealDeleteViewModel = hiltViewModel(key = "meal-delete"),
) {
    LaunchedEffect(mealId) { viewModel.start(mealId) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(uiState.deleted) { if (uiState.deleted) onDeleted() }
    val dismiss = { if (viewModel.onDismissed()) onDismiss() }
    val error = uiState.error
    when (uiState.status) {
        MealDeleteStatus.LOCKED ->
            KkugiAlertDialog(
                title = "지난 날짜의 기록은 지울 수 없어요",
                description = "한국 시간 자정이 지나면 그날의 기록은 고치거나 지울 수 없어요.",
                onDismissRequest = dismiss,
                confirmText = "확인",
                onConfirm = dismiss,
                dismissText = null,
                destructive = false,
                modifier = modifier,
            )
        MealDeleteStatus.GONE ->
            KkugiAlertDialog(
                title = "이미 지운 기록이에요",
                description = "식사 목록으로 돌아가요.",
                onDismissRequest = onDeleted,
                confirmText = "식사 목록으로",
                onConfirm = onDeleted,
                dismissText = null,
                destructive = false,
                modifier = modifier,
            )
        MealDeleteStatus.LOAD_FAILED ->
            KkugiAlertDialog(
                title = "식사 기록을 지울까요?",
                description = uiState.error,
                onDismissRequest = dismiss,
                confirmText = "다시 시도",
                onConfirm = viewModel::onRetryLoad,
                destructive = false,
                modifier = modifier,
            )
        MealDeleteStatus.LOADING, MealDeleteStatus.READY ->
            KkugiAlertDialog(
                title = "${uiState.mealType?.label ?: "식사"} 기록을 지울까요?",
                description = deleteDescription(uiState),
                onDismissRequest = dismiss,
                confirmText =
                    when {
                        uiState.status == MealDeleteStatus.LOADING -> "확인하는 중"
                        uiState.isDeleting -> "지우는 중"
                        else -> "삭제하기"
                    },
                onConfirm = viewModel::delete,
                onDismiss = dismiss,
                modifier = modifier,
                content =
                    if (error == null) {
                        null
                    } else {
                        {
                            Text(
                                error,
                                color = KkugiTheme.colors.fgCritical,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    },
            )
    }
}

private fun deleteDescription(uiState: MealDeleteUiState): String {
    if (uiState.status == MealDeleteStatus.LOADING) return "지울 기록을 확인하고 있어요."
    val foods = uiState.foodNames.joinToString(", ")
    val kcal =
        uiState.totalKcal
            ?.toPlainString()
            ?.let { " ${it}kcal" }
            .orEmpty()
    return "$foods${kcal}가 오늘 칼로리와 하루 합계에서 빠져요. 사진으로 기록한 식사라면 사진은 지운 뒤에도 보관돼요."
}
