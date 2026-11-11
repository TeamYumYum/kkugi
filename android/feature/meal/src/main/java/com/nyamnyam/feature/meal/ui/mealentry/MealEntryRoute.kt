package com.nyamnyam.feature.meal.ui.mealentry

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchScreen
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel

/**
 * 추천 음식 기록. 홈의 마지막 끼니 추천에서 들어온다. HTML에 이 화면은 없어 사진 없는 M3 배치를 그대로 쓴다.
 * 음식 행은 M4 시트를, `다른 음식 찾기`와 `다른 음식으로`는 같은 화면 안의 M5를 연다. 저장이 끝나면 완료 화면 없이 [onDone]을 부른다.
 */
@Composable
fun PrefilledMealEntryRoute(
    food: MealEntryFood,
    grams: Int,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealEntryViewModel = hiltViewModel(),
) {
    // 이 화면 전용 검색 ViewModel. 같은 목적지에서 기록 ViewModel과 따로 만든다
    val foodSearchViewModel: FoodSearchViewModel = hiltViewModel(key = FOOD_SEARCH_KEY)
    LaunchedEffect(viewModel, food, grams) { viewModel.setInitialFood(food, grams) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 저장했으면 받은 뱃지를 이 화면 위에서 알리고, 다 닫으면(없으면 바로) 떠난다
    uiState.savedMeal?.let { saved -> MealSavedBadges(saved, onFinished = onDone) }
    GTheme {
        if (uiState.isSearching) {
            val searchState by foodSearchViewModel.uiState.collectAsStateWithLifecycle()
            val replacingKey = uiState.replacingKey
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
                onFoodPicked = { picked ->
                    if (replacingKey != null) viewModel.onFoodReplaced(picked) else viewModel.onFoodAdded(picked)
                    foodSearchViewModel.onKeywordChanged("")
                },
                onLoadMore = foodSearchViewModel::onLoadMore,
                onRetry = foodSearchViewModel::onRetry,
                modifier = modifier,
            )
            return@GTheme
        }
        val requestBack = { if (viewModel.onBackRequested()) onBack() }
        BackHandler(onBack = requestBack)
        MealConfirmScreen(
            label = "추천받은 음식",
            foods = uiState.foods,
            mealType = uiState.mealType,
            timeInput = uiState.timeInput,
            todayKcal = uiState.todayKcal,
            targetKcal = uiState.targetKcal,
            isSaving = uiState.isSaving,
            saveError = uiState.saveError,
            actions =
                MealConfirmActions(
                    onBack = requestBack,
                    onMealTimeApplied = { type, time ->
                        viewModel.onMealTypeChanged(type)
                        viewModel.onTimeChanged(time)
                    },
                    isTimeValid = viewModel::isTimeValid,
                    onGramsApplied = { key, value -> viewModel.onGramsChanged(key, value.toString()) },
                    onFoodRemoved = viewModel::onFoodRemoved,
                    onFoodReplace = viewModel::onReplaceRequested,
                    onFindFood = viewModel::onSearchOpened,
                    onSave = viewModel::save,
                ),
            modifier = modifier,
        )
    }
}

/** 추천 음식 기록 전용 검색 ViewModel의 키 */
private const val FOOD_SEARCH_KEY = "prefilled-meal-food-search"
