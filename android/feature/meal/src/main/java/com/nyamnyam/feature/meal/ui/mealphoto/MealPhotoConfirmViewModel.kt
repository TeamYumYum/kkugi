package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveItem
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.mealedit.KOREA
import com.nyamnyam.feature.meal.ui.mealedit.koreaNow
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealentry.MealFoodChoice
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.addedFood
import com.nyamnyam.feature.meal.ui.mealentry.currentMealTime
import com.nyamnyam.feature.meal.ui.mealentry.defaultMealType
import com.nyamnyam.feature.meal.ui.mealentry.formatMealTime
import com.nyamnyam.feature.meal.ui.mealentry.parseMealTime
import com.nyamnyam.feature.meal.ui.mealentry.replaceFood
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
 * 영역마다 1순위 후보로 음식 행 하나를 만든다. 행은 (영역 번호, 순번)을 들고 다닌다. 음식 시트에서 2·3순위를 고르면 그 순번으로,
 * 검색으로 바꾸면 순번을 지킨 채, 더한 음식은 둘 다 없이 보낸다. 뺀 영역은 보내지 않는다.
 * 서버가 이 값으로 원본 인식과 최종 결과를 잇고 수정 여부를 계산한다(Q-MEAL-17, S15P31E101-660).
 * 인식과 초안은 메모리에만 있다. 화면을 떠나거나 프로세스가 다시 만들어지면 사라지며, 기기에 쌓아 두거나 자동으로 다시 보내지 않는다(ADR-0023).
 *
 * @param mealRepository 오늘 먹은 칼로리와 목표를 읽어 M3의 목표 문장을 만든다. null이면 읽지 않는다(단위 테스트)
 */
