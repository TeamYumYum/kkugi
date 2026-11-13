package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.ExerciseDay
import com.nyamnyam.feature.workout.data.ExerciseHistoryRepository
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.clientIdOf
import com.nyamnyam.feature.workout.data.exerciseDays
import com.nyamnyam.feature.workout.data.exercisePicks
import com.nyamnyam.feature.workout.data.latestRecordOf
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.ExerciseHistory
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.shownFor
import com.nyamnyam.feature.workout.data.showsOneRepMax
import com.nyamnyam.feature.workout.data.showsPr
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

/** 변화(W54·W55)와 현재 PR(W56) */
enum class StatsTab { CHANGE, PR }

/** 최고 무게 선 그래프(W54)와 볼륨 막대 그래프(W55) */
enum class StatsMetric { MAX_WEIGHT, VOLUME }

/** 현재 PR 조회. 무게와 횟수로 기록하는 운동만 부르고, 보조 무게 운동은 부르지 않는다 */
data class StatsPrs(
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    val records: List<PersonalRecordResponse> = emptyList(),
)

/**
 * [ExerciseStatsScreen]의 상태(화면 설계 2 W54-W57).
 *
 * @property weightType 무게 의미(D25·D26). 맨몸 추가는 PR 무게를 "+10kg"·"맨몸"으로 적고 추정 최대 1회를 빼며, 보조 무게는 PR 대신 이유를 보인다
 * @property days 운동한 날들. 오래된 날부터다
 * @property selectedIndex 그래프에서 고른 날. null이면 가장 최근 날이다
 * @property newRecordSessionId 가장 최근 기록에서 새 PR을 세웠으면 그 서버 세션 ID. 그 기록의 PR 줄에 "새 기록"을 붙인다
 * @property serverChecked 서버 기록을 함께 셌는가
 */
data class ExerciseStatsUiState(
    val exerciseId: Long,
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    val name: String = "",
    val bodyPart: BodyPart? = null,
    val equipment: Equipment? = null,
    val recordType: RecordType = RecordType.WEIGHT_REPS,
    val weightType: WeightType = WeightType.EXTERNAL,
    val tab: StatsTab = StatsTab.CHANGE,
    val metric: StatsMetric = StatsMetric.MAX_WEIGHT,
    val days: List<ExerciseDay> = emptyList(),
    val selectedIndex: Int? = null,
    val prs: StatsPrs = StatsPrs(),
    val newRecordSessionId: Long? = null,
    val serverChecked: Boolean = true,
    val truncated: Boolean = false,
) {
    /** 최고 무게·볼륨·PR은 무게와 횟수로 기록하는 운동만 다룬다(Q-WORKOUT-25, W57) */
    val weighted: Boolean get() = recordType == RecordType.WEIGHT_REPS

    /** 현재 PR 탭에 PR 줄을 보이는가. 보조 무게 운동은 서버 판정이 거꾸로라 보이지 않는다(D26, Q-WORKOUT-25) */
    val showsPr: Boolean get() = weightType.showsPr

    /** 추정 최대 1회를 보이는가. 맨몸 추가는 체중을 몰라 보이지 않는다(D25) */
    val showsOneRepMax: Boolean get() = weightType.showsOneRepMax

    /** 그래프 위 큰 숫자의 날 */
    val selectedDay: ExerciseDay? get() = days.getOrNull(selectedIndex ?: days.lastIndex)

    /** 큰 숫자 옆 차이 칩: 큰 숫자의 날에서 바로 앞 날의 값을 뺀 값(고른 지표). 앞 날이 없거나 무게가 없는 날이면 null */
    val selectedChange: BigDecimal?
        get() {
            val index = selectedIndex ?: days.lastIndex
            val day = days.getOrNull(index) ?: return null
            val before = days.getOrNull(index - 1) ?: return null
            return when (metric) {
                StatsMetric.MAX_WEIGHT -> day.maxWeightKg?.let { now -> before.maxWeightKg?.let { now - it } }
                // 볼륨은 정수로 보이므로 먼저 반올림해 "+0kg"이 나오지 않게 한다
                StatsMetric.VOLUME -> (day.volumeKg - before.volumeKg).setScale(0, RoundingMode.HALF_UP)
            }
        }
}

