package com.nyamnyam.feature.meal.ui.mealedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.meal.data.MealDetailRepository
import com.nyamnyam.feature.meal.data.MealMutationRepository
import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.MealVersionConflictException
import com.nyamnyam.feature.meal.data.model.EditableMeal
import com.nyamnyam.feature.meal.data.model.EditableMealItem
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.MealChangeInput
import com.nyamnyam.feature.meal.data.model.MealChangeItem
import com.nyamnyam.feature.meal.data.model.RecognitionCandidate
import com.nyamnyam.feature.meal.ui.mealentry.MealCandidateOption
import com.nyamnyam.feature.meal.ui.mealentry.MealFoodChoice
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.formatMealTime
import com.nyamnyam.feature.meal.ui.mealentry.nutritionPer100g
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
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject

/**
 * 저장한 오늘 식사의 수정(REQ-MEAL-09). 서버의 식사를 읽어 초안을 만들고, 저장하면 `PATCH`로 음식 전체를 바꾼다.
 * 오늘인지는 다시 보일 때와 저장 직전마다 한국 시간으로 확인하고, 최종 판단은 서버 오류 코드를 따른다.
 * 실패하면 초안을 두고 안내만 하며, 자동으로 다시 보내거나 기기에 쌓아 두지 않는다(ADR-0023).
 * 만들기 흐름(`MealEntryViewModel`)과 상태를 나누지 않는다.
 *
 * 저장은 조건부 쓰기다(meal.md 7장). 불러온 식사의 `version`을 `If-Match`로 보내고, 저장을 누른 의도마다 `Idempotency-Key`를 하나 만든다.
 * 응답을 받지 못해 같은 내용을 다시 누르면 같은 키를 다시 보내, 이미 적용됐으면 서버가 처음 응답을 돌려준다. 그사이 다른 기기가 식사를
 * 바꿨으면(`MEAL_VERSION_CONFLICT`) 덮어쓰지 않고 최신 식사로 초안을 바꾼 뒤 안내한다.
 *
 * @param detailRepository 사진과 인식 후보(인분 기준 중량)를 읽는다. 못 읽어도 고칠 수 있다. null이면 읽지 않는다(단위 테스트)
 * @param mealRepository 오늘 먹은 칼로리와 목표를 읽어 목표 문장을 만든다. null이면 읽지 않는다(단위 테스트)
 * @param newIdempotencyKey 저장 의도 하나의 `Idempotency-Key`를 만든다. 기본은 무작위 UUID다
 */
