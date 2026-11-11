package com.nyamnyam.feature.meal.ui.mealhome

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealDetailRepository
import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.model.DailyMeals
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import javax.inject.Inject

/**
 * 식단 탭 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 *
 * 만들어질 때 고른 날짜를 한 번 불러오고, 화면이 다시 보일 때([onResumed]) 다시 불러온다. 식사를 저장하고 돌아오면 새 기록이 보인다(D5).
 * 날짜를 바꾸면 진행 중인 요청을 취소하고, 결과를 반영하기 전에 지금 고른 날짜인지 다시 본다. 늦게 온 다른 날짜의 응답은 버린다(D4).
 * 고른 날짜만 [SavedStateHandle]에 남기고 식사는 메모리에만 둔다(D8, ADR-0023).
 *
 * @param clock 현재 시각. 오늘은 기기 시계를 한국 시간 날짜로 바꿔 정한다(REQ-NF-06). 테스트가 고정한다
 */
@HiltViewModel
class MealHomeViewModel internal constructor(
    private val repository: MealRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
    private val photoRepository: MealDetailRepository? = null,
) : ViewModel() {
    @Inject
    constructor(
        repository: MealRepository,
        savedStateHandle: SavedStateHandle,
        photoRepository: MealDetailRepository,
    ) : this(repository, savedStateHandle, Clock.systemUTC(), photoRepository)

    private val _uiState: MutableStateFlow<MealHomeUiState>
    val uiState: StateFlow<MealHomeUiState>

    private var loadJob: Job? = null

    /** 식사 ID별 진행 중인 사진 받기. 같은 식사를 두 번 받지 않는다 */
    private val thumbnailJobs = mutableMapOf<Long, Job>()

    /** 만들어진 직후의 첫 RESUME은 [init]의 첫 불러오기와 겹치므로 건너뛴다 */
    private var resumedOnce = false

    init {
        val today = today()
        val restored = savedStateHandle.get<String>(KEY_SELECTED_DATE)?.toLocalDateOrNull()?.takeIf { it <= today }
        _uiState = MutableStateFlow(MealHomeUiState(today = today, now = now(), selectedDate = restored ?: today))
        uiState = _uiState.asStateFlow()
        load()
    }

    /** 화면이 다시 보인다(RESUMED). 자정이 지났을 수 있어 오늘과 지금 시각을 다시 정하고, 고른 날짜를 다시 불러온다 */
    fun onResumed() {
        if (!resumedOnce) {
            resumedOnce = true
            return
        }
        _uiState.update { it.copy(today = today(), now = now()) }
        load()
    }

    /** 날짜 띠에서 날짜를 골랐다. 오늘 뒤의 날짜와 지금 보는 날짜는 무시한다 */
    fun onDateSelected(date: LocalDate) {
        val state = _uiState.value
        if (date > state.today || date == state.selectedDate) return
        savedStateHandle[KEY_SELECTED_DATE] = date.toString()
        // 다른 날짜의 사진은 더 받지도 들고 있지도 않는다. 바이트가 원본이라 날짜를 오갈수록 메모리가 쌓인다
        thumbnailJobs.values.forEach { it.cancel() }
        thumbnailJobs.clear()
        _uiState.update { it.copy(selectedDate = date, thumbnails = emptyMap()) }
        load()
    }

    /** 요일 띠를 오른쪽으로 밀었다. 이전 주의 같은 요일로 간다 */
    fun onPreviousWeek() {
        onDateSelected(_uiState.value.selectedDate.minusWeeks(1))
    }

    /** 요일 띠를 왼쪽으로 밀었다. 다음 주의 같은 요일로 가되 오늘을 넘지 않는다. 오늘이 든 주에서는 무시한다 */
    fun onNextWeek() {
        val state = _uiState.value
        if (!state.canGoNextWeek) return
        onDateSelected(minOf(state.selectedDate.plusWeeks(1), state.today))
    }

    /** 처음 불러오기 실패의 "다시 시도" */
    fun onRetry() {
        load()
    }

    /**
     * 고른 날짜를 불러온다. 그 날짜의 값이 이미 보이면 그대로 둔 채 뒤에서 불러오고, 아니면 값을 지우고 불러오는 중으로 둔다.
     * 실패하면 보이는 값이 없을 때만 실패 상태로 바꾸고, 값이 있으면 그대로 둔다(D6).
     * 결과가 연결 실패인지에 따라 [MealHomeUiState.isOffline]을 정한다. 다시 불러와 연결되면 풀린다(플랜 S15P31E101-402 D1).
     */
    private fun load() {
        loadJob?.cancel()
        val date = _uiState.value.selectedDate
        _uiState.update { state ->
            if (state.day?.date == date) state else state.copy(day = null, isLoading = true, failure = null)
        }
        loadJob =
            viewModelScope.launch {
                val result = fetch(date)
                // 취소가 늦어 결과가 왔더라도, 그사이 다른 날짜를 골랐으면 버린다(D4)
                if (_uiState.value.selectedDate != date) return@launch
                when (result) {
                    is Fetch.Loaded -> {
                        _uiState.update { it.copy(day = result.day, isLoading = false, failure = null, isOffline = false) }
                        loadThumbnails(result.day)
                    }
                    is Fetch.Failed -> {
                        val offline = result.reason == MealHomeFailure.NETWORK
                        if (_uiState.value.day == null) {
                            _uiState.update { it.copy(isLoading = false, failure = result.reason, isOffline = offline) }
                        } else {
                            _uiState.update { it.copy(isOffline = offline) }
                        }
                    }
                }
            }
    }

    /**
     * 목록 사진을 받는다. 이미 받았거나 받는 중인 식사는 건너뛴다. 실패하면(주소 만료 포함) 기본 칸으로 두고,
     * 화면이 다시 보여 목록을 다시 불러오면 새 주소로 다시 시도한다.
     */
    private fun loadThumbnails(day: DailyMeals) {
        val photos = photoRepository ?: return
        // 다시 불러오는 사이 지워진 식사의 사진은 버린다
        val ids = day.meals.map { it.id }.toSet()
        thumbnailJobs.keys.filterNot { it in ids }.forEach { id -> thumbnailJobs.remove(id)?.cancel() }
        _uiState.update { it.copy(thumbnails = it.thumbnails.filterKeys { id -> id in ids }) }
        day.meals.forEach { meal ->
            val url = meal.photoUrl ?: return@forEach
            if (meal.id in _uiState.value.thumbnails || thumbnailJobs[meal.id]?.isActive == true) return@forEach
            thumbnailJobs[meal.id] =
                viewModelScope.launch {
                    try {
                        val bytes = photos.loadPhoto(url)
                        _uiState.update { state ->
                            // 받는 사이 날짜가 바뀌었으면 버린다
                            if (state.day?.meals?.any { it.id == meal.id } == true) {
                                state.copy(thumbnails = state.thumbnails + (meal.id to bytes))
                            } else {
                                state
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 사진은 보조 정보라 실패를 알리지 않고 기본 칸을 둔다
                    }
                }
        }
    }

    private suspend fun fetch(date: LocalDate): Fetch =
        try {
            Fetch.Loaded(repository.loadDay(date))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            Fetch.Failed(if (e.code == ApiException.NETWORK) MealHomeFailure.NETWORK else MealHomeFailure.OTHER)
        } catch (e: Exception) {
            Fetch.Failed(MealHomeFailure.OTHER)
        }

    private fun today(): LocalDate = clock.instant().atZone(KOREA).toLocalDate()

    private fun now(): LocalTime = clock.instant().atZone(KOREA).toLocalTime()

    private fun String.toLocalDateOrNull(): LocalDate? =
        try {
            LocalDate.parse(this)
        } catch (e: DateTimeParseException) {
            null
        }

    /** 하루 불러오기의 결과 */
    private sealed interface Fetch {
        data class Loaded(
            val day: DailyMeals,
        ) : Fetch

        data class Failed(
            val reason: MealHomeFailure,
        ) : Fetch
    }

    private companion object {
        val KOREA: ZoneId = ZoneId.of("Asia/Seoul")
        const val KEY_SELECTED_DATE = "selectedDate"
    }
}
