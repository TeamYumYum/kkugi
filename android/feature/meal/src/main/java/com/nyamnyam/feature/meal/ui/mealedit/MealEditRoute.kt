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
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchScreen
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmActions
import com.nyamnyam.feature.meal.ui.mealentry.rememberMealConfirmStateKeeper

/**
 * 식사 수정 화면. :app의 내비게이션 그래프가 [MealEditNavigation.ROUTE]에 등록한다(ADR-05).
 * M3 배치([MealEditScreen])와 같은 화면 안의 M5(음식 검색)를 오간다. 다시 보일 때마다 오늘 식사인지 확인한다.
 * 음식 시트의 `다른 음식 검색`으로 M5에 갔다가 뒤로 돌아오면 같은 시트가 고른 후보와 친 그램째 다시 열린다. M5에서 음식을 고르면 행을 바꾸고 시트 없이 돌아온다.
 *
 * @param onBack 뒤로 가기. 저장 응답을 기다리는 동안은 나가지 않는다
 * @param onSaved 서버가 수정을 받아들인 뒤. 식사 상세로 돌아가며 상세가 다시 읽는다
 * @param onGone 식사가 없거나 이미 지워졌을 때 회원이 `목록으로`를 누르면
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
    val confirmState = rememberMealConfirmStateKeeper()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }
    LaunchedEffect(uiState.saved) { if (uiState.saved) onSaved() }
    GTheme {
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
                currentFoodId = uiState.items.firstOrNull { it.key == replacingKey }?.foodId,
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
            return@GTheme
        }
        val requestBack = { if (viewModel.onBackRequested()) onBack() }
        BackHandler(onBack = requestBack)
        confirmState.Keep {
            MealEditScreen(
                uiState = uiState,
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
                onRetry = viewModel::onRetryLoad,
                onGone = onGone,
                modifier = modifier,
            )
        }
    }
}

/** 수정 화면 전용 검색 ViewModel의 키. 같은 화면 범위에서 수정 ViewModel과 따로 만든다 */
private const val FOOD_SEARCH_KEY = "meal-edit-food-search"
