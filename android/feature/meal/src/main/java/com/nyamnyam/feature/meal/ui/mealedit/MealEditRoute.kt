package com.nyamnyam.feature.meal.ui.mealedit

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchActions
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchScreen
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.foodsearch.GFoodSearchScreen

/**
 * ViewModel 상태를 수집해 [MealEditScreen]을 그린다. :app의 내비게이션 그래프가 [MealEditNavigation.ROUTE]에 등록한다(ADR-05).
 * "음식 검색해서 담기"는 같은 화면 안에서 [FoodSearchScreen]을 연다. 검색 ViewModel은 이 화면 전용이라 만들기 흐름의 선택과 섞이지 않는다.
 *
 * @param onBack 뒤로 가기. 바뀐 초안이 있으면 그만둘지 물은 뒤에 부른다
 * @param onSaved 서버가 수정을 받아들인 뒤. 식사 상세로 돌아가며 상세가 다시 읽는다
 * @param onGone 식사가 없거나 이미 지워졌을 때 회원이 목록으로 가기를 고르면
 */
@Composable
fun MealEditRoute(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealEditViewModel = hiltViewModel(),
    foodSearchViewModel: FoodSearchViewModel = hiltViewModel(key = FOOD_SEARCH_KEY),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }
    LaunchedEffect(uiState.saved) { if (uiState.saved) onSaved() }

    if (uiState.isSearching) {
        val searchState by foodSearchViewModel.uiState.collectAsStateWithLifecycle()
        val finishSearch = {
            viewModel.onFoodsAdded(searchState.selectedFoods)
            // 다음에 검색을 열 때 이번에 담은 음식이 다시 선택되어 있지 않게 비운다
            searchState.selectedFoods.forEach(foodSearchViewModel::onFoodToggled)
        }
        BackHandler(onBack = viewModel::onSearchClosed)
        GTheme {
            GFoodSearchScreen(
                uiState = searchState,
                actions =
                    FoodSearchActions(
                        onBack = viewModel::onSearchClosed,
                        onKeywordChanged = foodSearchViewModel::onKeywordChanged,
                        onFoodToggled = foodSearchViewModel::onFoodToggled,
                        onLoadMore = foodSearchViewModel::onLoadMore,
                        onRetry = foodSearchViewModel::onRetry,
                        onContinue = finishSearch,
                        onDirectEntry = finishSearch,
                    ),
                modifier = modifier,
            )
        }
        return
    }

    val requestBack = { if (viewModel.onBackRequested()) onBack() }
    BackHandler(onBack = requestBack)
    GTheme {
        GMealEditScreen(
            uiState = uiState,
            actions =
                MealEditActions(
                    onBack = requestBack,
                    onGone = onGone,
                    onRetryLoad = viewModel::onRetryLoad,
                    onGramsChanged = viewModel::onGramsChanged,
                    onFoodRemoved = viewModel::onFoodRemoved,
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
        )
    }
}

/** 수정 화면 전용 검색 ViewModel의 키. 같은 화면 범위에서 수정 ViewModel과 따로 만든다 */
private const val FOOD_SEARCH_KEY = "meal-edit-food-search"