/**
 * 한 운동의 변화와 현재 PR(REQ-WORKOUT-29·31, 화면 설계 2 W54-W57). 변화는 끝낸 기록 상세로 폰이 세고,
 * 현재 PR은 서버 현재 PR API를 읽는다. 기간 고르기는 요구사항에 없어 두지 않는다
 */
@HiltViewModel
class ExerciseStatsViewModel
    @Inject
    constructor(
        private val historyRepository: ExerciseHistoryRepository,
        private val catalogRepository: ExerciseCatalogRepository,
        private val personalRecordRepository: PersonalRecordRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val exerciseId: Long = checkNotNull(savedStateHandle[ExerciseStatsNavigation.ARG_EXERCISE_ID])
        private val _uiState = MutableStateFlow(ExerciseStatsUiState(exerciseId))
        val uiState: StateFlow<ExerciseStatsUiState> = _uiState.asStateFlow()
        private var history: ExerciseHistory? = null

        init {
            load()
        }

        fun onTab(tab: StatsTab) = _uiState.update { it.copy(tab = tab) }

        fun onMetric(metric: StatsMetric) = _uiState.update { it.copy(metric = metric) }

        fun onSelectDay(index: Int) = _uiState.update { it.copy(selectedIndex = index.takeIf { i -> i in it.days.indices }) }

        fun onRetry() {
            _uiState.update { it.copy(isLoading = true, failed = false, prs = StatsPrs()) }
            load()
        }

        fun onRetryPrs() {
            if (!_uiState.value.showsPr) return
            _uiState.update { it.copy(prs = StatsPrs()) }
            viewModelScope.launch { loadPrs() }
        }

        /** 서버 세션 ID의 기록을 열 때 쓸 세션 ID. 읽은 기록에 없으면 null이고 서버에서 상세를 읽는다 */
        fun clientIdOf(serverId: Long): String? = history?.clientIdOf(serverId)

        private fun load() {
            viewModelScope.launch {
                val catalog = async { catalogEntry() }
                val loaded =
                    try {
                        historyRepository.getHistory()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        _uiState.update { it.copy(isLoading = false, failed = true) }
                        return@launch
                    }
                history = loaded
                val pick = loaded.exercisePicks().firstOrNull { it.exerciseId == exerciseId }
                val entry = catalog.await()
                val latest = loaded.latestRecordOf(exerciseId)
                val recordType = pick?.recordType ?: entry?.recordType ?: RecordType.WEIGHT_REPS
                // 기록 방식처럼 무게 의미도 기록 당시 값이 먼저다(D24-D26). 기록이 없으면 카탈로그 값이다
                val weightType = pick?.weightType ?: entry?.weightType ?: WeightType.EXTERNAL
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        name = pick?.name ?: entry?.nameKo.orEmpty(),
                        bodyPart = entry?.bodyPart,
                        equipment = entry?.equipment,
                        recordType = recordType,
                        weightType = weightType,
                        days = loaded.exerciseDays(exerciseId),
                        selectedIndex = null,
                        newRecordSessionId = latest?.takeIf { record -> exerciseId in record.newRecordExerciseIds }?.serverId,
                        serverChecked = loaded.serverChecked,
                        truncated = loaded.truncated,
                    )
                }
                if (recordType == RecordType.WEIGHT_REPS && weightType.showsPr) {
                    loadPrs()
                } else {
                    _uiState.update { it.copy(prs = StatsPrs(isLoading = false)) }
                }
            }
        }

        private suspend fun loadPrs() {
            val prs =
                try {
                    StatsPrs(
                        isLoading = false,
                        records =
                            personalRecordRepository
                                .getRecords(exerciseId)
                                .records
                                .shownFor(_uiState.value.weightType)
                                .sortedBy { it.reps },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    StatsPrs(isLoading = false, failed = true)
                }
            _uiState.update { it.copy(prs = prs) }
        }

        private suspend fun catalogEntry() =
            try {
                catalogRepository.searchExercises("", null).firstOrNull { it.id == exerciseId }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
    }
