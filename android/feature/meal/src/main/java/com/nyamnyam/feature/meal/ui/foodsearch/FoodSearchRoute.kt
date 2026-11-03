package com.nyamnyam.feature.meal.ui.foodsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryViewModel
import com.nyamnyam.feature.meal.ui.mealentry.toMealEntryFood

/** ViewModel 상태를 생명주기에 맞춰 수집해 [FoodSearchScreen]에 넘긴다. :app의 내비게이션 그래프가 등록한다(ADR-05). */
@Composable
fun FoodSearchRoute(
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onDirectEntry: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FoodSearchViewModel = hiltViewModel(),
    mealEntryViewModel: MealEntryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GTheme {
        GFoodSearchScreen(
            uiState = uiState,
            actions =
                FoodSearchActions(
                    onBack = onBack,
                    onKeywordChanged = viewModel::onKeywordChanged,
                    onFoodToggled = viewModel::onFoodToggled,
                    onLoadMore = viewModel::onLoadMore,
                    onRetry = viewModel::onRetry,
                    onContinue = {
                        mealEntryViewModel.setCatalogFoods(uiState.selectedFoods.map { it.toMealEntryFood() })
                        onContinue()
                    },
                    onDirectEntry = {
                        mealEntryViewModel.setCatalogFoods(uiState.selectedFoods.map { it.toMealEntryFood() })
                        onDirectEntry()
                    },
                ),
            modifier = modifier,
        )
    }
}
