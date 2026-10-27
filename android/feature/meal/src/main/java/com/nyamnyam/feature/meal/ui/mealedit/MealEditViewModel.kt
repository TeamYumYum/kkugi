package com.nyamnyam.feature.meal.ui.mealedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.meal.data.MealMutationRepository
import com.nyamnyam.feature.meal.data.model.EditableMeal
import com.nyamnyam.feature.meal.data.model.EditableMealItem
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.MealChangeInput
import com.nyamnyam.feature.meal.data.model.MealChangeItem
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.formatMealTime
import com.nyamnyam.feature.meal.ui.mealentry.parseMealTime
import com.nyamnyam.feature.meal.ui.mealentry.validGrams
import com.nyamnyam.feature.meal.ui.mealentry.validMealDateTime
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneOffset
import javax.inject.Inject

/**
 * 저장한 오늘 식사의 수정(REQ-MEAL-09). 서버의 식사를 읽어 초안을 만들고, 저장하면 `PATCH`로 음식 전체를 바꾼다.
 * 오늘인지는 다시 보일 때와 저장 직전마다 한국 시간으로 확인하고, 최종 판단은 서버 오류 코드를 따른다.
 * 실패하면 초안을 두고 안내만 하며, 자동으로 다시 보내거나 기기에 쌓아 두지 않는다(ADR-0023).
 * 만들기 흐름(`MealEntryViewModel`)과 상태를 나누지 않는다.
 */
