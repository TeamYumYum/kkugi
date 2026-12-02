package com.nyamnyam.feature.meal.ui.mealentry

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.EarnedBadge
import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveItem
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.data.model.Food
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

/**
 * 추천 음식 기록(홈의 마지막 끼니 추천). 사진 없는 M3 배치로 음식·양·끼니·시각을 고쳐 저장한다.
 * 식사 편집 초안은 서버 저장 전까지 이 화면 범위에서만 유지한다(ADR-0023).
 *
 * @param mealRepository 오늘 먹은 칼로리와 목표를 읽어 목표 문장을 만든다. null이면 읽지 않는다(단위 테스트)
 */
@HiltViewModel
class MealEntryViewModel internal constructor(
    private val saveRepository: MealSaveRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val mealRepository: MealRepository? = null,
    private val clock: Clock = Clock.system(ZoneId.of("Asia/Seoul")),
) : ViewModel() {
    @Inject
    constructor(
        saveRepository: MealSaveRepository,
        mealRepository: MealRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(saveRepository, savedStateHandle, mealRepository)

    private val initialTime = currentMealTime(clock)
    private val _uiState =
        MutableStateFlow(
            MealEntryUiState(
                savedMeal = restoreSavedMeal(),
                foods = emptyList(),
                mealType = defaultMealType(initialTime.toLocalTime()),
                mealDate = initialTime.toLocalDate(),
                timeInput = formatMealTime(initialTime.toLocalTime()),
            ),
        )
    val uiState: StateFlow<MealEntryUiState> = _uiState.asStateFlow()
    private var nextKey = 0
    private val clientUuid =
        savedStateHandle.get<String>(CLIENT_UUID)
            ?: UUID.randomUUID().toString().also { savedStateHandle[CLIENT_UUID] = it }
    private var clientRevision: Int
        get() = savedStateHandle[CLIENT_REVISION] ?: 0
        set(value) {
            savedStateHandle[CLIENT_REVISION] = value
        }
    private var lastSubmittedDraft: MealEntryDraft? = null

    /**
     * 응답을 받지 못한 저장이 있는지. 요청이 서버에 닿아 저장됐을 수 있다(S15P31E101-729).
     * 그 뒤 서버가 다른 오류로 답해도 앞선 요청은 저장됐을 수 있으므로, 저장에 성공해야만 지운다.
     * 프로세스가 다시 만들어지면 초안이 없어 다시 보낼 수 없으므로 SavedStateHandle에 두지 않는다.
     */
    private var hasUnconfirmedSave = false

    /** [startWithSearch]로 시작했는지 */
    private var searchStarted = false

    private var prefilled: Boolean
        get() = savedStateHandle[PREFILLED] ?: false
        set(value) {
            savedStateHandle[PREFILLED] = value
        }

    init {
        loadToday()
    }

    /** 오늘 이미 먹은 칼로리와 목표. 못 읽으면 목표 문장 없이 영양 문장만 보인다 */
    private fun loadToday() {
        val repository = mealRepository ?: return
        viewModelScope.launch {
            try {
                val day = repository.loadDay(initialTime.toLocalDate())
                _uiState.update { it.copy(todayKcal = day.total.kcal, targetKcal = day.targetKcal) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 목표 문장은 보조 정보다. 실패해도 기록은 그대로 할 수 있다
            }
        }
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

    /**
     * 추천 조합의 음식을 모두 담고 시작한다. 한 번만 담는다([setInitialFood]와 같은 표식).
     * 같은 음식이 두 번 오면 한 행으로 합치고 양을 더한다(5000g까지). 검색으로 담을 때 같은 음식을 다시 더하지 않는 것과 맞춘다.
     */
    fun setInitialFoods(foods: List<PrefilledMealFood>) {
        if (prefilled) return
        require(foods.isNotEmpty() && foods.all { it.grams in 1..5000 })
        prefilled = true
        val rows =
            foods
                .groupBy { it.catalogId }
                .values
                .map { same ->
                    val first = same.first()
                    MealEntryFood(
                        key = "catalog:${first.catalogId}",
                        catalogId = first.catalogId,
                        name = first.name,
                        nutritionPer100g = first.nutritionPer100g,
                        gramsInput = same.sumOf { it.grams }.coerceAtMost(5000).toString(),
                    )
                }
        _uiState.update { it.copy(foods = rows) }
    }

    /**
     * 식단 탭의 "음식 이름으로 찾기"로 들어왔다. 음식 없이 검색 화면부터 연다.
     * 화면을 돌려도 ViewModel이 남아 다시 열지 않는다. 프로세스가 다시 만들어지면 초안도 없으므로 다시 연다.
     */
    fun startWithSearch() {
        if (searchStarted || prefilled) return
        searchStarted = true
        _uiState.update { it.copy(isSearching = true, replacingKey = null) }
    }

    /**
     * 검색으로 시작해 아직 아무것도 담지 않았으면 검색을 닫을 때 화면을 떠난다. 남은 것은 빈 확인 화면뿐이기 때문이다.
     * 응답을 받지 못한 저장이 있으면 음식을 모두 지웠어도 떠나지 않는다. 확인 화면의 뒤로 가기에서 물어야 하기 때문이다(S15P31E101-729).
     */
    fun leavesOnSearchClose(): Boolean = searchStarted && _uiState.value.foods.isEmpty() && !hasUnconfirmedSave

    fun onGramsChanged(
        key: String,
        input: String,
    ) = edit { state ->
        state.copy(foods = state.foods.map { if (it.key == key && it.catalogId != null) it.copy(gramsInput = input) else it })
    }

    fun onFoodRemoved(key: String) = edit { state -> state.copy(foods = state.foods.filterNot { it.key == key }) }

    fun onMealTypeChanged(mealType: MealType) = edit { it.copy(mealType = mealType) }

    fun onTimeChanged(time: String) = edit { it.copy(timeInput = time) }

    /** 끼니·시각 시트의 시각 입력이 오늘 00:00부터 지금까지인지 */
    fun isTimeValid(input: String): Boolean {
        val time = parseMealTime(input) ?: return false
        return validMealDateTime(LocalDateTime.of(_uiState.value.mealDate, time), clock)
    }

    /** 음식을 더하려고 M5를 연다 */
    fun onSearchOpened() = edit { it.copy(isSearching = true, replacingKey = null) }

    /** 이 항목을 다른 음식으로 바꾸려고 M5를 연다 */
    fun onReplaceRequested(key: String) =
        edit { state -> if (state.foods.any { it.key == key }) state.copy(isSearching = true, replacingKey = key) else state }

    fun onSearchClosed() = _uiState.update { it.copy(isSearching = false, replacingKey = null) }

    /** M5에서 고른 음식을 목록 끝에 더한다. 이미 담긴 음식은 양을 지키려고 다시 더하지 않는다 */
    fun onFoodAdded(
        food: Food,
        grams: Int = 100,
    ) = _uiState.update { state ->
        val closed = state.copy(isSearching = false, replacingKey = null)
        if (!canEdit(state) || state.foods.any { it.catalogId == food.id }) {
            closed
        } else {
            closed.copy(foods = state.foods + addedFood("entry-item:${nextKey++}", food, grams))
        }
    }

    /** 바꾸려던 항목을 [food]로 바꾼다. 먹은 양은 지킨다 */
    fun onFoodReplaced(food: Food) =
        _uiState.update { state ->
            val key = state.replacingKey
            val closed = state.copy(isSearching = false, replacingKey = null)
            if (!canEdit(state) || key == null) {
                closed
            } else {
                closed.copy(foods = state.foods.map { if (it.key == key) replaceFood(it, food) else it })
            }
        }

    /**
     * 뒤로 가기. 바로 나가도 되면 true다. 저장 응답을 기다리는 동안은 나가지 않고, 검색 중이면 검색만 닫는다.
     * 응답을 받지 못한 저장이 있으면 이미 저장됐을 수 있다고 묻는다(S15P31E101-729).
     */
    fun onBackRequested(): Boolean {
        val state = _uiState.value
        return when {
            state.isSaving -> false
            state.isSearching -> {
                onSearchClosed()
                false
            }
            hasUnconfirmedSave && state.savedMeal == null -> {
                _uiState.update { it.copy(isLeaveConfirming = true) }
                false
            }
            else -> true
        }
    }

    /** 떠날지 묻는 대화상자를 닫는다. `나가기`는 이것을 부른 뒤 화면을 떠난다 */
    fun onLeaveDismissed() = _uiState.update { it.copy(isLeaveConfirming = false) }

    /** 대화상자의 `다시 저장`. 초안이 같으면 같은 UUID·revision이라 이미 저장된 식사를 돌려받는다 */
    fun onLeaveRetried() {
        onLeaveDismissed()
        save()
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
        _uiState.update { it.copy(showErrors = true, saveError = null) }
        val draft =
            draftOf(_uiState.value) ?: run {
                _uiState.update { it.copy(saveError = localErrorOf(it)) }
                return
            }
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
                fromLastMealCard = prefilled,
                items =
                    draft.foods.map { food ->
                        if (food.catalogId == null) {
                            MealSaveItem(foodName = food.name)
                        } else {
                            MealSaveItem(foodId = food.catalogId, grams = food.grams)
                        }
                    },
            )
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val saved = saveRepository.save(input)
                hasUnconfirmedSave = false
                if (draftOf(_uiState.value) == draft) rememberSavedMeal(saved)
                _uiState.update { state ->
                    if (draftOf(state) == draft) state.copy(isSaving = false, savedMeal = saved) else state.copy(isSaving = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.code == ApiException.NETWORK) hasUnconfirmedSave = true
                _uiState.update { it.copy(isSaving = false, saveError = e.toSaveMessage()) }
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, saveError = SAVE_FAILED) }
            }
        }
    }

    private fun canEdit(state: MealEntryUiState) = !state.isSaving && state.savedMeal == null

    /** 저장 응답을 기다리지 않고 아직 저장하지 않았을 때만 초안을 바꾼다 */
    private inline fun edit(crossinline change: (MealEntryUiState) -> MealEntryUiState) =
        _uiState.update { state -> if (canEdit(state)) change(state) else state }

    private companion object {
        const val CLIENT_UUID = "mealEntry.clientUuid"
        const val CLIENT_REVISION = "mealEntry.clientRevision"
        const val PREFILLED = "mealEntry.prefilled"
        const val SAVED_MEAL_ID = "mealEntry.savedMealId"
        const val SAVED_MEAL_TYPE = "mealEntry.savedMealType"
        const val SAVED_FOOD_NAMES = "mealEntry.savedFoodNames"
        const val SAVED_TOTAL_KCAL = "mealEntry.savedTotalKcal"
        const val SAVED_NEW_BADGES = "mealEntry.savedNewBadges"
        const val SAVE_FAILED = "식사를 저장하지 못했어요. 다시 시도해 주세요."
    }
}

