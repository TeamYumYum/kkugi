package com.nyamnyam.feature.meal.ui.mealedit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmActions
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmPhoto
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmScreen
import com.nyamnyam.feature.meal.ui.rememberDecodedMealPhoto

/** M3 `.lbl` 자리의 라벨. 수정 화면은 이미 기록한 음식을 고친다 */
private const val EDIT_LABEL = "기록한 음식"

/**
 * 식사 수정. HTML에 따로 없어 M3 인식 결과 배치(음식 행은 M4 시트, `다른 음식 찾기`는 M5)를 그대로 쓴다.
 * 사진이 있는 식사면 M3처럼 사진(`.hero` 120)이 보이고, 없으면 사진 영역 없이 그린다. `저장하기`는 바뀐 것이 있을 때만 켜진다.
 * 읽는 중이면 진행 표시만, 읽지 못했거나 없는 식사이거나 지난 식사면 E2 오류 화면 모양을 그린다.
 *
 * @param onRetry 읽기 실패의 `다시 시도`
 * @param onGone 없는 식사의 `목록으로`
 */
@Composable
internal fun MealEditScreen(
    uiState: MealEditUiState,
    actions: MealConfirmActions,
    onRetry: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stateModifier = modifier.fillMaxSize().background(GTheme.colors.background)
    when (uiState.status) {
        MealEditStatus.LOADING ->
            Box(stateModifier) { GLoadingState(Modifier.align(Alignment.Center), message = null) }
        MealEditStatus.LOAD_FAILED ->
            GErrorState(
                onRetry = onRetry,
                modifier = stateModifier,
                message = if (uiState.loadFailedByNetwork) NETWORK_MESSAGE else LOAD_FAILED_MESSAGE,
                secondaryLabel = "돌아가기",
                onSecondary = actions.onBack,
            )
        MealEditStatus.GONE ->
            GErrorState(
                onRetry = onGone,
                modifier = stateModifier,
                message = MealMutationFailure.GONE.message("저장"),
                retryLabel = "목록으로",
            )
        MealEditStatus.LOCKED ->
            GErrorState(
                onRetry = actions.onBack,
                modifier = stateModifier,
                title = "오늘 기록만 고칠 수 있어요",
                message = LOCKED_MESSAGE,
                retryLabel = "돌아가기",
            )
        MealEditStatus.EDITING -> EditingContent(uiState, actions, modifier)
    }
}

@Composable
private fun EditingContent(
    uiState: MealEditUiState,
    actions: MealConfirmActions,
    modifier: Modifier,
) {
    val foods = uiState.foods
    val photo = uiState.photo
    MealConfirmScreen(
        label = EDIT_LABEL,
        foods = foods,
        mealType = uiState.mealType,
        timeInput = uiState.timeInput,
        todayKcal = uiState.todayKcalWithoutMeal,
        targetKcal = uiState.targetKcal,
        isSaving = uiState.isSaving,
        saveError = uiState.saveError,
        actions = actions,
        modifier = modifier,
        photo =
            photo?.let {
                {
                    val bitmap = rememberDecodedMealPhoto(it.bytes)
                    MealConfirmPhoto(bitmap)
                }
            },
        canSave = foods.isNotEmpty() && uiState.isDirty,
    )
}

private const val NETWORK_MESSAGE = "기록은 그대로 있어요.\n인터넷 연결을 확인한 뒤 다시 시도해 주세요."
private const val LOAD_FAILED_MESSAGE = "기록은 그대로 있어요.\n잠시 뒤에 다시 시도해 주세요."
private const val LOCKED_MESSAGE = "지난 기록은 그대로 남아 있어요."