@HiltViewModel
class MealEditViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: MealMutationRepository,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: MealMutationRepository,
    ) : this(savedStateHandle, repository, Clock.system(KOREA))

    private val mealId: Long = checkNotNull(savedStateHandle.get<Long>(MealEditNavigation.ARG_MEAL_ID)) { "식사 ID가 없다" }
    private val _uiState = MutableStateFlow(MealEditUiState())
    val uiState: StateFlow<MealEditUiState> = _uiState.asStateFlow()
    private var loaded: LoadedMeal? = null

    /**
     * 불러온 식사의 목록 음식을 음식 ID별로 남긴 것. 같은 ID가 여럿이면 처음 것이다. 서버도 수정할 때 기존 ID는 이 저장 당시 이름과
     * 영양을 쓰므로(MealMutationWriter), 빼었다가 검색으로 다시 담은 원래 음식은 현재 목록의 100g당 값 대신 이 값을 보여 준다. 메모리에만 둔다.
     */
    private var originalItems: Map<Long, EditableMealItem> = emptyMap()
    private var nextKey = 0

    init {
        load()
    }

    fun onRetryLoad() {
        if (_uiState.value.status == MealEditStatus.LOAD_FAILED) load()
    }

    /** 화면이 다시 보일 때. 자정을 넘겼으면 고치지 못하게 바꾼다 */
    fun onResumed() {
        if (_uiState.value.status == MealEditStatus.EDITING && !isToday()) lock()
    }

    fun onGramsChanged(
        key: String,
        input: String,
    ) = edit { state ->
        state.copy(items = state.items.map { if (it.key == key && !it.isDirect) it.copy(gramsInput = input) else it })
    }

    fun onFoodRemoved(key: String) = edit { state -> state.copy(items = state.items.filterNot { it.key == key }) }

    fun onMealTypeChanged(mealType: MealType) = edit { it.copy(mealType = mealType) }

    fun onTimeChanged(time: String) = edit { it.copy(timeInput = time) }

    fun onDirectNameChanged(name: String) = edit { it.copy(directNameInput = name.take(MAX_NAME_LENGTH)) }

    fun onDirectFoodAdded() =
        edit { state ->
            val name = state.directNameInput.trim()
            if (name.isEmpty()) {
                state
            } else {
                state.copy(items = state.items + MealEditItem(key = newKey(), foodId = null, name = name), directNameInput = "")
            }
        }

    fun onSearchOpened() = edit { it.copy(isSearching = true) }

    fun onSearchClosed() = _uiState.update { it.copy(isSearching = false) }

    /**
     * 검색에서 고른 음식을 뒤에 더한다. 이미 담긴 음식은 기존 양과 후보 순번을 지키려고 다시 더하지 않는다.
     * 빼었다가 다시 담은 원래 음식은 저장 당시 스냅숏을 되살리고, 처음 담는 음식만 현재 목록의 100g당 값으로 미리 계산한다.
     */
    fun onFoodsAdded(foods: List<Food>) {
        _uiState.update { state ->
            if (state.status != MealEditStatus.EDITING) return@update state.copy(isSearching = false)
            val existing = state.items.mapNotNull { it.foodId }.toSet()
            val added =
                foods.distinctBy { it.id }.filterNot { it.id in existing }.map { food ->
                    val original = originalItems[food.id]
                    if (original != null) {
                        // 원래 있던 음식을 다시 담았다. 서버는 저장 당시 스냅숏으로 계산하므로 그 양과 영양을 되살린다.
                        // 후보 순번은 회원이 직접 다시 담은 것이므로 붙이지 않는다
                        MealEditItem(
                            key = newKey(),
                            foodId = food.id,
                            name = original.foodName,
                            gramsInput = original.grams?.toString(),
                            savedGrams = original.grams,
                            savedNutrition = original.nutrition?.toMealNutrition(),
                        )
                    } else {
                        MealEditItem(
                            key = newKey(),
                            foodId = food.id,
                            name = food.name,
                            gramsInput = DEFAULT_GRAMS,
                            nutritionPer100g =
                                MealNutrition(food.kcalPer100g, food.carbohydrateGPer100g, food.proteinGPer100g, food.fatGPer100g),
                        )
                    }
                }
            state.copy(items = state.items + added, isSearching = false)
        }
    }

    /** 뒤로 가기. 바뀐 초안이 있으면 그만둘지 먼저 묻는다. 저장 중에는 응답을 기다린다. 바로 나가도 되면 true다 */
    fun onBackRequested(): Boolean {
        val state = _uiState.value
        if (state.isSaving) return false
        if (state.status == MealEditStatus.EDITING && state.isDirty) {
            _uiState.update { it.copy(showDiscardConfirm = true) }
            return false
        }
        return true
    }

    fun onDiscardDismissed() = _uiState.update { it.copy(showDiscardConfirm = false) }

    fun save() {
        val current = _uiState.value
        if (current.status != MealEditStatus.EDITING || current.isSaving || current.saved) return
        if (current.directNameInput.isNotBlank()) onDirectFoodAdded()
        _uiState.update { it.copy(showErrors = true, saveError = null) }
        if (!isToday()) {
            lock()
            return
        }
        val state = _uiState.value
        val input = changeInputOf(state) ?: return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                repository.change(mealId, input)
                _uiState.update { it.copy(isSaving = false, saved = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = e.toMealMutationFailure()
                _uiState.update { it.copy(isSaving = false) }
                when (failure) {
                    MealMutationFailure.LOCKED -> lock()
                    MealMutationFailure.GONE -> _uiState.update { it.copy(status = MealEditStatus.GONE, showDiscardConfirm = false) }
                    else -> _uiState.update { it.copy(saveError = failure.message("저장")) }
                }
            }
        }
    }

    private fun changeInputOf(state: MealEditUiState): MealChangeInput? {
        val date = state.mealDate ?: return null
        val time = parseMealTime(state.timeInput) ?: return null
        val original = loaded ?: return null
        // 시각을 고치지 않았으면 초까지 원래 시각을 보내 바꾸지 않은 값이 달라지지 않게 한다
        val eatenAt =
            if (state.timeInput == formatMealTime(original.eatenAt.toLocalTime())) original.eatenAt else LocalDateTime.of(date, time)
        if (state.items.isEmpty() || state.hasInvalidGrams || !validMealDateTime(eatenAt, koreaNow(clock))) return null
        return MealChangeInput(
            eatenAt = eatenAt.atOffset(KOREA_OFFSET).toString(),
            mealType = state.mealType.name,
            items =
                state.items.map { item ->
                    if (item.isDirect) {
                        MealChangeItem(foodName = item.name, candidateRank = item.candidateRank)
                    } else {
                        MealChangeItem(
                            foodId = item.foodId,
                            grams = validGrams(item.gramsInput.orEmpty()),
                            candidateRank = item.candidateRank,
                        )
                    }
                },
        )
    }

    private fun load() {
        _uiState.update { it.copy(status = MealEditStatus.LOADING, loadFailedByNetwork = false) }
        viewModelScope.launch {
            try {
                val meal = repository.load(mealId)
                loaded = LoadedMeal(meal.id, meal.eatenAt)
                originalItems = buildMap { meal.items.forEach { item -> item.foodId?.let { id -> putIfAbsent(id, item) } } }
                val today = koreaNow(clock).toLocalDate()
                _uiState.update {
                    draftOf(meal).let { draft ->
                        draft.copy(
                            status = if (meal.eatenAt.toLocalDate() == today) MealEditStatus.EDITING else MealEditStatus.LOCKED,
                            original = draft.snapshot(),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = e.toMealMutationFailure()
                _uiState.update {
                    if (failure == MealMutationFailure.GONE) {
                        it.copy(status = MealEditStatus.GONE)
                    } else {
                        it.copy(status = MealEditStatus.LOAD_FAILED, loadFailedByNetwork = failure == MealMutationFailure.NETWORK)
                    }
                }
            }
        }
    }

    private fun draftOf(meal: EditableMeal) =
        MealEditUiState(
            items =
                meal.items.map { item ->
                    MealEditItem(
                        key = newKey(),
                        foodId = item.foodId,
                        name = item.foodName,
                        candidateRank = item.candidateRank,
                        gramsInput = item.grams?.toString(),
                        savedGrams = item.grams,
                        savedNutrition = item.nutrition?.toMealNutrition(),
                    )
                },
            mealType = MealType.entries.firstOrNull { it.name == meal.mealType } ?: MealType.SNACK,
            mealDate = meal.eatenAt.toLocalDate(),
            timeInput = formatMealTime(meal.eatenAt.toLocalTime()),
        )

    private fun isToday(): Boolean = _uiState.value.mealDate == koreaNow(clock).toLocalDate()

    /** 고치지 못하게 바꾼다. 초안은 지우지 않는다 */
    private fun lock() =
        _uiState.update { it.copy(status = MealEditStatus.LOCKED, isSearching = false, showDiscardConfirm = false, saveError = null) }

    /** 고치는 중이고 저장 응답을 기다리지 않을 때만 초안을 바꾼다 */
    private inline fun edit(crossinline change: (MealEditUiState) -> MealEditUiState) =
        _uiState.update { state ->
            if (state.status == MealEditStatus.EDITING && !state.isSaving && !state.saved) change(state) else state
        }

    private fun newKey() = "item:${nextKey++}"

    private companion object {
        val KOREA_OFFSET: ZoneOffset = ZoneOffset.ofHours(9)
        const val MAX_NAME_LENGTH = 50
        const val DEFAULT_GRAMS = "100"
    }
}

private fun Nutrition.toMealNutrition() = MealNutrition(kcal, carbohydrateG, proteinG, fatG)
