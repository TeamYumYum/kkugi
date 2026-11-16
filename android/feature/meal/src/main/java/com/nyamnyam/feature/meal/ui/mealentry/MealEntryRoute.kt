package com.nyamnyam.feature.meal.ui.mealentry

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchScreen
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import java.math.BigDecimal
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

/** 사진 없이 기록하는 화면의 경로 */
object MealEntryNavigation {
    /** 식단 탭의 "음식 이름으로 찾기". 음식 없이 검색 화면부터 연다 */
    const val SEARCH_ROUTE = "meal-search-entry"
}

/**
 * 추천 음식 하나와 권장 양. 홈의 마지막 끼니 카드가 "이대로 기록"으로 넘긴다.
 *
 * @property catalogId 음식 목록의 음식 ID
 * @property grams 권장 양(1~5000g)
 * @property nutritionPer100g 100g당 영양. 확인 화면이 양에 맞춰 다시 계산한다
 */
data class PrefilledMealFood(
    val catalogId: Long,
    val name: String,
    val grams: Int,
    val nutritionPer100g: MealNutrition,
)

/**
 * 추천 음식 기록의 경로. 음식 여러 개를 한 경로 인자([ARG_FOODS])로 넘긴다.
 *
 * 인자는 음식마다 칸을 `,`로, 음식 사이를 `;`로 잇고 칸은 URL 인코딩한다. 그래서 이름에 쉼표·세미콜론·슬래시·한글이 있어도 칸이
 * 섞이지 않는다. 전체는 URL-safe Base64로 한 번 더 감싼다. 내비게이션이 경로 인자의 `%`를 한 번 풀기 때문에, 감싸지 않으면
 * 인코딩한 칸이 경로를 지나며 풀려 구분자가 되살아날 수 있다. Base64 결과에는 `/`와 `%`가 없다.
 */
object PrefilledMealEntryNavigation {
    const val ARG_FOODS = "foods"
    const val ROUTE = "last-meal-entry/{$ARG_FOODS}"

    fun route(foods: List<PrefilledMealFood>): String = "last-meal-entry/" + encode(foods)

    fun encode(foods: List<PrefilledMealFood>): String {
        require(foods.isNotEmpty())
        val text =
            foods.joinToString(FOOD_SEPARATOR) { food ->
                val n = food.nutritionPer100g
                listOf(
                    food.catalogId.toString(),
                    food.name,
                    food.grams.toString(),
                    n.kcal.toPlainString(),
                    n.carbohydrateG.toPlainString(),
                    n.proteinG.toPlainString(),
                    n.fatG.toPlainString(),
                ).joinToString(FIELD_SEPARATOR) { URLEncoder.encode(it, CHARSET) }
            }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray(Charsets.UTF_8))
    }

    /** [encode]의 반대. 형식이 어긋나면 [IllegalArgumentException]을 던진다 */
    fun decode(value: String): List<PrefilledMealFood> {
        val text = String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8)
        return text.split(FOOD_SEPARATOR).map { item ->
            val fields = item.split(FIELD_SEPARATOR).map { URLDecoder.decode(it, CHARSET) }
            require(fields.size == FIELD_COUNT) { "음식 칸 수가 맞지 않는다: ${fields.size}" }
            PrefilledMealFood(
                catalogId = fields[0].toLong(),
                name = fields[1],
                grams = fields[2].toInt(),
                nutritionPer100g =
                    MealNutrition(
                        BigDecimal(fields[3]),
                        BigDecimal(fields[4]),
                        BigDecimal(fields[5]),
                        BigDecimal(fields[6]),
                    ),
            )
        }
    }

    private const val FIELD_SEPARATOR = ","
    private const val FOOD_SEPARATOR = ";"
    private const val FIELD_COUNT = 7

    /** `URLEncoder.encode(String, Charset)`는 API 33부터라 이름으로 넘긴다 */
    private const val CHARSET = "UTF-8"
}

/**
 * 추천 음식 기록. 홈의 마지막 끼니 추천에서 들어온다. HTML에 이 화면은 없어 사진 없는 M3 배치를 그대로 쓴다.
 * 추천 조합의 음식을 모두 담고 시작한다. 음식 행은 음식 시트를, `다른 음식 찾기`와 시트의 `다른 음식 검색`은 같은 화면 안의 M5를 연다.
 * 저장이 끝나면 완료 화면 없이 [onDone]을 부른다.
 */
@Composable
fun PrefilledMealEntryRoute(
    foods: List<PrefilledMealFood>,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealEntryViewModel = hiltViewModel(),
    foodSearchViewModel: FoodSearchViewModel = hiltViewModel(key = FOOD_SEARCH_KEY),
) {
    LaunchedEffect(viewModel, foods) { viewModel.setInitialFoods(foods) }
    MealEntryContent("추천받은 음식", viewModel, foodSearchViewModel, onBack, onDone, modifier)
}

/** 음식 하나로 시작하는 추천 음식 기록. 담는 음식이 하나라는 점만 다르다 */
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
 * 응답을 받지 못한 저장이 있으면 뒤로 가기에서 이미 저장됐을 수 있다고 물은 뒤 떠난다(S15P31E101-729).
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
    // 저장했으면 받은 배지를 이 화면 위에서 알리고, 다 닫으면(없으면 바로) 떠난다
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
        if (uiState.isLeaveConfirming) {
            // 덮개와 뒤로 가기도 `나가기`와 같다. 회원이 이미 떠나려고 뒤로 가기를 눌렀기 때문이다
            val leave = {
                viewModel.onLeaveDismissed()
                onBack()
            }
            GConfirmDialog(
                title = "저장됐는지 확인하지 못했어요",
                message = "이미 저장됐을 수 있어요. 나가면 식사 목록에서 확인해 주세요.",
                confirmLabel = "다시 저장",
                onConfirm = viewModel::onLeaveRetried,
                dismissLabel = "나가기",
                onDismiss = leave,
            )
        }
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