/** 보내기 전에 막힌 초안의 까닭. 저장 버튼이 아무 반응 없이 끝나지 않게 한다 */
private fun localErrorOf(state: MealEntryUiState): String =
    when {
        state.foods.isEmpty() -> "음식을 한 개 이상 담아 주세요."
        state.hasInvalidGrams -> "먹은 양을 1g에서 5,000g 사이로 정해 주세요."
        else -> "식사 시각을 오늘의 현재 시각 이전으로 다시 정해 주세요."
    }

private fun ApiException.toSaveMessage(): String =
    when (code) {
        ApiException.NETWORK -> "인터넷 연결을 확인한 뒤 다시 시도해 주세요."
        "MEAL_EATEN_AT_OUT_OF_RANGE", "MEAL_PAST_DAY_LOCKED" -> "식사 시각을 오늘의 현재 시각 이전으로 다시 정해 주세요."
        "MEAL_CLIENT_UUID_CONFLICT", "MEAL_CLIENT_REVISION_CONFLICT" -> "저장 요청이 충돌했어요. 화면을 다시 열어 주세요."
        // 다른 기기에서 이 식사를 지웠다. 같은 clientUuid로는 다시 살리지 않으므로(meal.md 7장) 새로 기록하게 한다
        "MEAL_ALREADY_DELETED" -> "다른 기기에서 지운 식사라 저장하지 않았어요. 화면을 다시 열어 새로 기록해 주세요."
        else -> "식사를 저장하지 못했어요. 입력을 확인하고 다시 시도해 주세요."
    }