@HiltViewModel
class MealEditViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: MealMutationRepository,
    private val clock: Clock,
    private val detailRepository: MealDetailRepository? = null,
    private val mealRepository: MealRepository? = null,
    private val newIdempotencyKey: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: MealMutationRepository,
        detailRepository: MealDetailRepository,
        mealRepository: MealRepository,
    ) : this(savedStateHandle, repository, Clock.system(KOREA), detailRepository, mealRepository)

    private val mealId: Long = checkNotNull(savedStateHandle.get<Long>(MealEditNavigation.ARG_MEAL_ID)) { "식사 ID가 없다" }
    private val _uiState = MutableStateFlow(MealEditUiState())
    val uiState: StateFlow<MealEditUiState> = _uiState.asStateFlow()
    private var loaded: LoadedMeal? = null

    /** 응답을 받지 못한 마지막 저장. 같은 버전에서 같은 내용을 다시 저장하면 이 키를 다시 쓴다. 메모리에만 둔다(ADR-0023) */
    private var pendingSave: PendingSave? = null

    /**
     * 불러온 식사의 목록 음식을 음식 ID별로 남긴 것. 같은 ID가 여럿이면 처음 것이다. 서버도 수정할 때 기존 ID는 이 저장 당시 이름과
     * 영양을 쓰므로(MealMutationWriter), 빼었다가 검색으로 다시 담은 원래 음식은 현재 목록의 100g당 값 대신 이 값으로 계산한다. 메모리에만 둔다.
     */
    private var originalItems: Map<Long, EditableMealItem> = emptyMap()

    /** 불러온 항목의 키별 음식 ID. 인분 기준 중량은 항목이 처음 음식 그대로일 때만 붙인다 */
    private var originalFoodIds: Map<String, Long?> = emptyMap()

    /** 인식 후보 (영역 번호, 순번)별 추정 양(인분의 기준 중량). 상세를 읽지 못했으면 비어 있다 */
    private var candidateGrams: Map<Pair<Int, Int>, Int> = emptyMap()

    /** 인식 후보 (영역 번호, 순번)별 원본 후보. 음식 시트에서 후보를 고르면 이 값으로 항목을 바꾼다. 상세를 읽지 못했으면 비어 있다 */
    private var candidates: Map<Pair<Int, Int>, RecognitionCandidate> = emptyMap()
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

    /** M4 `적용`. 목록에 있는 음식만 양을 받는다 */
    fun onGramsChanged(
        key: String,
        input: String,
    ) = edit { state ->
        state.copy(items = state.items.map { if (it.key == key && !it.isDirect) it.copy(gramsInput = input) else it })
    }

    fun onFoodRemoved(key: String) = edit { state -> state.copy(items = state.items.filterNot { it.key == key }) }

    fun onMealTypeChanged(mealType: MealType) = edit { it.copy(mealType = mealType) }

    fun onTimeChanged(time: String) = edit { it.copy(timeInput = time) }

    /** 끼니·시각 시트의 시각 입력이 식사 날짜의 00:00부터 지금까지인지 */
    fun isTimeValid(input: String): Boolean {
        val date = _uiState.value.mealDate ?: return false
        val time = parseMealTime(input) ?: return false
        return validMealDateTime(LocalDateTime.of(date, time), koreaNow(clock))
    }

    /** 음식을 더하려고 M5를 연다 */
    fun onSearchOpened() = edit { it.copy(isSearching = true, replacingKey = null) }

    /**
     * 음식 시트의 `확인`. 시트에서 다른 후보를 골랐으면 그 후보의 음식과 순번으로 항목을 바꾸고, 시트의 그램을 반영한다.
     * 원래 있던 음식의 후보를 고르면 서버처럼 저장 당시 이름과 영양으로 계산한다.
     */
    fun onFoodConfirmed(
        key: String,
        choice: MealFoodChoice,
    ) = edit { state ->
        val item = state.items.firstOrNull { it.key == key } ?: return@edit state
        val regionNo = item.candidateRegionNo
        val candidate = choice.rank?.let { rank -> regionNo?.let { candidates[it to rank] } }
        val base = if (candidate != null) chosen(item, candidate) else item
        val confirmed = if (base.isDirect) base else base.copy(gramsInput = choice.grams?.toString() ?: base.gramsInput)
        state.copy(items = state.items.map { if (it.key == key) confirmed else it })
    }

    /** 음식 시트의 `다른 음식 검색`. 이 항목을 다른 음식으로 바꾸려고 M5를 연다 */
    fun onReplaceRequested(key: String) =
        edit { state -> if (state.items.any { it.key == key }) state.copy(isSearching = true, replacingKey = key) else state }

    fun onSearchClosed() = _uiState.update { it.copy(isSearching = false, replacingKey = null) }

    /**
     * 검색에서 고른 음식을 뒤에 더한다. 이미 담긴 음식은 기존 양과 후보 순번을 지키려고 다시 더하지 않는다.
     * 빼었다가 다시 담은 음식은 저장 당시 영양을 쓴다. 양은 새로 고른 값을 쓰고, 지정하지 않았으면 기존 양을 되살린다.
     */
    fun onFoodAdded(
        food: Food,
        grams: Int,
    ) = onFoodsAdded(listOf(food), grams)

    fun onFoodsAdded(
        foods: List<Food>,
        grams: Int? = null,
    ) {
        _uiState.update { state ->
            val closed = state.copy(isSearching = false, replacingKey = null)
            if (!canEdit(state)) return@update closed
            val existing = state.items.mapNotNull { it.foodId }.toSet()
            val added =
                foods.distinctBy { it.id }.filterNot { it.id in existing }.map { food ->
                    val original = originalItems[food.id]
                    if (original != null) {
                        // 원래 있던 음식을 다시 담았다. 서버는 저장 당시 스냅숏으로 계산하므로 그 영양을 되살린다. 양을 새로 정했으면 그 값을 쓴다.
                        // 후보 순번은 회원이 직접 다시 담은 것이므로 붙이지 않는다
                        MealEditItem(
                            key = newKey(),
                            foodId = food.id,
                            name = original.foodName,
                            gramsInput = grams?.toString() ?: original.grams?.toString() ?: DEFAULT_GRAMS,
                            nutritionPer100g = original.savedPer100g() ?: food.nutritionPer100g(),
                        )
                    } else {
                        MealEditItem(
                            key = newKey(),
                            foodId = food.id,
                            name = food.name,
                            gramsInput = grams?.toString() ?: DEFAULT_GRAMS,
                            nutritionPer100g = food.nutritionPer100g(),
                        )
                    }
                }
            closed.copy(items = state.items + added)
        }
    }

    /**
     * 바꾸려던 항목을 [food]로 바꾼다. 키와 후보 순번은 그대로 두어 서버가 "후보의 음식을 바꿨다"로 기록하고, 먹은 양은 지킨다.
     * 원래 있던 음식으로 바꾸면 저장 당시 이름과 영양으로 계산한다. 새 음식의 1인분 중량은 계약에 없어 기준 중량을 지운다.
     */
    fun onFoodReplaced(food: Food) =
        _uiState.update { state ->
            val key = state.replacingKey
            val closed = state.copy(isSearching = false, replacingKey = null)
            if (!canEdit(state) || key == null) {
                closed
            } else {
                closed.copy(items = state.items.map { if (it.key == key) replaced(it, food) else it })
            }
        }

    /** 뒤로 가기. 바로 나가도 되면 true다. 저장 응답을 기다리는 동안은 나가지 않고, 검색 중이면 검색만 닫는다 */
    fun onBackRequested(): Boolean {
        val state = _uiState.value
        return when {
            state.isSaving -> false
            state.isSearching -> {
                onSearchClosed()
                false
            }
            else -> true
        }
    }

    fun save() {
        val current = _uiState.value
        if (current.status != MealEditStatus.EDITING || current.isSaving || current.saved) return
        _uiState.update { it.copy(saveError = null) }
        if (!isToday()) {
            lock()
            return
        }
        val state = _uiState.value
        val input =
            changeInputOf(state) ?: run {
                _uiState.update { it.copy(saveError = localErrorOf(it)) }
                return
            }
        val base = loaded ?: return
        val attempt =
            pendingSave?.takeIf { it.input == input && it.version == base.version }
                ?: PendingSave(input, base.version, newIdempotencyKey())
        pendingSave = attempt
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val version = repository.change(mealId, attempt.version, input, attempt.key)
                pendingSave = null
                loaded = base.copy(version = version)
                _uiState.update { it.copy(isSaving = false, saved = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = e.toMealMutationFailure()
                if (!failure.keepsIdempotencyKey) pendingSave = null
                _uiState.update { it.copy(isSaving = false) }
                when (failure) {
                    MealMutationFailure.LOCKED -> lock()
                    MealMutationFailure.GONE -> _uiState.update { it.copy(status = MealEditStatus.GONE) }
                    MealMutationFailure.VERSION_CONFLICT -> {
                        // 회원의 초안으로 덮어쓰지 않는다. 최신 식사를 보여 주고 회원이 다시 고쳐 저장하게 한다
                        (e as? MealVersionConflictException)?.latest?.let { latest -> show(latest) }
                        _uiState.update { it.copy(saveError = failure.message("저장")) }
                    }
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
                        MealChangeItem(
                            foodName = item.name,
                            candidateRegionNo = item.candidateRegionNo,
                            candidateRank = item.candidateRank,
                        )
                    } else {
                        MealChangeItem(
                            foodId = item.foodId,
                            grams = validGrams(item.gramsInput.orEmpty()),
                            candidateRegionNo = item.candidateRegionNo,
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
                show(repository.load(mealId))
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

    /** 서버에서 읽은 [meal]로 초안을 새로 만든다. 처음 불러올 때와 버전 충돌로 최신 식사를 받았을 때 쓴다 */
    private fun show(meal: EditableMeal) {
        loaded = LoadedMeal(meal.id, meal.eatenAt, meal.version)
        originalItems = buildMap { meal.items.forEach { item -> item.foodId?.let { id -> putIfAbsent(id, item) } } }
        val today = koreaNow(clock).toLocalDate()
        val isToday = meal.eatenAt.toLocalDate() == today
        _uiState.update {
            draftOf(meal).let { draft ->
                draft.copy(
                    status = if (isToday) MealEditStatus.EDITING else MealEditStatus.LOCKED,
                    original = draft.snapshot(),
                )
            }
        }
        originalFoodIds = _uiState.value.items.associate { it.key to it.foodId }
        if (isToday) {
            loadDetail()
            loadToday(today)
        }
    }

    /**
     * 사진과 인식 후보를 식사 상세에서 읽는다. 후보의 추정 양을 처음 음식 그대로인 항목의 인분 기준 중량으로 붙인다.
     * 보조 정보라 실패해도 안내하지 않는다. 사진이 있는데 받지 못하면 같은 크기의 모눈 바탕만 보인다.
     */
    private fun loadDetail() {
        val details = detailRepository ?: return
        viewModelScope.launch {
            val detail =
                try {
                    details.loadMeal(mealId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@launch
                }
            val photo = detail.photo
            val recognized = photo?.candidates.orEmpty()
            candidateGrams =
                buildMap {
                    recognized.forEach { candidate ->
                        candidate.grams?.let { grams -> put(candidate.regionNo to candidate.rank, grams) }
                    }
                }
            candidates = recognized.associateBy { it.regionNo to it.rank }
            _uiState.update { state ->
                state.copy(
                    items = state.items.map { it.copy(baseGrams = it.baseGrams ?: baseGramsOf(it.key, it.foodId, it.candidate)) },
                    photo = photo?.let { MealEditPhoto() },
                    candidateOptions = recognized.groupBy({ it.regionNo }, ::optionOf),
                )
            }
            val url = photo?.photoUrl ?: return@launch
            try {
                val bytes = details.loadPhoto(mealId, url)
                _uiState.update { it.copy(photo = MealEditPhoto(bytes)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 사진은 보조 정보다. 모눈 바탕을 그대로 둔다
            }
        }
    }

    /** 오늘 먹은 칼로리에서 이 식사를 뺀 값과 목표. 목록에서 이 식사를 찾지 못하면 계산하지 않아 영양 문장만 보인다 */
    private fun loadToday(date: LocalDate) {
        val meals = mealRepository ?: return
        viewModelScope.launch {
            try {
                val day = meals.loadDay(date)
                val mine = day.meals.firstOrNull { it.id == mealId } ?: return@launch
                _uiState.update { it.copy(todayKcalWithoutMeal = day.total.kcal - mine.nutrition.kcal, targetKcal = day.targetKcal) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 목표 문장은 보조 정보다. 실패해도 고칠 수 있다
            }
        }
    }

    /** 처음 불러온 항목이 처음 음식 그대로이고 인식 후보에서 왔으면 그 후보의 추정 양 */
    private fun baseGramsOf(
        key: String,
        foodId: Long?,
        candidate: Pair<Int, Int>?,
    ): Int? {
        if (foodId == null || candidate == null || originalFoodIds[key] != foodId) return null
        return candidateGrams[candidate]
    }

    private fun replaced(
        item: MealEditItem,
        food: Food,
    ): MealEditItem {
        if (item.foodId == food.id) return item
        val original = originalItems[food.id]
        val grams = validGrams(item.gramsInput.orEmpty())?.toString() ?: original?.grams?.toString() ?: DEFAULT_GRAMS
        return item.copy(
            foodId = food.id,
            name = original?.foodName ?: food.name,
            gramsInput = grams,
            nutritionPer100g = original?.savedPer100g() ?: food.nutritionPer100g(),
            baseGrams = baseGramsOf(item.key, food.id, item.candidate),
        )
    }

    /** 음식 시트의 후보 한 줄. 원래 있던 음식이면 저장 당시 100g당 영양으로 보인다 */
    private fun optionOf(candidate: RecognitionCandidate): MealCandidateOption {
        val foodId = candidate.foodId
        return MealCandidateOption(
            rank = candidate.rank,
            name = candidate.name,
            catalogId = foodId,
            nutritionPer100g = foodId?.let { per100gOf(it, candidate) } ?: MealNutrition.ZERO,
            grams = candidate.grams.takeIf { foodId != null },
        )
    }

    /** [item]을 시트에서 고른 [candidate]로 바꾼다. 키와 영역 번호는 그대로 두고 순번을 바꾼다. 양은 그 후보의 추정 양이다 */
    private fun chosen(
        item: MealEditItem,
        candidate: RecognitionCandidate,
    ): MealEditItem {
        val foodId =
            candidate.foodId ?: return item.copy(
                foodId = null,
                name = candidate.name,
                candidateRank = candidate.rank,
                gramsInput = null,
                nutritionPer100g = null,
                baseGrams = null,
            )
        return item.copy(
            foodId = foodId,
            name = originalItems[foodId]?.foodName ?: candidate.name,
            candidateRank = candidate.rank,
            gramsInput = candidate.grams?.toString() ?: DEFAULT_GRAMS,
            nutritionPer100g = per100gOf(foodId, candidate),
            baseGrams = candidate.grams,
        )
    }

    private fun per100gOf(
        foodId: Long,
        candidate: RecognitionCandidate,
    ): MealNutrition =
        originalItems[foodId]?.savedPer100g()
            ?: candidate.nutritionPer100g?.let { MealNutrition(it.kcal, it.carbohydrateG, it.proteinG, it.fatG) }
            ?: MealNutrition.ZERO

    private fun draftOf(meal: EditableMeal) =
        MealEditUiState(
            items =
                meal.items.map { item ->
                    MealEditItem(
                        key = newKey(),
                        foodId = item.foodId,
                        name = item.foodName,
                        candidateRegionNo = item.candidateRegionNo,
                        candidateRank = item.candidateRank,
                        gramsInput = item.grams?.toString(),
                        nutritionPer100g = if (item.foodId == null) null else item.savedPer100g() ?: MealNutrition.ZERO,
                    )
                },
            mealType = MealType.entries.firstOrNull { it.name == meal.mealType } ?: MealType.SNACK,
            mealDate = meal.eatenAt.toLocalDate(),
            timeInput = formatMealTime(meal.eatenAt.toLocalTime()),
        )

    private fun isToday(): Boolean = _uiState.value.mealDate == koreaNow(clock).toLocalDate()

    /** 고치지 못하게 바꾼다. 초안은 지우지 않는다 */
    private fun lock() =
        _uiState.update { it.copy(status = MealEditStatus.LOCKED, isSearching = false, replacingKey = null, saveError = null) }

    private fun canEdit(state: MealEditUiState) = state.status == MealEditStatus.EDITING && !state.isSaving && !state.saved

    /** 고치는 중이고 저장 응답을 기다리지 않을 때만 초안을 바꾼다 */
    private inline fun edit(crossinline change: (MealEditUiState) -> MealEditUiState) =
        _uiState.update { state -> if (canEdit(state)) change(state) else state }

    private fun newKey() = "item:${nextKey++}"

    private companion object {
        val KOREA_OFFSET: ZoneOffset = ZoneOffset.ofHours(9)
        const val DEFAULT_GRAMS = "100"
    }
}

/** 보내기 전에 막힌 초안의 까닭. `저장하기`가 아무 반응 없이 끝나지 않게 한다 */
private fun localErrorOf(state: MealEditUiState): String =
    when {
        state.items.isEmpty() -> MealMutationFailure.NO_ITEMS.message("저장")
        state.hasInvalidGrams -> "먹은 양을 1g에서 5,000g 사이로 정해 주세요."
        else -> MealMutationFailure.TIME.message("저장")
    }

/**
 * 저장 당시 영양을 저장 당시 양으로 나눈 100g당 값. 같은 양이면 저장 당시 값과 같게 나오도록 소수 8자리까지 둔다.
 * 영양이나 양이 없으면 null이다.
 */
private fun EditableMealItem.savedPer100g(): MealNutrition? {
    val saved = nutrition ?: return null
    val savedGrams = grams?.takeIf { it > 0 } ?: return null
    val divisor = BigDecimal(savedGrams)

    fun per100g(value: BigDecimal) = value.multiply(HUNDRED).divide(divisor, PER_100G_SCALE, RoundingMode.HALF_UP)
    return MealNutrition(per100g(saved.kcal), per100g(saved.carbohydrateG), per100g(saved.proteinG), per100g(saved.fatG))
}

private val HUNDRED = BigDecimal(100)
private const val PER_100G_SCALE = 8

/**
 * 응답을 받지 못한 저장 시도. 같은 [version]에서 같은 [input]을 다시 보내면 같은 [key]를 쓴다.
 *
 * @property key 이 저장 의도의 `Idempotency-Key`
 */
private data class PendingSave(
    val input: MealChangeInput,
    val version: Long,
    val key: String,
)
