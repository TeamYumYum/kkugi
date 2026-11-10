package com.nyamnyam.feature.meal.ui.mealentry

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.EarnedBadge
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveItem
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.SavedMeal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject

/** 식사 편집 초안은 서버 저장 전까지 이 화면 범위에서만 유지한다(ADR-0023). */
@HiltViewModel
class MealEntryViewModel
    @Inject
    constructor(
        private val saveRepository: MealSaveRepository,
        private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) : ViewModel() {
        private val clock = Clock.system(ZoneId.of("Asia/Seoul"))
        private val initialTime = currentMealTime(clock)
        private val _uiState =
            MutableStateFlow(
                MealEntryUiState(
                    savedMeal = restoreSavedMeal(),
                    foods = emptyList(),
                    directNameInput = "",
                    mealType = defaultMealType(initialTime.toLocalTime()),
                    mealDate = initialTime.toLocalDate(),
                    timeInput = formatMealTime(initialTime.toLocalTime()),
                ),
            )
        val uiState: StateFlow<MealEntryUiState> = _uiState.asStateFlow()
        private var nextDirectId = 0
        private val clientUuid =
            savedStateHandle.get<String>(CLIENT_UUID)
                ?: UUID.randomUUID().toString().also { savedStateHandle[CLIENT_UUID] = it }
        private var clientRevision: Int
            get() = savedStateHandle[CLIENT_REVISION] ?: 0
            set(value) {
                savedStateHandle[CLIENT_REVISION] = value
            }
        private var lastSubmittedDraft: MealEntryDraft? = null

        private var prefilled: Boolean
            get() = savedStateHandle[PREFILLED] ?: false
            set(value) {
                savedStateHandle[PREFILLED] = value
            }

        /** 저장 전 음식 초안은 보존하지 않고 서버가 확인한 완료 정보만 복원한다. */
        private fun restoreSavedMeal(): SavedMeal? {
            val id = savedStateHandle.get<Long>(SAVED_MEAL_ID) ?: return null
            return SavedMeal(
                id = id,
                mealType = requireNotNull(savedStateHandle[SAVED_MEAL_TYPE]),
                foodNames = requireNotNull(savedStateHandle.get<ArrayList<String>>(SAVED_FOOD_NAMES)),
                totalKcal = requireNotNull(savedStateHandle.get<String>(SAVED_TOTAL_KCAL)).toBigDecimal(),
                newBadges =
                    savedStateHandle.get<ArrayList<Bundle>>(SAVED_NEW_BADGES).orEmpty().map { badge ->
                        EarnedBadge(
                            code = requireNotNull(badge.getString("code")),
                            name = requireNotNull(badge.getString("name")),
                            description = requireNotNull(badge.getString("description")),
                            earnedAt = requireNotNull(badge.getString("earnedAt")),
                        )
                    },
            )
        }

        private fun rememberSavedMeal(meal: SavedMeal) {
            savedStateHandle[SAVED_MEAL_TYPE] = meal.mealType
            savedStateHandle[SAVED_FOOD_NAMES] = ArrayList(meal.foodNames)
            savedStateHandle[SAVED_TOTAL_KCAL] = meal.totalKcal.toPlainString()
            savedStateHandle[SAVED_NEW_BADGES] =
                ArrayList(
                    meal.newBadges.map { badge ->
                        Bundle().apply {
                            putString("code", badge.code)
                            putString("name", badge.name)
                            putString("description", badge.description)
                            putString("earnedAt", badge.earnedAt)
                        }
                    },
                )
            savedStateHandle[SAVED_MEAL_ID] = meal.id
        }

        /** 화면 재생성 뒤에도 사용자가 고친 음식과 양을 초기값으로 덮어쓰지 않는다. */
        fun setInitialFood(
            food: MealEntryFood,
            grams: Int,
        ) {
            if (prefilled) return
            require(food.catalogId != null && grams in 1..5000)
            prefilled = true
            _uiState.update { it.copy(foods = listOf(food.copy(gramsInput = grams.toString()))) }
        }

        /** 검색 화면으로 돌아와 선택을 고쳐도 기존 양과 직접 입력 항목을 보존한다. */
        fun setCatalogFoods(foods: List<MealEntryFood>) {
            _uiState.update { state ->
                val existingById = state.foods.filter { it.catalogId != null }.associateBy { it.catalogId }
                val selected =
                    foods.distinctBy { it.catalogId }.map { selectedFood ->
                        require(selectedFood.catalogId != null)
                        existingById[selectedFood.catalogId]?.copy(
                            name = selectedFood.name,
                            nutritionPer100g = selectedFood.nutritionPer100g,
                        ) ?: selectedFood.copy(gramsInput = "100")
                    }
                state.copy(foods = selected + state.foods.filter { it.catalogId == null })
            }
        }

        fun onGramsChanged(
            key: String,
            input: String,
        ) {
            _uiState.update { state ->
                state.copy(foods = state.foods.map { if (it.key == key && it.catalogId != null) it.copy(gramsInput = input) else it })
            }
        }

        fun onDirectNameChanged(name: String) {
            _uiState.update { it.copy(directNameInput = name.take(50)) }
        }

        fun onDirectFoodAdded() {
            _uiState.update { state ->
                val name = state.directNameInput.trim()
                if (name.isEmpty()) {
                    state
                } else {
                    state.copy(
                        foods = state.foods + MealEntryFood(key = "direct:${++nextDirectId}", catalogId = null, name = name),
                        directNameInput = "",
                    )
                }
            }
        }

        fun onFoodRemoved(key: String) {
            _uiState.update { state -> state.copy(foods = state.foods.filterNot { it.key == key }) }
        }

        fun onMealTypeChanged(mealType: MealType) {
            _uiState.update { it.copy(mealType = mealType) }
        }

        fun onTimeChanged(time: String) {
            _uiState.update { it.copy(timeInput = time) }
        }

        /** 다음 단계가 생기면 이 검증을 통과한 초안만 넘긴다. */
        fun readyDraft(): MealEntryDraft? {
            _uiState.update { it.copy(showErrors = true) }
            return draftOf(_uiState.value)
        }

        private fun draftOf(state: MealEntryUiState): MealEntryDraft? {
            val time = parseMealTime(state.timeInput) ?: return null
            val eatenAt = LocalDateTime.of(state.mealDate, time)
            if (state.foods.isEmpty() || state.hasInvalidGrams || !validMealDateTime(eatenAt, clock)) return null
            return MealEntryDraft(state.foods, state.mealType, eatenAt)
        }

        /** 실패한 같은 입력은 같은 UUID·revision으로 재시도한다. 입력을 고치면 revision을 올린다. */
        fun save() {
            if (_uiState.value.isSaving || _uiState.value.savedMeal != null) return
            if (_uiState.value.directNameInput.isNotBlank()) onDirectFoodAdded()
            val draft = readyDraft() ?: return
            if (draft != lastSubmittedDraft) {
                clientRevision++
                lastSubmittedDraft = draft
            }
            val input =
                MealSaveInput(
                    clientUuid = clientUuid,
                    clientRevision = clientRevision,
                    eatenAt = draft.eatenAt.atOffset(ZoneOffset.ofHours(9)).toString(),
                    mealType = draft.mealType.name,
                    items =
                        draft.foods.map { food ->
                            if (food.catalogId == null) {
                                MealSaveItem(foodName = food.name)
                            } else {
                                MealSaveItem(foodId = food.catalogId, grams = validGrams(food.gramsInput.orEmpty()))
                            }
                        },
                )
            _uiState.update { it.copy(isSaving = true, saveError = null) }
            viewModelScope.launch {
                try {
                    val saved = saveRepository.save(input)
                    if (draftOf(_uiState.value) == draft) rememberSavedMeal(saved)
                    _uiState.update { state ->
                        if (draftOf(state) == draft) state.copy(isSaving = false, savedMeal = saved) else state.copy(isSaving = false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    _uiState.update { it.copy(isSaving = false, saveError = e.toSaveMessage()) }
                } catch (_: Exception) {
                    _uiState.update { it.copy(isSaving = false, saveError = "식사를 저장하지 못했어요. 다시 시도해 주세요.") }
                }
            }
        }

        private companion object {
            const val CLIENT_UUID = "mealEntry.clientUuid"
            const val CLIENT_REVISION = "mealEntry.clientRevision"
            const val PREFILLED = "mealEntry.prefilled"
            const val SAVED_MEAL_ID = "mealEntry.savedMealId"
            const val SAVED_MEAL_TYPE = "mealEntry.savedMealType"
            const val SAVED_FOOD_NAMES = "mealEntry.savedFoodNames"
            const val SAVED_TOTAL_KCAL = "mealEntry.savedTotalKcal"
            const val SAVED_NEW_BADGES = "mealEntry.savedNewBadges"
        }
    }

private fun ApiException.toSaveMessage(): String =
    when (code) {
        ApiException.NETWORK -> "인터넷 연결을 확인한 뒤 다시 시도해 주세요."
        "MEAL_EATEN_AT_OUT_OF_RANGE", "MEAL_PAST_DAY_LOCKED" -> "식사 시각을 오늘의 현재 시각 이전으로 다시 정해 주세요."
        "MEAL_CLIENT_UUID_CONFLICT", "MEAL_CLIENT_REVISION_CONFLICT" -> "저장 요청이 충돌했어요. 화면을 다시 열어 주세요."
        else -> "식사를 저장하지 못했어요. 입력을 확인하고 다시 시도해 주세요."
    }
