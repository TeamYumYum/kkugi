package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchScreen
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmActions
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmPhoto
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmScreen
import com.nyamnyam.feature.meal.ui.mealentry.MealSavedBadges
import com.nyamnyam.feature.meal.ui.mealentry.rememberMealConfirmStateKeeper

/**
 * 사진 인식 결과 확인. 인식 실패이고 담은 음식이 없으면 M6, 검색 중이면 M5, 그 밖에는 M3(음식 고치기는 M3 위의 음식 시트)를 그린다.
 * 저장이 끝나면 완료 화면 없이 곧바로 [onSaved]를 부른다.
 * 음식 시트의 `다른 음식 검색`으로 M5에 갔다가 뒤로 돌아오면 같은 시트가 고른 후보와 친 그램째 다시 열린다. M5에서 음식을 고르면 행을 바꾸고 시트 없이 M3로 돌아온다.
 *
 * @param onBack 이 목적지를 떠난다. 검색 중의 뒤로는 검색만 닫는다. 응답을 받지 못한 저장이 있으면 이미 저장됐을 수 있다고 물은 뒤 떠난다
 * @param onRetake M6 `다시 찍기`(앨범이면 `다시 고르기`)
 * @param source 사진을 가져온 곳. M6 다시 가져오기 버튼의 문구를 정한다
 */
@Composable
internal fun GMealPhotoConfirmContent(
    recognition: MealPhotoRecognition,
    preview: Bitmap?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: MealPhotoConfirmViewModel,
    foodSearchViewModel: FoodSearchViewModel,
    modifier: Modifier,
    onRetake: () -> Unit = {},
    source: MealPhotoSource = MealPhotoSource.CAMERA,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val confirmState = rememberMealConfirmStateKeeper()
    if (uiState.recognitionId != recognition.recognitionId) {
        // 처음 한 번만 초안을 만든다. 회전 뒤에는 같은 인식이라 ViewModel이 무시한다
        LaunchedEffect(recognition.recognitionId) { viewModel.start(recognition) }
        return
    }
    // 저장했으면 받은 배지를 이 화면 위에서 알리고, 다 닫으면(없으면 바로) 떠난다
    uiState.savedMeal?.let { saved -> MealSavedBadges(saved, onFinished = onSaved) }

    if (uiState.isSearching) {
        val searchState by foodSearchViewModel.uiState.collectAsStateWithLifecycle()
        val replacingKey = uiState.replacingKey
        // 검색을 닫을 때마다 검색어를 비워 다음에 열 때 빈 입력에서 시작한다
        val closeSearch = {
            viewModel.onSearchClosed()
            foodSearchViewModel.onKeywordChanged("")
        }
        BackHandler(onBack = closeSearch)
        FoodSearchScreen(
            title = if (replacingKey != null) "음식 바꾸기" else "다른 음식 찾기",
            uiState = searchState,
            currentFoodId = uiState.foods.firstOrNull { it.key == replacingKey }?.catalogId,
            onBack = closeSearch,
            onKeywordChanged = foodSearchViewModel::onKeywordChanged,
            replacing = replacingKey != null,
            onFoodAdded = { food, grams ->
                viewModel.onFoodAdded(food, grams)
                foodSearchViewModel.onKeywordChanged("")
                confirmState.reset()
            },
            onFoodPicked = { food ->
                viewModel.onFoodReplaced(food)
                foodSearchViewModel.onKeywordChanged("")
                confirmState.reset()
            },
            onLoadMore = foodSearchViewModel::onLoadMore,
            onRetry = foodSearchViewModel::onRetry,
            modifier = modifier,
        )
        return
    }

    val requestBack = { if (viewModel.onBackRequested()) onBack() }
    BackHandler(onBack = requestBack)
    if (uiState.isLeaveConfirming) {
        // 덮개와 뒤로 가기도 `나가기`와 같다. 회원이 이미 떠나려고 뒤로 가기를 눌렀기 때문이다
        val leave = {
            viewModel.onLeaveDismissed()
            onBack()
        }
        GConfirmDialog(
            title = stringResource(R.string.meal_photo_leave_unconfirmed_title),
            message = stringResource(R.string.meal_photo_leave_unconfirmed_message),
            confirmLabel = stringResource(R.string.meal_photo_leave_unconfirmed_retry),
            onConfirm = viewModel::onLeaveRetried,
            dismissLabel = stringResource(R.string.meal_photo_leave_unconfirmed_leave),
            onDismiss = leave,
        )
    }
    if (!uiState.recognized && uiState.foods.isEmpty()) {
        MealPhotoFailedScreen(
            preview = preview,
            onClose = requestBack,
            onSearch = viewModel::onSearchOpened,
            onRetake = onRetake,
            modifier = modifier,
            source = source,
        )
        return
    }
    // 사진이 없으면 상자를 그릴 수 없으므로 행에도 번호를 달지 않는다
    val detections = if (preview != null) uiState.detections else emptyList()
    confirmState.Keep {
        MealConfirmScreen(
            label = if (uiState.recognized) "사진에서 찾은 음식" else "사진에 붙일 음식",
            foods = uiState.foods,
            mealType = uiState.mealType,
            timeInput = uiState.timeInput,
            isSaving = uiState.isSaving,
            saveError = uiState.saveError?.let { stringResource(it.messageRes()) },
            actions =
                MealConfirmActions(
                    onBack = requestBack,
                    onMealTimeApplied = { type, time ->
                        viewModel.onMealTypeChanged(type)
                        viewModel.onTimeChanged(time)
                    },
                    isTimeValid = viewModel::isTimeValid,
                    onFoodConfirmed = viewModel::onFoodConfirmed,
                    onFoodRemoved = viewModel::onFoodRemoved,
                    onFoodReplace = viewModel::onReplaceRequested,
                    onFindFood = viewModel::onSearchOpened,
                    onSave = viewModel::save,
                ),
            modifier = modifier,
            photo = { boxes, onBoxClick -> MealConfirmPhoto(preview, detections = boxes, onBoxClick = onBoxClick) },
            candidatesOf = uiState::candidatesOf,
            detections = detections,
        )
    }
}

private fun PhotoMealSaveError.messageRes(): Int =
    when (this) {
        PhotoMealSaveError.NETWORK -> R.string.meal_photo_save_network
        PhotoMealSaveError.TIME -> R.string.meal_photo_save_time
        PhotoMealSaveError.ALREADY_SAVED -> R.string.meal_photo_save_already_saved
        PhotoMealSaveError.DELETED -> R.string.meal_photo_save_deleted
        PhotoMealSaveError.NO_ITEMS -> R.string.meal_photo_save_no_items
        PhotoMealSaveError.INVALID -> R.string.meal_photo_save_invalid
        PhotoMealSaveError.NOT_ONBOARDED -> R.string.meal_photo_save_not_onboarded
        PhotoMealSaveError.OTHER -> R.string.meal_photo_save_failed
    }
