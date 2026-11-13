package com.nyamnyam.feature.meal.ui.foodsearch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonSize
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GListCard
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.ui.mealentry.MealPortionSheet
import com.nyamnyam.feature.meal.ui.mealentry.addedFood
import com.nyamnyam.feature.meal.ui.mealentry.formatKcal

/** `.bd`의 위 여백 6 */
private val BodyTopPadding = 6.dp

/** 지금 음식 표시 `check` 18 */
private val CheckSize = 18.dp

/** 계약에 1인분 중량이 없어 결과의 아래 줄과 kcal은 100g 기준이다 */
private const val RESULT_AMOUNT = "100g"

/**
 * M5 다른 음식 찾기. 상단 바와 제목, 검색 입력, `검색 결과 N개`, 결과 카드, `결과 더 보기`.
 * 담기는 그램 시트에서 확정하고, 바꾸기는 바로 고른다. [currentFoodId]와 같은 음식에는 `check`를 붙인다.
 * 사용: `FoodSearchScreen(title = "음식 바꾸기"(바꾸기) 또는 "다른 음식 찾기"(담기), uiState, currentFoodId, onBack, onKeywordChanged,
 * onFoodPicked, onLoadMore, onRetry, onFoodAdded)`. 상태는 [FoodSearchViewModel]이 만든다.
 */
@Composable
internal fun FoodSearchScreen(
    title: String,
    uiState: FoodSearchUiState,
    onBack: () -> Unit,
    onKeywordChanged: (String) -> Unit,
    onFoodPicked: (Food) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onFoodAdded: (Food, Int) -> Unit,
    modifier: Modifier = Modifier,
    currentFoodId: Long? = null,
    replacing: Boolean = false,
) {
    var pendingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val pending = uiState.foods.firstOrNull { it.id == pendingId }
    if (pending != null) {
        MealPortionSheet(
            food = addedFood("search:${pending.id}", pending),
            onReplace = {},
            onDelete = {},
            onApply = { grams -> onFoodAdded(pending, grams) },
            onDismiss = { pendingId = null },
            adding = true,
        )
    }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val pick: (Food) -> Unit = { food ->
        focusManager.clearFocus()
        keyboard?.hide()
        if (replacing) onFoodPicked(food) else pendingId = food.id
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .verticalScroll(rememberScrollState())
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = BodyTopPadding, bottom = GTheme.spacing.large),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar(title = title, onBack = onBack)
        GTextField(
            value = uiState.keyword,
            onValueChange = onKeywordChanged,
            label = "음식 이름",
            modifier = Modifier.focusRequester(focus),
            labelVisible = false,
            leadingIcon = "search",
            onClear = { onKeywordChanged("") },
        )
        if (uiState.keyword.isBlank()) return@Column
        val failure = uiState.failure
        when {
            uiState.isLoading -> GLoadingState(message = null)
            failure != null && failure.page == 0 -> SearchError(failure, onRetry)
            uiState.searchedKeyword != null -> {
                GText("검색 결과 ${uiState.totalCount}개", style = GTheme.typography.lbl, color = GTheme.colors.muted)
                if (uiState.foods.isNotEmpty()) {
                    ResultCard(uiState.foods, uiState.searchedKeyword, currentFoodId, pick)
                }
                when {
                    failure != null -> SearchError(failure, onRetry)
                    uiState.isLoadingMore -> GLoadingState(message = null)
                    uiState.hasMore ->
                        GButton(
                            "결과 더 보기",
                            onLoadMore,
                            Modifier.fillMaxWidth(),
                            tone = GButtonTone.Neutral,
                            size = GButtonSize.Small,
                        )
                }
            }
        }
    }
}

@Composable
private fun ResultCard(
    foods: List<Food>,
    keyword: String,
    currentFoodId: Long?,
    onFoodPicked: (Food) -> Unit,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    val nameStyle = type.option.copy(fontWeight = FontWeight.Bold)
    GListCard(Modifier.fillMaxWidth()) {
        foods.forEach { food ->
            item(onClick = { onFoodPicked(food) }) {
                Column(Modifier.weight(1f)) {
                    Text(highlighted(food.name, keyword, colors.primaryInk), style = nameStyle, color = colors.text)
                    GText(RESULT_AMOUNT, style = type.small, color = colors.muted)
                }
                GText(formatKcal(food.kcalPer100g), color = colors.muted)
                if (food.id == currentFoodId) GIcon("check", "지금 음식", tint = colors.primary, size = CheckSize)
            }
        }
    }
}

/** E2 모양의 오류. 첫 페이지 실패는 결과 자리에, 다음 페이지 실패는 결과 아래에 둔다 */
@Composable
private fun SearchError(
    failure: FoodSearchFailure,
    onRetry: () -> Unit,
) {
    val message =
        when (failure.reason) {
            FoodSearchFailureReason.NETWORK -> "인터넷 연결을 확인한 뒤 다시 시도해 주세요."
            FoodSearchFailureReason.OTHER -> "잠시 뒤에 다시 시도해 주세요."
        }
    GErrorState(onRetry = onRetry, message = message)
}

/** HTML처럼 검색어와 같은 첫 부분만 진한 파랑으로 칠한다 */
internal fun highlighted(
    name: String,
    keyword: String,
    color: Color,
): AnnotatedString {
    val start = if (keyword.isBlank()) -1 else name.indexOf(keyword, ignoreCase = true)
    if (start < 0) return AnnotatedString(name)
    return buildAnnotatedString {
        append(name.substring(0, start))
        withStyle(SpanStyle(color = color)) { append(name.substring(start, start + keyword.length)) }
        append(name.substring(start + keyword.length))
    }
}
