package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchScreen
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmActions
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmPhoto
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmScreen
import com.nyamnyam.feature.meal.ui.mealentry.MealSavedBadges

/**
 * 사진 인식 결과 확인. 인식 실패이고 담은 음식이 없으면 M6, 검색 중이면 M5, 그 밖에는 M3(양 고치기는 M3 위의 M4 시트)를 그린다.
 * 저장이 끝나면 완료 화면 없이 곧바로 [onSaved]를 부른다.
 *
 * @param onBack 이 목적지를 떠난다. 묻지 않고 바로 떠나며, 검색 중의 뒤로는 검색만 닫는다
 * @param onRetake M6 `다시 찍기`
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
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    if (uiState.recognitionId != recognition.recognitionId) {
        // 처음 한 번만 초안을 만든다. 회전 뒤에는 같은 인식이라 ViewModel이 무시한다
        LaunchedEffect(recognition.recognitionId) { viewModel.start(recognition) }
        return
    }
    // 저장했으면 받은 뱃지를 이 화면 위에서 알리고, 다 닫으면(없으면 바로) 떠난다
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
            },
            onFoodPicked = { food ->
                viewModel.onFoodReplaced(food)
                foodSearchViewModel.onKeywordChanged("")
            },
            onLoadMore = foodSearchViewModel::onLoadMore,
            onRetry = foodSearchViewModel::onRetry,
            modifier = modifier,
        )
        return
    }

    BackHandler { if (viewModel.onBackRequested()) onBack() }
    if (!uiState.recognized && uiState.foods.isEmpty()) {
        MealPhotoFailedScreen(
            preview = preview,
            onClose = onBack,
            onSearch = viewModel::onSearchOpened,
            onRetake = onRetake,
            modifier = modifier,
        )
        return
    }
    MealConfirmScreen(
        label = if (uiState.recognized) "사진에서 찾은 음식" else "사진에 붙일 음식",
        foods = uiState.foods,
        mealType = uiState.mealType,
        timeInput = uiState.timeInput,
        todayKcal = uiState.todayKcal,
        targetKcal = uiState.targetKcal,
        isSaving = uiState.isSaving,
        saveError = uiState.saveError?.let { stringResource(it.messageRes()) },
        actions =
            MealConfirmActions(
                onBack = { if (viewModel.onBackRequested()) onBack() },
                onMealTimeApplied = { type, time ->
                    viewModel.onMealTypeChanged(type)
                    viewModel.onTimeChanged(time)
                },
                isTimeValid = viewModel::isTimeValid,
                onGramsApplied = { key, grams -> viewModel.onGramsChanged(key, grams.toString()) },
                onFoodRemoved = viewModel::onFoodRemoved,
                onFoodReplace = viewModel::onReplaceRequested,
                onFindFood = viewModel::onSearchOpened,
                onSave = viewModel::save,
            ),
        modifier = modifier,
        photo = { MealConfirmPhoto(preview) },
    )
    // M4 `다른 음식으로`가 대안 후보가 있는 행에서 눌리면 후보 시트를 연다(S15P31E101-660)
    uiState.choosingFood?.let { food ->
        uiState.regionOf(food)?.let { region ->
            MealCandidateSheet(
                region = region,
                // 검색으로 바꾼 행은 순번을 지키지만 그 후보의 음식이 아니므로 선택 표시를 하지 않는다
                selectedRank = region.candidates.firstOrNull { it.rank == food.candidateRank && it.name == food.name }?.rank,
                onChoose = viewModel::onCandidateChosen,
                onSearch = viewModel::onSearchFromCandidates,
                onDismiss = viewModel::onCandidatesClosed,
            )
        }
    }
}

private fun PhotoMealSaveError.messageRes(): Int =
    when (this) {
        PhotoMealSaveError.NETWORK -> R.string.meal_photo_save_network
        PhotoMealSaveError.TIME -> R.string.meal_photo_save_time
        PhotoMealSaveError.ALREADY_SAVED -> R.string.meal_photo_save_already_saved
        PhotoMealSaveError.NO_ITEMS -> R.string.meal_photo_save_no_items
        PhotoMealSaveError.INVALID -> R.string.meal_photo_save_invalid
        PhotoMealSaveError.NOT_ONBOARDED -> R.string.meal_photo_save_not_onboarded
        PhotoMealSaveError.OTHER -> R.string.meal_photo_save_failed
    }
