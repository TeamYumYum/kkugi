package com.nyamnyam.feature.meal.ui.foodsearch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GSelectionCard
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.ui.GMealLoading
import com.nyamnyam.feature.meal.ui.GMealNotice
import com.nyamnyam.feature.meal.ui.gKcal

/** M5. 같은 검색 상태를 만들기·바꾸기·수정 흐름에서 사용한다. */
@Composable
fun GFoodSearchScreen(
    uiState: FoodSearchUiState,
    actions: FoodSearchActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(stringResource(R.string.food_search_title), onBack = actions.onBack)
        GTextField(
            uiState.keyword,
            actions.onKeywordChanged,
            stringResource(R.string.food_search_label),
            Modifier.padding(horizontal = GTheme.spacing.gutter),
            placeholder = stringResource(R.string.food_search_placeholder),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(GTheme.spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            if (uiState.isLoading) item { GMealLoading(stringResource(R.string.food_search_loading)) }
            if (uiState.searchedKeyword == null && uiState.failure == null && !uiState.isLoading) {
                item { GText(stringResource(R.string.food_search_hint), color = GTheme.colors.muted) }
            }
            if (uiState.searchedKeyword != null && !uiState.isLoading) {
                item { GText(stringResource(R.string.food_search_result_count, uiState.totalCount), color = GTheme.colors.muted) }
                if (uiState.foods.isEmpty() && uiState.failure == null) {
                    item { GText(stringResource(R.string.food_search_no_results, uiState.searchedKeyword)) }
                }
            }
            items(uiState.foods, key = { it.id }) { food ->
                GSelectionCard(
                    food.name,
                    stringResource(R.string.food_search_kcal_per_100g, food.kcalPer100g.gKcal()),
                    uiState.isSelected(food),
                    { actions.onFoodToggled(food) },
                    Modifier.heightIn(min = 64.dp),
                )
            }
            uiState.failure?.let { failure ->
                item {
                    GMealNotice(
                        stringResource(
                            if (failure.reason ==
                                FoodSearchFailureReason.NETWORK
                            ) {
                                R.string.food_search_network_failed
                            } else {
                                R.string.food_search_failed
                            },
                        ),
                    )
                    GButton(stringResource(R.string.food_search_retry), actions.onRetry)
                }
            }
            if (uiState.isLoadingMore) {
                item { GMealLoading(stringResource(R.string.food_search_loading_more)) }
            } else if (uiState.hasMore && uiState.failure == null) {
                item {
                    GButton(
                        stringResource(R.string.food_search_load_more),
                        actions.onLoadMore,
                        Modifier.fillMaxWidth(),
                        tone = GButtonTone.Neutral,
                    )
                }
            }
            item {
                GButton(
                    stringResource(R.string.food_search_direct_entry),
                    actions.onDirectEntry,
                    Modifier.fillMaxWidth(),
                    tone = GButtonTone.Outline,
                )
            }
            if (uiState.selectedFoods.isNotEmpty()) {
                item {
                    GText(stringResource(R.string.food_search_selected_count, uiState.selectedFoods.size))
                    GText(uiState.selectedFoods.joinToString(", ") { it.name })
                    GButton(stringResource(R.string.food_search_continue), actions.onContinue, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
