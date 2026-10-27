package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveItem
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.mealedit.KOREA
import com.nyamnyam.feature.meal.ui.mealedit.koreaNow
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.currentMealTime
import com.nyamnyam.feature.meal.ui.mealentry.defaultMealType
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
import java.util.UUID
import javax.inject.Inject

/**
 * 사진 인식 결과를 확인하고 고쳐 사진 식사로 저장한다(REQ-MEAL-02·03·04, S15P31E101-262).
 * 후보에서 온 항목은 순번을 들고 다녀, 바꾼 후보는 같은 순번으로, 뺀 후보는 순번 없이, 더한 음식은 순번 없이 보낸다.
 * 서버가 이 순번으로 원본 인식과 최종 결과를 잇고 수정 여부를 계산한다(Q-MEAL-17).
 * 인식과 초안은 메모리에만 있다. 화면을 떠나거나 프로세스가 다시 만들어지면 사라지며, 기기에 쌓아 두거나 자동으로 다시 보내지 않는다(ADR-0023).
 */
@HiltViewModel
class MealPhotoConfirmViewModel internal constructor(
    private val saveRepository: MealSaveRepository,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(saveRepository: MealSaveRepository) : this(saveRepository, Clock.system(KOREA))

    private val _uiState = MutableStateFlow(MealPhotoConfirmUiState())
    val uiState: StateFlow<MealPhotoConfirmUiState> = _uiState.asStateFlow()
    private var clientUuid = UUID.randomUUID().toString()
    private var clientRevision = 0
    private var lastSubmittedDraft: PhotoMealDraft? = null
    private var nextKey = 0

    /** 인식 결과로 초안을 만든다. 같은 인식으로 다시 불리면(화면 회전 등) 고친 초안을 지키려고 무시한다. */
    fun start(recognition: MealPhotoRecognition) {
        if (_uiState.value.recognitionId == recognition.recognitionId) return
        val now = currentMealTime(clock)
        // 인식 하나에 식사 하나다. 서버가 UUID를 만들 때의 인식에 묶으므로 인식마다 새 UUID를 쓴다
        clientUuid = UUID.randomUUID().toString()
        clientRevision = 0
        lastSubmittedDraft = null
        _uiState.value =
            MealPhotoConfirmUiState(
                recognitionId = recognition.recognitionId,
                recognized = recognition.recognized,
                foods = recognition.foods.sortedBy { it.rank }.map { it.toEntryFood(newKey()) },
                mealType = defaultMealType(now.toLocalTime()),
                mealDate = now.toLocalDate(),
                timeInput = formatMealTime(now.toLocalTime()),
            )
    }

    fun onGramsChanged(
        key: String,
        input: String,
    ) = edit { state ->
        state.copy(foods = state.foods.map { if (it.key == key && it.catalogId != null) it.copy(gramsInput = input) else it })
    }

    /** 후보를 빼면 그 순번은 보내지 않는다. 서버는 고르지 않은 후보가 있으면 고친 식사로 본다 */
    fun onFoodRemoved(key: String) = edit { state -> state.copy(foods = state.foods.filterNot { it.key == key }) }

    fun onMealTypeChanged(mealType: MealType) = edit { it.copy(mealType = mealType) }

    fun onTimeChanged(time: String) = edit { it.copy(timeInput = time) }

    fun onDirectNameChanged(name: String) = edit { it.copy(directNameInput = name.take(MAX_NAME_LENGTH)) }

    /** 목록에 없는 음식을 이름만으로 더한다. 후보에 없던 음식이라 순번이 없다 */
    fun onDirectFoodAdded() =
        edit { state ->
            val name = state.directNameInput.trim()
            if (name.isEmpty()) {
                state
            } else {
                state.copy(foods = state.foods + MealEntryFood(key = newKey(), catalogId = null, name = name), directNameInput = "")
            }
        }

    /** 음식을 더하려고 검색을 연다 */
    fun onSearchOpened() = edit { it.copy(isSearching = true, replacingKey = null) }

    /** 후보 항목을 다른 음식으로 바꾸려고 검색을 연다. 후보에서 온 항목만 바꾼다 */
    fun onReplaceRequested(key: String) =
        edit { state ->
            if (state.foods.any { it.key == key && it.candidateRank != null }) state.copy(isSearching = true, replacingKey = key) else state
        }

    fun onSearchClosed() = _uiState.update { it.copy(isSearching = false, replacingKey = null) }

    /** 검색에서 고른 음식을 뒤에 더한다. 이미 담긴 음식은 양과 순번을 지키려고 다시 더하지 않는다. 다시 담은 후보에도 순번을 붙이지 않는다 */
    fun onFoodsAdded(foods: List<Food>) {
        _uiState.update { state ->
            if (!canEdit(state)) return@update state.copy(isSearching = false, replacingKey = null)
            val existing = state.foods.mapNotNull { it.catalogId }.toSet()
            val added =
                foods.distinctBy { it.id }.filterNot { it.id in existing }.map { food ->
                    MealEntryFood(key = newKey(), catalogId = food.id, name = food.name, nutritionPer100g = food.per100g())
                }
            state.copy(foods = state.foods + added, isSearching = false, replacingKey = null)
        }
    }

    /**
     * 바꾸려던 후보 항목을 [food]로 바꾼다. 순번은 그대로 두어 서버가 "후보의 음식을 바꿨다"로 기록한다.
     * 사진 속 양은 그대로이므로 유효한 양 입력은 지키고, 없으면(목록 밖 후보) 100g으로 시작한다.
     */
    fun onFoodReplaced(food: Food) {
        _uiState.update { state ->
            val key = state.replacingKey
            if (!canEdit(state) || key == null) return@update state.copy(isSearching = false, replacingKey = null)
            state.copy(
                foods =
                    state.foods.map { item ->
                        if (item.key != key) {
                            item
                        } else {
                            item.copy(
                                catalogId = food.id,
                                name = food.name,
                                nutritionPer100g = food.per100g(),
                                gramsInput = item.gramsInput?.takeIf { validGrams(it) != null } ?: DEFAULT_GRAMS,
                            )
                        }
                    },
                isSearching = false,
                replacingKey = null,
            )
        }
    }

    /**
     * 뒤로 가기. 바로 나가도 되면 true다. 저장 중에는 응답을 기다리고, 검색 중이면 검색만 닫고,
     * 확인 중이면 사진과 음식이 저장되지 않는다는 것을 먼저 묻는다.
     */
    fun onBackRequested(): Boolean {
        val state = _uiState.value
        return when {
            state.isSaving -> false
            !state.isStarted || state.savedMeal != null -> true
            state.isSearching -> {
                onSearchClosed()
                false
            }
            else -> {
                _uiState.update { it.copy(showDiscardConfirm = true) }
                false
            }
        }
    }

    fun onDiscardDismissed() = _uiState.update { it.copy(showDiscardConfirm = false) }

    /** 같은 초안을 다시 보내면 같은 UUID·revision이라 서버가 같은 식사를 돌려준다. 초안을 고친 뒤에만 revision을 올린다 */
    fun save() {
        val current = _uiState.value
        if (!current.isStarted || current.isSaving || current.savedMeal != null) return
        if (current.directNameInput.isNotBlank()) onDirectFoodAdded()
        // 확인하는 사이 자정이 지났으면 오늘 날짜로 옮겨 시각 검증이 막게 한다. 서버는 오늘 식사만 받는다
        val now = koreaNow(clock)
        _uiState.update { it.copy(showErrors = true, saveError = null, mealDate = now.toLocalDate()) }
        val state = _uiState.value
        val recognitionId = state.recognitionId ?: return
        val draft = draftOf(state, now) ?: return
        if (draft != lastSubmittedDraft) {
            clientRevision++
            lastSubmittedDraft = draft
        }
        val input =
            MealSaveInput(
                clientUuid = clientUuid,
                clientRevision = clientRevision,
                eatenAt = draft.eatenAt.atOffset(KOREA_OFFSET).toString(),
                mealType = draft.mealType.name,
                items = draft.items,
                photoRecognitionId = recognitionId,
            )
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val saved = saveRepository.save(input)
                _uiState.update { it.copy(isSaving = false, savedMeal = saved, showDiscardConfirm = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                // 같은 순번에 다른 내용으로 판단됐으면 같은 순번으로는 계속 거절되므로, 다음 저장이 순번을 올리게 한다
                if (e.code == "MEAL_CLIENT_REVISION_CONFLICT") lastSubmittedDraft = null
                _uiState.update { it.copy(isSaving = false, saveError = e.toSaveError()) }
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, saveError = PhotoMealSaveError.OTHER) }
            }
        }
    }

    private fun draftOf(
        state: MealPhotoConfirmUiState,
        now: LocalDateTime,
    ): PhotoMealDraft? {
        val date = state.mealDate ?: return null
        val time = parseMealTime(state.timeInput) ?: return null
        val eatenAt = LocalDateTime.of(date, time)
        if (state.foods.isEmpty() || state.hasInvalidGrams || !validMealDateTime(eatenAt, now)) return null
        val items =
            state.foods.map { food ->
                if (food.catalogId == null) {
                    MealSaveItem(foodName = food.name, candidateRank = food.candidateRank)
                } else {
                    MealSaveItem(
                        foodId = food.catalogId,
                        grams = validGrams(food.gramsInput.orEmpty()),
                        candidateRank = food.candidateRank,
                    )
                }
            }
        return PhotoMealDraft(items, state.mealType, eatenAt)
    }

    private fun canEdit(state: MealPhotoConfirmUiState) = state.isStarted && !state.isSaving && state.savedMeal == null

    /** 확인 중이고 저장 응답을 기다리지 않을 때만 초안을 바꾼다 */
    private inline fun edit(crossinline change: (MealPhotoConfirmUiState) -> MealPhotoConfirmUiState) =
        _uiState.update { state -> if (canEdit(state)) change(state) else state }

    private fun newKey() = "photo-item:${nextKey++}"

    private companion object {
        val KOREA_OFFSET: ZoneOffset = ZoneOffset.ofHours(9)
        const val MAX_NAME_LENGTH = 50
        const val DEFAULT_GRAMS = "100"
    }
}

