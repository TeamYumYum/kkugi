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

/** 사진 없이 기록하는 화면의 경로 */
object MealEntryNavigation {
    /** 식단 탭의 "음식 이름으로 찾기". 음식 없이 검색 화면부터 연다 */
    const val SEARCH_ROUTE = "meal-search-entry"
}

/**
 * 추천 음식 기록. 홈의 마지막 끼니 추천에서 들어온다. HTML에 이 화면은 없어 사진 없는 M3 배치를 그대로 쓴다.
 * 음식 행은 음식 시트를, `다른 음식 찾기`와 시트의 `다른 음식 검색`은 같은 화면 안의 M5를 연다. 저장이 끝나면 완료 화면 없이 [onDone]을 부른다.
 */
@Composable
fun PrefilledMealEntryRoute(
    food: MealEntryFood,
    grams: Int,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealEntryViewModel = hiltViewModel(),
    foodSearchViewModel: FoodSearchViewModel = hiltViewModel(key = FOOD_SEARCH_KEY),
) {
    LaunchedEffect(viewModel, food, grams) { viewModel.setInitialFood(food, grams) }
    MealEntryContent("추천받은 음식", viewModel, foodSearchViewModel, onBack, onDone, modifier)
}

/**
 * 검색으로 기록(REQ-MEAL-06, 시안 M24). 식단 탭의 기록 메뉴 "음식 이름으로 찾기"에서 들어온다.
 * 음식 찾기(M5)부터 열고, 담으면 사진 없는 확인 화면으로 간다. 아무것도 담지 않고 검색을 닫으면 떠난다.
 */
@Composable
fun SearchMealEntryRoute(
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealEntryViewModel = hiltViewModel(),
    foodSearchViewModel: FoodSearchViewModel = hiltViewModel(key = FOOD_SEARCH_KEY),
) {
    LaunchedEffect(viewModel) { viewModel.startWithSearch() }
    MealEntryContent("담은 음식", viewModel, foodSearchViewModel, onBack, onDone, modifier)
}

/**
 * 사진 없는 기록의 검색 화면(M5)과 확인 화면(M3 배치).
 * 음식 시트의 `다른 음식 검색`으로 M5에 갔다가 뒤로 돌아오면 같은 시트가 친 그램째 다시 열린다. M5에서 음식을 고르면 행을 바꾸고 시트 없이 돌아온다.
 *
 * @param foodSearchViewModel 이 화면 전용 검색 ViewModel. 같은 목적지에서 기록 ViewModel과 따로 만든다
 */
@Composable
private fun MealEntryContent(
    label: String,
    viewModel: MealEntryViewModel,
    foodSearchViewModel: FoodSearchViewModel,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val confirmState = rememberMealConfirmStateKeeper()
    // 저장했으면 받은 뱃지를 이 화면 위에서 알리고, 다 닫으면(없으면 바로) 떠난다
    uiState.savedMeal?.let { saved -> MealSavedBadges(saved, onFinished = onDone) }
    GTheme {
        if (uiState.isSearching) {
            val searchState by foodSearchViewModel.uiState.collectAsStateWithLifecycle()
            val replacingKey = uiState.replacingKey
            val closeSearch = {
                if (viewModel.leavesOnSearchClose()) {
                    onBack()
                } else {
                    viewModel.onSearchClosed()
                    foodSearchViewModel.onKeywordChanged("")
                }
            }
            BackHandler(onBack = closeSearch)
            FoodSearchScreen(
                title =
                    when {
                        replacingKey != null -> "음식 바꾸기"
                        // 아직 담은 음식이 없으면(검색으로 시작) "다른"을 붙이지 않는다
                        uiState.foods.isEmpty() -> "음식 찾기"
                        else -> "다른 음식 찾기"
                    },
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
                onFoodPicked = { picked ->
                    viewModel.onFoodReplaced(picked)
                    foodSearchViewModel.onKeywordChanged("")
                    confirmState.reset()
                },
                onLoadMore = foodSearchViewModel::onLoadMore,
                onRetry = foodSearchViewModel::onRetry,
                modifier = modifier,
            )
            return@GTheme
        }
        val requestBack = { if (viewModel.onBackRequested()) onBack() }
        BackHandler(onBack = requestBack)
        confirmState.Keep {
            MealConfirmScreen(
                label = label,
                foods = uiState.foods,
                mealType = uiState.mealType,
                timeInput = uiState.timeInput,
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
                        onFoodConfirmed = { key, choice -> choice.grams?.let { viewModel.onGramsChanged(key, it.toString()) } },
                        onFoodRemoved = viewModel::onFoodRemoved,
                        onFoodReplace = viewModel::onReplaceRequested,
                        onFindFood = viewModel::onSearchOpened,
                        onSave = viewModel::save,
                    ),
                modifier = modifier,
            )
        }
    }
}

/** 사진 없는 기록 전용 검색 ViewModel의 키 */
private const val FOOD_SEARCH_KEY = "prefilled-meal-food-search"
