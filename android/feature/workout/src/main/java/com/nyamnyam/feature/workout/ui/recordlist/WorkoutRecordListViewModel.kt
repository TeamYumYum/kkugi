package com.nyamnyam.feature.workout.ui.recordlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.WorkoutRecordRepository
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/**
 * 월별 운동 기록 목록(REQ-WORKOUT-28, 플랜 S15P31E101-117 결정 2·6·11). 기본은 이번 달(한국 날짜)이다.
 * 화면에 돌아올 때마다 같은 달을 다시 읽어 업로드로 바뀐 전송 상태를 반영한다. 달을 옮기면 이전 달의 늦은 응답은 버린다.
 */
@HiltViewModel
class WorkoutRecordListViewModel internal constructor(
    private val repository: WorkoutRecordRepository,
    clock: Clock,
) : ViewModel() {
    @Inject
    constructor(repository: WorkoutRecordRepository) : this(repository, Clock.system(ZoneId.of("Asia/Seoul")))

    private val currentMonth = YearMonth.now(clock)
    private val _uiState = MutableStateFlow(WorkoutRecordListUiState(month = currentMonth))
    val uiState: StateFlow<WorkoutRecordListUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null

    /** 처음 열 때와 돌아올 때. 이미 보이는 목록은 그대로 두고 바꿔 끼운다 */
    fun onResume() = load(_uiState.value.month, clear = false)

    fun onPreviousMonth() = load(_uiState.value.month.minusMonths(1), clear = true)

    fun onNextMonth() {
        if (_uiState.value.canGoNext) load(_uiState.value.month.plusMonths(1), clear = true)
    }

    fun onRetry() = load(_uiState.value.month, clear = true)

    private fun load(
        month: YearMonth,
        clear: Boolean,
    ) {
        loadJob?.cancel()
        _uiState.update {
            val base = it.copy(month = month, canGoNext = month < currentMonth)
            if (clear) base.copy(isLoading = true, items = emptyList(), server = ServerRecordStatus.LOADED) else base
        }
        loadJob =
            viewModelScope.launch {
                val result =
                    try {
                        repository.getRecords(month)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 폰 저장소 읽기 실패. 서버 실패와 같이 다시 시도를 보인다
                        WorkoutRecordList(emptyList(), ServerRecordStatus.FAILED)
                    }
                _uiState.update { it.copy(isLoading = false, items = result.items, server = result.server) }
            }
    }
}