/** 서버에 보낸 초안. 같은 초안이면 같은 revision으로 다시 보낸다 */
private data class PhotoMealDraft(
    val items: List<MealSaveItem>,
    val mealType: MealType,
    val eatenAt: LocalDateTime,
)

/** 목록 음식 후보는 후보의 양과 100g당 영양으로, 목록 밖 후보는 이름만으로 담는다. 둘 다 순번을 지닌다 */
private fun RecognizedFood.toEntryFood(key: String): MealEntryFood =
    if (foodId == null) {
        MealEntryFood(key = key, catalogId = null, name = name, candidateRank = rank)
    } else {
        MealEntryFood(
            key = key,
            catalogId = foodId,
            name = name,
            nutritionPer100g = nutritionPer100g.toMealNutrition(),
            gramsInput = grams.toString(),
            candidateRank = rank,
        )
    }

private fun Nutrition.toMealNutrition() = MealNutrition(kcal, carbohydrateG, proteinG, fatG)

private fun Food.per100g() = MealNutrition(kcalPer100g, carbohydrateGPer100g, proteinGPer100g, fatGPer100g)

private fun ApiException.toSaveError(): PhotoMealSaveError =
    when (code) {
        ApiException.NETWORK -> PhotoMealSaveError.NETWORK
        "MEAL_EATEN_AT_OUT_OF_RANGE", "MEAL_PAST_DAY_LOCKED" -> PhotoMealSaveError.TIME
        "MEAL_PHOTO_RECOGNITION_CONFLICT" -> PhotoMealSaveError.ALREADY_SAVED
        "MEAL_ITEM_REQUIRED" -> PhotoMealSaveError.NO_ITEMS
        "INVALID_INPUT" -> PhotoMealSaveError.INVALID
        "MEMBER_NOT_ONBOARDED" -> PhotoMealSaveError.NOT_ONBOARDED
        else -> PhotoMealSaveError.OTHER
    }
