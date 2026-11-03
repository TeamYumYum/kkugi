package com.nyamnyam.feature.meal.ui.mealentry

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel

@Composable
fun MealEntryRoute(
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModelStoreOwner: ViewModelStoreOwner,
    modifier: Modifier = Modifier,
    viewModel: MealEntryViewModel = hiltViewModel(viewModelStoreOwner),
    foodSearchViewModel: FoodSearchViewModel = hiltViewModel(viewModelStoreOwner),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val savedMeal = uiState.savedMeal
    if (savedMeal != null) {
        BackHandler(onBack = onDone)
        GTheme { GMealSavedScreen(savedMeal = savedMeal, onDone = onDone, modifier = modifier) }
        return
    }
    GTheme {
        GMealEntryScreen(
            uiState = uiState,
            actions =
                MealEntryActions(
                    onBack = onBack,
                    onGramsChanged = viewModel::onGramsChanged,
                    onDirectNameChanged = viewModel::onDirectNameChanged,
                    onDirectFoodAdded = viewModel::onDirectFoodAdded,
                    onFoodRemoved = { key ->
                        val catalogId = uiState.foods.firstOrNull { it.key == key }?.catalogId
                        if (catalogId != null) {
                            foodSearchViewModel.uiState.value.selectedFoods
                                .firstOrNull { it.id == catalogId }
                                ?.let(foodSearchViewModel::onFoodToggled)
                        }
                        viewModel.onFoodRemoved(key)
                    },
                    onMealTypeChanged = viewModel::onMealTypeChanged,
                    onTimeChanged = viewModel::onTimeChanged,
                    onNext = viewModel::save,
                ),
            modifier = modifier,
        )
    }
}
