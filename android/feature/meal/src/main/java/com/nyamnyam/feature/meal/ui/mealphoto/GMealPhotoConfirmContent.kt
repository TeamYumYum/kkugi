package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchActions
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.foodsearch.GFoodSearchScreen
import com.nyamnyam.feature.meal.ui.mealentry.GMealSavedScreen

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
    uiState.savedMeal?.let { saved ->
        BackHandler(onBack = onSaved)
        GMealSavedScreen(savedMeal = saved, onDone = onSaved, modifier = modifier)
        return
    }
    if (uiState.isSearching) {
        val searchState by foodSearchViewModel.uiState.collectAsStateWithLifecycle()
        val replacing = uiState.replacingKey != null
        // 검색을 닫을 때마다 고른 음식을 비운다. 남은 선택이 다음 검색(특히 바꾸기)에서 순번 없는 음식으로 더해지지 않게 한다
        val clearSelection = { searchState.selectedFoods.forEach(foodSearchViewModel::onFoodToggled) }
        val closeSearch = {
            clearSelection()
            viewModel.onSearchClosed()
        }
        val finishAdding = {
            viewModel.onFoodsAdded(searchState.selectedFoods)
            clearSelection()
        }
        BackHandler(onBack = closeSearch)
        GFoodSearchScreen(
            // 바꾸기는 음식 하나를 누르면 바로 끝나므로 담기 표시와 "계속" 버튼을 보이지 않는다
            uiState = if (replacing) searchState.copy(selectedFoods = emptyList()) else searchState,
            actions =
                FoodSearchActions(
                    onBack = closeSearch,
                    onKeywordChanged = foodSearchViewModel::onKeywordChanged,
                    onFoodToggled = if (replacing) viewModel::onFoodReplaced else foodSearchViewModel::onFoodToggled,
                    onLoadMore = foodSearchViewModel::onLoadMore,
                    onRetry = foodSearchViewModel::onRetry,
                    onContinue = if (replacing) closeSearch else finishAdding,
                    onDirectEntry = if (replacing) closeSearch else finishAdding,
                ),
            modifier = modifier,
        )
        return
    }
    val requestBack = { if (viewModel.onBackRequested()) onBack() }
    BackHandler(onBack = requestBack)
    GMealPhotoConfirmScreen(
        uiState = uiState,
        preview = preview,
        actions =
            MealPhotoConfirmActions(
                onBack = requestBack,
                onGramsChanged = viewModel::onGramsChanged,
                onFoodRemoved = viewModel::onFoodRemoved,
                onFoodReplace = viewModel::onReplaceRequested,
                onSearchFoods = viewModel::onSearchOpened,
                onDirectNameChanged = viewModel::onDirectNameChanged,
                onDirectFoodAdded = viewModel::onDirectFoodAdded,
                onMealTypeChanged = viewModel::onMealTypeChanged,
                onTimeChanged = viewModel::onTimeChanged,
                onSave = viewModel::save,
                onDiscardConfirmed = {
                    viewModel.onDiscardDismissed()
                    onBack()
                },
                onDiscardDismissed = viewModel::onDiscardDismissed,
            ),
        modifier = modifier,
        onRetake = onRetake,
    )
}