@HiltViewModel
class MealPhotoConfirmViewModel internal constructor(
    private val saveRepository: MealSaveRepository,
    private val clock: Clock,
    private val mealRepository: MealRepository? = null,
) : ViewModel() {
    @Inject
    constructor(
        saveRepository: MealSaveRepository,
        mealRepository: MealRepository,
    ) : this(saveRepository, Clock.system(KOREA), mealRepository)

    private val _uiState = MutableStateFlow(MealPhotoConfirmUiState())
    val uiState: StateFlow<MealPhotoConfirmUiState> = _uiState.asStateFlow()
    private var clientUuid = UUID.randomUUID().toString()
    private var clientRevision = 0
    private var lastSubmittedDraft: PhotoMealDraft? = null

    /**
     * 응답을 받지 못한 저장이 있는지. 요청이 서버에 닿아 저장됐을 수 있다(S15P31E101-718).
     * 그 뒤 서버가 다른 오류로 답해도 앞선 요청은 저장됐을 수 있으므로, 저장에 성공해야만 지운다.
     */
    private var hasUnconfirmedSave = false
    private var nextKey = 0

    /** 인식 결과로 초안을 만든다. 같은 인식으로 다시 불리면(화면 회전 등) 고친 초안을 지키려고 무시한다. */
    fun start(recognition: MealPhotoRecognition) {
        if (_uiState.value.recognitionId == recognition.recognitionId) return
        val now = currentMealTime(clock)
        // 인식 하나에 식사 하나다. 서버가 UUID를 만들 때의 인식에 묶으므로 인식마다 새 UUID를 쓴다
        clientUuid = UUID.randomUUID().toString()
        clientRevision = 0
        lastSubmittedDraft = null
        hasUnconfirmedSave = false
        _uiState.value =
            MealPhotoConfirmUiState(
                recognitionId = recognition.recognitionId,
                recognized = recognition.recognized,
                regions = recognition.regions,
                foods =
                    recognition.regions.map {
                        it.candidates
                            .first()
                            .toEntryFood(newKey(), it.regionNo)
                    },
                mealType = defaultMealType(now.toLocalTime()),
                mealDate = now.toLocalDate(),
                timeInput = formatMealTime(now.toLocalTime()),
            )
        loadToday(recognition.recognitionId)
    }

    /** 오늘 이미 먹은 칼로리와 목표. 못 읽으면 목표 문장 없이 영양 문장만 보인다 */
    private fun loadToday(recognitionId: Long) {
        val repository = mealRepository ?: return
        val date = _uiState.value.mealDate ?: return
        viewModelScope.launch {
            try {
                val day = repository.loadDay(date)
                _uiState.update {
                    if (it.recognitionId == recognitionId) it.copy(todayKcal = day.total.kcal, targetKcal = day.targetKcal) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 목표 문장은 보조 정보다. 실패해도 저장은 그대로 할 수 있다
            }
        }
    }

    /** M4의 `적용`. 목록에 있는 음식만 양을 받는다 */
    fun onGramsChanged(
        key: String,
        input: String,
    ) = edit { state ->
        state.copy(foods = state.foods.map { if (it.key == key && it.catalogId != null) it.copy(gramsInput = input) else it })
    }

    /** 영역의 음식을 빼면 그 영역은 보내지 않는다. 서버는 고르지 않은 영역이 있으면 고친 식사로 본다 */
    fun onFoodRemoved(key: String) = edit { state -> state.copy(foods = state.foods.filterNot { it.key == key }) }

    fun onMealTypeChanged(mealType: MealType) = edit { it.copy(mealType = mealType) }

    fun onTimeChanged(time: String) = edit { it.copy(timeInput = time) }

    /** 끼니·시각 시트의 시각 입력이 오늘 00:00부터 지금까지인지 */
    fun isTimeValid(input: String): Boolean {
        val time = parseMealTime(input) ?: return false
        val now = koreaNow(clock)
        return validMealDateTime(LocalDateTime.of(now.toLocalDate(), time), now)
    }

    /** 음식을 더하려고 M5를 연다 */
    fun onSearchOpened() = edit { it.copy(isSearching = true, replacingKey = null) }

    /** 음식 시트의 `다른 음식 검색`. 그 행을 바꾸기 모드의 M5로 연다. 후보 항목은 검색으로 바꿔도 영역 번호와 순번을 지킨다 */
    fun onReplaceRequested(key: String) =
        edit { state -> if (state.foods.any { it.key == key }) state.copy(isSearching = true, replacingKey = key) else state }

    /**
     * 음식 시트의 `확인`. 시트에서 다른 후보를 골랐으면 그 후보의 음식, 영양, 순번으로 행을 바꾸고, 시트의 그램을 반영한다.
     */
    fun onFoodConfirmed(
        key: String,
        choice: MealFoodChoice,
    ) = edit { state ->
        val food = state.foods.firstOrNull { it.key == key } ?: return@edit state
        val regionNo = food.candidateRegionNo
        val candidate = choice.rank?.let { rank -> state.regionOf(food)?.candidates?.firstOrNull { it.rank == rank } }
        val base = if (candidate != null && regionNo != null) candidate.toEntryFood(key, regionNo) else food
        val confirmed = base.copy(gramsInput = if (base.catalogId == null) null else choice.grams?.toString() ?: base.gramsInput)
        state.copy(foods = state.foods.map { if (it.key == key) confirmed else it })
    }

    fun onSearchClosed() = _uiState.update { it.copy(isSearching = false, replacingKey = null) }

    /** M5에서 고른 음식을 뒤에 더한다. 이미 담긴 음식은 양과 순번을 지키려고 다시 더하지 않는다. 다시 담은 후보에도 순번을 붙이지 않는다 */
    fun onFoodAdded(
        food: Food,
        grams: Int = 100,
    ) {
        _uiState.update { state ->
            val closed = state.copy(isSearching = false, replacingKey = null)
            if (!canEdit(state) || state.foods.any { it.catalogId == food.id }) {
                closed
            } else {
                closed.copy(foods = state.foods + addedFood(newKey(), food, grams))
            }
        }
    }

    /**
     * 바꾸려던 항목을 [food]로 바꾼다. 순번은 그대로 두어 서버가 "후보의 음식을 바꿨다"로 기록한다.
     * 사진 속 양은 그대로이므로 유효한 양 입력은 지키고, 없으면(목록 밖 후보) 100g으로 시작한다.
     */
    fun onFoodReplaced(food: Food) {
        _uiState.update { state ->
            val key = state.replacingKey
            val closed = state.copy(isSearching = false, replacingKey = null)
            if (!canEdit(state) || key == null) {
                closed
            } else {
                closed.copy(foods = state.foods.map { if (it.key == key) replaceFood(it, food) else it })
            }
        }
    }

    /**
     * 뒤로 가기. 바로 나가도 되면 true다. 저장 중에는 응답을 기다리고, 검색 중이면 검색만 닫는다.
     * 응답을 받지 못한 저장이 있으면 이미 저장됐을 수 있다고 묻는다(S15P31E101-718). 그 밖에는 묻지 않고 바로 나간다.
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

    /** 같은 초안을 다시 보내면 같은 UUID·revision이라 서버가 같은 식사를 돌려준다. 초안을 고친 뒤에만 revision을 올린다 */
    fun save() {
        val current = _uiState.value
        if (!current.isStarted || current.isSaving || current.savedMeal != null) return
        // 확인하는 사이 자정이 지났으면 오늘 날짜로 옮겨 시각 검증이 막게 한다. 서버는 오늘 식사만 받는다
        val now = koreaNow(clock)
        _uiState.update { it.copy(showErrors = true, saveError = null, mealDate = now.toLocalDate()) }
        val state = _uiState.value
        val recognitionId = state.recognitionId ?: return
        val draft =
            draftOf(state, now) ?: run {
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
                eatenAt = draft.eatenAt.atOffset(KOREA_OFFSET).toString(),
                mealType = draft.mealType.name,
                items = draft.items,
                photoRecognitionId = recognitionId,
            )
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val saved = saveRepository.save(input)
                hasUnconfirmedSave = false
                _uiState.update { it.copy(isSaving = false, savedMeal = saved) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.code == ApiException.NETWORK) hasUnconfirmedSave = true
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
                    MealSaveItem(
                        foodName = food.name,
                        candidateRegionNo = food.candidateRegionNo,
                        candidateRank = food.candidateRank,
                    )
                } else {
                    MealSaveItem(
                        foodId = food.catalogId,
                        grams = food.grams,
                        candidateRegionNo = food.candidateRegionNo,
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
    }
}

/** 서버에 보낸 초안. 같은 초안이면 같은 revision으로 다시 보낸다 */
private data class PhotoMealDraft(
    val items: List<MealSaveItem>,
    val mealType: MealType,
    val eatenAt: LocalDateTime,
)

/** 보내기 전에 막힌 초안의 까닭. 저장 버튼이 아무 반응 없이 끝나지 않게 한다 */
private fun localErrorOf(state: MealPhotoConfirmUiState): PhotoMealSaveError =
    when {
        state.foods.isEmpty() -> PhotoMealSaveError.NO_ITEMS
        state.hasInvalidGrams -> PhotoMealSaveError.INVALID
        else -> PhotoMealSaveError.TIME
    }

/** 목록 음식 후보는 후보의 양(1인분 기준 중량)과 100g당 영양으로, 목록 밖 후보는 이름만으로 담는다. 둘 다 영역 번호와 순번을 지닌다 */
private fun RecognizedFood.toEntryFood(
    key: String,
    regionNo: Int,
): MealEntryFood =
    if (foodId == null) {
        MealEntryFood(key = key, catalogId = null, name = name, candidateRegionNo = regionNo, candidateRank = rank)
    } else {
        MealEntryFood(
            key = key,
            catalogId = foodId,
            name = name,
            nutritionPer100g = nutritionPer100g.toMealNutrition(),
            gramsInput = grams.toString(),
            candidateRegionNo = regionNo,
            candidateRank = rank,
            baseGrams = grams,
        )
    }

private fun Nutrition.toMealNutrition() = MealNutrition(kcal, carbohydrateG, proteinG, fatG)

private fun ApiException.toSaveError(): PhotoMealSaveError =
    when (code) {
        ApiException.NETWORK -> PhotoMealSaveError.NETWORK
        "MEAL_EATEN_AT_OUT_OF_RANGE", "MEAL_PAST_DAY_LOCKED" -> PhotoMealSaveError.TIME
        "MEAL_PHOTO_RECOGNITION_CONFLICT" -> PhotoMealSaveError.ALREADY_SAVED
        "MEAL_ALREADY_DELETED" -> PhotoMealSaveError.DELETED
        "MEAL_ITEM_REQUIRED" -> PhotoMealSaveError.NO_ITEMS
        "INVALID_INPUT" -> PhotoMealSaveError.INVALID
        "MEMBER_NOT_ONBOARDED" -> PhotoMealSaveError.NOT_ONBOARDED
        else -> PhotoMealSaveError.OTHER
    }
