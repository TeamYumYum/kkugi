package com.nyamnyam.feature.meal.ui.foodsearch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiCheckboxMark
import com.nyamnyam.designsystem.component.KkugiListHeader
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.model.Food
import java.math.BigDecimal
import java.math.RoundingMode

/** [FoodSearchScreen]의 콜백 묶음 */
data class FoodSearchActions(
    val onBack: () -> Unit = {},
    val onKeywordChanged: (String) -> Unit = {},
    val onFoodToggled: (Food) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onContinue: () -> Unit = {},
    val onDirectEntry: () -> Unit = {},
)

/**
 * 음식 검색·선택 화면(와이어프레임 `meal-search`). 상태와 콜백만 받는 무상태 화면이다(규칙 screen-no-viewmodel-param).
 * 줄을 누르면 담기와 빼기가 바뀌고, 담은 음식은 아래에 개수와 이름으로 보인다. 양 입력과 저장은 다음 단계가 맡는다.
 */
@Composable
fun FoodSearchScreen(
    uiState: FoodSearchUiState,
    actions: FoodSearchActions,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KkugiAppBar(title = stringResource(R.string.food_search_title), onBack = actions.onBack)
        KkugiTextField(
            value = uiState.keyword,
            onValueChange = actions.onKeywordChanged,
            label = stringResource(R.string.food_search_label),
            placeholder = stringResource(R.string.food_search_placeholder),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter),
        )
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val failure = uiState.failure
            when {
                failure != null && failure.page == 0 -> item { FailureNotice(failure, actions.onRetry) }
                uiState.isLoading -> item { LoadingNotice() }
                uiState.searchedKeyword == null -> item { Guide(stringResource(R.string.food_search_hint)) }
                uiState.foods.isEmpty() -> item { Guide(stringResource(R.string.food_search_no_results, uiState.searchedKeyword)) }
                else -> results(uiState, actions)
            }
            item {
                KkugiButton(
                    text = stringResource(R.string.food_search_direct_entry),
                    onClick = actions.onDirectEntry,
                    variant = KkugiButtonVariant.NeutralWeak,
                    modifier = Modifier.fillMaxWidth().padding(spacing.globalGutter),
                )
            }
        }
        if (uiState.selectedFoods.isNotEmpty()) {
            KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.food_search_selected_count, uiState.selectedFoods.size),
                        style = KkugiTheme.typography.t5,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = uiState.selectedFoods.joinToString(", ") { it.name },
                        style = KkugiTheme.typography.t4,
                        color = KkugiTheme.colors.fgNeutralMuted,
                    )
                }
                KkugiButton(
                    text = stringResource(R.string.food_search_continue),
                    onClick = actions.onContinue,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun LazyListScope.results(
    uiState: FoodSearchUiState,
    actions: FoodSearchActions,
) {
    item { KkugiListHeader(text = stringResource(R.string.food_search_result_count, uiState.totalCount)) }
    items(uiState.foods, key = { it.id }) { food ->
        val selected = uiState.isSelected(food)
        KkugiListItem(
            title = food.name,
            detail = stringResource(R.string.food_search_kcal_per_100g, food.kcalPer100g.toKcalText()),
            checked = selected,
            role = Role.Checkbox,
            onClick = { actions.onFoodToggled(food) },
            suffix = { KkugiCheckboxMark(checked = selected) },
        )
    }
    item {
        val failure = uiState.failure
        when {
            uiState.isLoadingMore -> Guide(stringResource(R.string.food_search_loading_more))
            failure != null -> FailureNotice(failure, actions.onRetry)
            uiState.hasMore ->
                KkugiButton(
                    text = stringResource(R.string.food_search_load_more),
                    onClick = actions.onLoadMore,
                    variant = KkugiButtonVariant.NeutralWeak,
                    modifier = Modifier.fillMaxWidth().padding(KkugiTheme.spacing.globalGutter),
                )
        }
    }
}

@Composable
private fun FailureNotice(
    failure: FoodSearchFailure,
    onRetry: () -> Unit,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.padding(spacing.globalGutter),
        verticalArrangement = Arrangement.spacedBy(spacing.x3),
    ) {
        KkugiCallout(
            text =
                stringResource(
                    when (failure.reason) {
                        FoodSearchFailureReason.NETWORK -> R.string.food_search_network_failed
                        FoodSearchFailureReason.OTHER -> R.string.food_search_failed
                    },
                ),
            tone = KkugiCalloutTone.Warning,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        KkugiButton(
            text = stringResource(R.string.food_search_retry),
            onClick = onRetry,
            variant = KkugiButtonVariant.NeutralWeak,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun LoadingNotice() {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.padding(spacing.globalGutter),
        verticalArrangement = Arrangement.spacedBy(spacing.x3),
    ) {
        Text(text = stringResource(R.string.food_search_loading), style = KkugiTheme.typography.t5)
        repeat(3) { KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(spacing.x12)) }
    }
}

@Composable
private fun Guide(text: String) {
    Text(
        text = text,
        style = KkugiTheme.typography.t5,
        color = KkugiTheme.colors.fgNeutralMuted,
        modifier = Modifier.padding(KkugiTheme.spacing.globalGutter).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** 칼로리는 정수로 반올림해 보인다(0.5는 올린다, Q-MEAL-19) */
private fun BigDecimal.toKcalText(): String = setScale(0, RoundingMode.HALF_UP).toPlainString()

@Preview(showBackground = true)
@Composable
private fun FoodSearchResultsPreview() {
    val foods =
        listOf(
            Food(1, "김밥", BigDecimal("140.0"), BigDecimal("19.98"), BigDecimal("4.84"), BigDecimal("4.55")),
            Food(2, "김치찌개", BigDecimal("45.5"), BigDecimal("3.1"), BigDecimal("3.4"), BigDecimal("2.2")),
        )
    KkugiTheme {
        FoodSearchScreen(
            uiState =
                FoodSearchUiState(
                    keyword = "김",
                    searchedKeyword = "김",
                    foods = foods,
                    totalCount = 24,
                    selectedFoods = foods.take(1),
                ),
            actions = FoodSearchActions(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FoodSearchNetworkFailurePreview() {
    KkugiTheme {
        FoodSearchScreen(
            uiState = FoodSearchUiState(keyword = "김", failure = FoodSearchFailure(FoodSearchFailureReason.NETWORK, page = 0)),
            actions = FoodSearchActions(),
        )
    }
}
