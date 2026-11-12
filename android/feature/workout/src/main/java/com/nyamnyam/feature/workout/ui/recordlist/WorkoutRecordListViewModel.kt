package com.nyamnyam.feature.workout.ui.recordlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutRecordRepository
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import com.nyamnyam.feature.workout.data.model.WorkoutRecordPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * 주별 운동 기록 목록(REQ-WORKOUT-28, 시안 W10, 플랜 S15P31E101-644 결정 11-14).
 * 오늘이 든 주부터 52주를 먼저 읽고, "이전 기록 더 보기"로 그 앞 52주씩 더 읽는다. 기간은 계약 상한(366일) 안이다.
 * 기록을 둘 수 있는 가장 이른 날([RECORD_FLOOR])까지 읽었으면 더 보기를 감춘다.
 * 화면에 돌아올 때마다 오늘을 다시 구하고, 첫 구간과 주별 목표를 다시 읽어 업로드로 바뀐 전송 상태를 반영한다.
 * 더 읽은 앞 구간은 다시 읽지 않고 그대로 둔다(리뷰 R1 F3, 플랜 6장).
 * 주별 목표와 판정은 판정 이력과 이번 주 목표에서 오고, 실패하면 목표 없이 보인다.
 */
@HiltViewModel
class WorkoutRecordListViewModel internal constructor(
    private val repository: WorkoutRecordRepository,
    private val weeklyRepository: WeeklyWorkoutRepository,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(
        repository: WorkoutRecordRepository,
        weeklyRepository: WeeklyWorkoutRepository,
    ) : this(repository, weeklyRepository, Clock.system(ZoneId.of("Asia/Seoul")))

    /** 한국 오늘. 화면에 돌아올 때마다 다시 구해 자정·주 경계를 넘겨도 낡지 않는다(리뷰 R1 F2·R2 F5) */
    private var today = LocalDate.now(clock)
    private val _uiState = MutableStateFlow(WorkoutRecordListUiState(today = today))
    val uiState: StateFlow<WorkoutRecordListUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var moreJob: Job? = null

    /** 지금까지 읽은 가장 이른 날짜. 앞 구간은 이 날의 전날에서 끝난다 */
    private var oldest: LocalDate = firstFrom()

    /** 처음 열 때와 돌아올 때. 이미 보이는 목록은 그대로 두고 첫 구간만 바꿔 끼운다 */
    fun onResume() = loadFirst(clear = false)

    fun onRetry() = loadFirst(clear = true)

    /** 앞 구간을 읽는다. 서버를 읽지 못하면 폰 기록이 있어도 붙이지 않고 실패를 알려 같은 구간을 다시 읽게 한다(리뷰 R2 F4) */
    fun onLoadMore() {
        val state = _uiState.value
        if (!state.canLoadMore || state.isLoadingMore || state.isLoading || moreJob?.isActive == true) return
        val to = oldest.minusDays(1)
        val from = to.minusDays(WINDOW_DAYS - 1)
        _uiState.update { it.copy(isLoadingMore = true, moreFailed = false) }
        moreJob =
            viewModelScope.launch {
                val page = records(from, to)
                val result = page.list
                if (result.server != ServerRecordStatus.LOADED) {
                    _uiState.update { it.copy(isLoadingMore = false, moreFailed = true) }
                    return@launch
                }
                oldest = from
                _uiState.update {
                    val known = it.items.mapTo(mutableSetOf()) { item -> item.clientId }
                    it.copy(
                        items = it.items + result.items.filter { record -> record.clientId !in known },
                        scheduledDates = it.scheduledDates + page.scheduledDates,
                        isLoadingMore = false,
                        canLoadMore = canLoadMore(),
                    )
                }
            }
    }

    private fun loadFirst(clear: Boolean) {
        loadJob?.cancel()
        today = LocalDate.now(clock)
        if (clear) {
            moreJob?.cancel()
            oldest = firstFrom()
            _uiState.update { WorkoutRecordListUiState(today = today, goals = it.goals) }
        } else {
            oldest = minOf(oldest, firstFrom())
            _uiState.update { it.copy(today = today) }
        }
        val from = firstFrom()
        val to = today
        loadJob =
            viewModelScope.launch {
                val goals = async { goals() }
                val page = records(from, to)
                val result = page.list
                _uiState.update {
                    // 더 읽은 앞 구간(날이 바뀌어 첫 구간에서 빠진 날 포함)은 첫 구간과 겹치지 않으므로 그대로 붙인다
                    val older = it.items.filter { record -> record.endedAt.koreaDate() < from }
                    it.copy(
                        isLoading = false,
                        items = result.items + older,
                        scheduledDates = it.scheduledDates + page.scheduledDates,
                        server = result.server,
                        canLoadMore = canLoadMore(),
                    )
                }
                goals.await()?.let { value -> _uiState.update { it.copy(goals = value) } }
            }
    }

    private suspend fun records(
        from: LocalDate,
        to: LocalDate,
    ): WorkoutRecordPage =
        try {
            repository.getRecordPage(from, to)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 폰 저장소 읽기 실패. 서버 실패와 같이 다시 시도를 보인다
            WorkoutRecordPage(WorkoutRecordList(emptyList(), ServerRecordStatus.FAILED))
        }

    /** 판정 이력과 이번 주 목표. 둘 다 실패하면 null이라 이전 값을 그대로 둔다 */
    private suspend fun goals(): Map<LocalDate, RecordWeekGoal>? {
        val history = runCatchingApi { weeklyRepository.getHistory() }
        val goal = runCatchingApi { weeklyRepository.getGoal() }
        if (history == null && goal == null) return null
        return recordGoals(history, goal)
    }

    private suspend fun <T> runCatchingApi(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /** 오늘이 든 주를 포함해 52주. 월요일에서 시작한다 */
    private fun firstFrom(): LocalDate = today.weekStart().minusWeeks(WINDOW_WEEKS - 1)

    /** 읽은 범위가 기록을 둘 수 있는 가장 이른 날보다 뒤면 더 읽을 수 있다(리뷰 R2 F2) */
    private fun canLoadMore(): Boolean = oldest > RECORD_FLOOR

    internal companion object {
        const val WINDOW_WEEKS = 52L
        const val WINDOW_DAYS = WINDOW_WEEKS * 7

        /** 서비스는 2026년에 시작했으므로 그 전에 끝난 운동 기록은 서버에도 폰에도 없다 */
        val RECORD_FLOOR: LocalDate = LocalDate.of(2026, 1, 1)
    }
}
