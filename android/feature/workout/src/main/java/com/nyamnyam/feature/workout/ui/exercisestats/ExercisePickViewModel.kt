package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.ExerciseHistoryRepository
import com.nyamnyam.feature.workout.data.ExercisePick
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.exercisePicks
import com.nyamnyam.feature.workout.data.latest
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.shownFor
import com.nyamnyam.feature.workout.data.showsPr
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 운동 고르기(W53) 한 줄.
 *
 * @property pr 가장 최근에 세운 현재 PR. 무게와 횟수로 기록하는 운동만 있고, 보조 무게 운동은 없다("—", D26)
 * @property prLoaded PR 조회를 마쳤는가. 마치기 전에는 오른쪽 칸을 비운다
 */
data class ExercisePickRow(
    val pick: ExercisePick,
    val bodyPart: BodyPart?,
    val pr: PersonalRecordResponse? = null,
    val prLoaded: Boolean = false,
)

/**
 * [ExercisePickScreen]의 상태.
 *
 * @property serverChecked 서버 기록을 함께 셌는가. 거짓이면 이 폰 기록만 셌다고 알린다
 * @property truncated 서버 기록이 많아 오래된 일부를 세지 않았다
 */
data class ExercisePickUiState(
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    val query: String = "",
    val rows: List<ExercisePickRow> = emptyList(),
    val serverChecked: Boolean = true,
    val truncated: Boolean = false,
) {
    /** 검색어가 든 이름만. 한 적 있는 운동 안에서만 찾는다(W53) */
    val visibleRows: List<ExercisePickRow>
        get() = query.trim().let { q -> if (q.isEmpty()) rows else rows.filter { it.pick.name.contains(q, ignoreCase = true) } }
}

/**
 * 운동 고르기(REQ-WORKOUT-29·31, 화면 설계 2 W53). 한 적 있는 운동만 최근 순서로 보이고 줄마다 대표 PR(가장 최근에 세운 현재 PR)을 둔다.
 * 서버에 종목별 집계 API가 없어 끝낸 기록 상세로 운동 목록을 세고, PR은 운동마다 현재 PR API를 부른다
 */
@HiltViewModel
class ExercisePickViewModel
    @Inject
    constructor(
        private val historyRepository: ExerciseHistoryRepository,
        private val catalogRepository: ExerciseCatalogRepository,
        private val personalRecordRepository: PersonalRecordRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ExercisePickUiState())
        val uiState: StateFlow<ExercisePickUiState> = _uiState.asStateFlow()

        init {
            load()
        }

        fun onQueryChange(query: String) = _uiState.update { it.copy(query = query) }

        fun onRetry() {
            _uiState.update { it.copy(isLoading = true, failed = false) }
            load()
        }

        private fun load() {
            viewModelScope.launch {
                val history =
                    try {
                        historyRepository.getHistory()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        _uiState.update { it.copy(isLoading = false, failed = true) }
                        return@launch
                    }
                val catalog = catalogOrEmpty()
                val rows =
                    history.exercisePicks().map {
                        ExercisePickRow(
                            it,
                            catalog[it.exerciseId],
                            prLoaded = !it.hasPr(),
                        )
                    }
                _uiState.update {
                    it.copy(isLoading = false, rows = rows, serverChecked = history.serverChecked, truncated = history.truncated)
                }
                val prs = latestPrs(rows.map { it.pick }.filter { it.hasPr() })
                _uiState.update { state ->
                    state.copy(
                        rows =
                            state.rows.map { row ->
                                if (row.prLoaded) row else row.copy(pr = prs[row.pick.exerciseId], prLoaded = true)
                            },
                    )
                }
            }
        }

        private suspend fun catalogOrEmpty(): Map<Long, BodyPart> =
            try {
                catalogRepository.searchExercises("", null).associate { it.id to it.bodyPart }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyMap()
            }

        /** 무게와 횟수로 기록하고 PR을 세는 무게 의미인 운동만 PR을 부른다. 보조 무게 운동은 부르지 않고 "—"다 */
        private fun ExercisePick.hasPr() = recordType == RecordType.WEIGHT_REPS && weightType.showsPr

        /**
         * 운동마다 현재 PR을 읽어 무게 의미대로 거른 뒤([shownFor]) 가장 최근에 세운 것을 고른다.
         * 읽지 못했거나 남은 PR이 없는 운동은 빠져 "—"다
         */
        private suspend fun latestPrs(picks: List<ExercisePick>): Map<Long, PersonalRecordResponse> =
            coroutineScope {
                picks
                    .chunked(PARALLEL)
                    .flatMap { chunk ->
                        chunk
                            .map { pick ->
                                async {
                                    try {
                                        personalRecordRepository
                                            .getRecords(pick.exerciseId)
                                            .records
                                            .shownFor(pick.weightType)
                                            .latest()
                                            ?.let { pick.exerciseId to it }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        null
                                    }
                                }
                            }.awaitAll()
                    }.filterNotNull()
                    .toMap()
            }

        private companion object {
            const val PARALLEL = 4
        }
    }
