package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.coaching.data.WeeklyReportRepository
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.WeeklyReport
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

/** 최근 몇 주를 오갈 수 있는가. 최신 리포트의 주와 그 이전 3주다(플랜 S15P31E101-525 D3) */
internal const val RECENT_WEEKS = 4

/**
 * 리포트 화면의 주차 이동 상태(플랜 S15P31E101-525 D3). 이웃한 주가 없으면 그 방향은 null이고 화살표를 끈다.
 *
 * @param week 지금 보이는 주
 */
data class WeekNavigation(
    val week: LocalDate,
    val previous: LocalDate?,
    val next: LocalDate?,
)

/**
 * 한 주의 리포트를 불러오고 최근 4주 안에서 이전·다음 주로 옮겨 간다(플랜 S15P31E101-461 T1-T4, S15P31E101-525 D3-D7).
 * 경로 인자(주 월요일, ISO 날짜)는 Route가 [open]으로 넘긴다. 의존성은 Repository 인터페이스뿐이다.
 *
 * - 처음 연 주를 먼저 읽어 보이고, 동시에 최신 리포트와 그 이전 3주를 미리 읽는다. 404인 주는 고를 수 없다(D4).
 * - 미리 읽은 리포트는 화면에 두어 이동할 때 다시 부르지 않는다. 미리 읽기가 실패한 주로 가면 다시 읽는다(D5).
 * - 열어 본 것으로 기억하는 주는 실제로 화면에 띄운 주뿐이다. 미리 읽은 주는 기억하지 않는다(D6).
 * - 건강 목표는 화면을 열 때 한 번 읽어 모든 주의 체중 칩 색에 쓴다(D7).
 */
@HiltViewModel
class WeeklyReportViewModel
    @Inject
    constructor(
        private val repository: WeeklyReportRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow<WeeklyReportUiState>(WeeklyReportUiState.Loading)
        val uiState: StateFlow<WeeklyReportUiState> = _uiState.asStateFlow()

        private val _navigation = MutableStateFlow<WeekNavigation?>(null)
        val navigation: StateFlow<WeekNavigation?> = _navigation.asStateFlow()

        /** 경로 인자로 연 주. 화면이 다시 만들어져 같은 인자로 [open]이 다시 와도 이동한 주를 지킨다(리뷰 F1) */
        private var opened: LocalDate? = null

        /** 지금 보이는 주 */
        private var week: LocalDate? = null

        /** 미리 읽기가 최신 리포트를 받아 목록을 정했는가. 아니면 다시 시도할 때 다시 미리 읽는다(리뷰 F2) */
        private var prefetched = false
        private var prefetchJob: Job? = null
        private var goal: Deferred<HealthGoal?>? = null

        /** 미리 읽거나 화면에 띄운 리포트. 실패한 주는 넣지 않는다 */
        private val reports = mutableMapOf<LocalDate, WeeklyReport>()

        /** 오갈 수 있는 주. 날짜 오름차순이다 */
        private var weeks: List<LocalDate> = emptyList()

        /** [weekStartDate] 주를 연다. 같은 인자를 다시 넘기면 아무것도 하지 않는다. 날짜가 잘못되면 빈 상태다 */
        fun open(weekStartDate: String) {
            val parsed =
                try {
                    LocalDate.parse(weekStartDate)
                } catch (e: DateTimeParseException) {
                    null
                }
            if (parsed == null) {
                _uiState.value = WeeklyReportUiState.Empty
                return
            }
            if (parsed == opened) return
            opened = parsed
            week = parsed
            prefetched = false
            weeks = listOf(parsed)
            updateNavigation()
            if (goal == null) goal = viewModelScope.async { repository.healthGoal() }
            load(parsed)
            prefetchRecentWeeks(parsed)
        }

        /** 이전 주로 간다. 없으면 아무것도 하지 않는다 */
        fun onPrevious() {
            _navigation.value?.previous?.let(::show)
        }

        /** 다음 주로 간다. 없으면 아무것도 하지 않는다 */
        fun onNext() {
            _navigation.value?.next?.let(::show)
        }

        fun onRetry() {
            week?.let(::load)
            val first = opened
            if (!prefetched && prefetchJob?.isActive != true && first != null) prefetchRecentWeeks(first)
        }

        private fun show(target: LocalDate) {
            week = target
            updateNavigation()
            val cached = reports[target]
            if (cached == null) load(target) else display(cached)
        }

        private fun load(target: LocalDate) {
            _uiState.value = WeeklyReportUiState.Loading
            viewModelScope.launch {
                when (val result = repository.ofWeek(target)) {
                    is WeeklyReportLoad.Loaded -> {
                        reports[target] = result.report
                        if (week == target) display(result.report)
                    }
                    WeeklyReportLoad.NotFound -> if (week == target) _uiState.value = WeeklyReportUiState.Empty
                    WeeklyReportLoad.Failed -> if (week == target) _uiState.value = WeeklyReportUiState.Error
                }
            }
        }

        /** 화면에 띄운다. 이때만 열어 본 주로 기억한다(D6) */
        private fun display(report: WeeklyReport) {
            _uiState.value = WeeklyReportUiState.Loaded(report.toContent(goalIfReady()))
            viewModelScope.launch {
                repository.rememberOpened(report.weekStartDate)
                // 건강 목표가 늦게 와도 리포트를 먼저 보이고, 오면 체중 칩 색만 바꾼다(461 리뷰 X5)
                val known = goal?.await() ?: return@launch
                val shown = _uiState.value as? WeeklyReportUiState.Loaded ?: return@launch
                if (shown.report.weekStartDate != report.weekStartDate) return@launch
                _uiState.value = WeeklyReportUiState.Loaded(report.toContent(known))
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        private fun goalIfReady(): HealthGoal? = goal?.takeIf { it.isCompleted }?.getCompleted()

        /** 최신 리포트와 그 이전 3주를 미리 읽어 오갈 수 있는 주를 정한다(D4) */
        private fun prefetchRecentWeeks(first: LocalDate) {
            prefetchJob =
                viewModelScope.launch {
                    val latest = repository.latest()
                    if (opened != first) return@launch
                    if (latest !is WeeklyReportLoad.Loaded) {
                        // 최신 리포트가 없으면(404) 오갈 주가 없다. 실패만 다시 시도할 때 다시 읽는다
                        prefetched = latest == WeeklyReportLoad.NotFound
                        return@launch
                    }
                    val latestWeek = latest.report.weekStartDate
                    reports.putIfAbsent(latestWeek, latest.report)
                    val candidates = (0 until RECENT_WEEKS).map { latestWeek.minusWeeks(it.toLong()) }
                    val found =
                        candidates
                            .filter { it != latestWeek && it != first }
                            .map { candidate -> async { candidate to repository.ofWeek(candidate) } }
                            .awaitAll()
                            .mapNotNull { (candidate, result) ->
                                when (result) {
                                    is WeeklyReportLoad.Loaded -> {
                                        reports.putIfAbsent(candidate, result.report)
                                        candidate
                                    }
                                    // 실패한 주는 고를 수 있게 두고, 가면 다시 읽는다(D5)
                                    WeeklyReportLoad.Failed -> candidate
                                    WeeklyReportLoad.NotFound -> null
                                }
                            }
                    if (opened != first) return@launch
                    weeks = (found + latestWeek + first).distinct().sorted()
                    prefetched = true
                    updateNavigation()
                }
        }

        private fun updateNavigation() {
            val current = week ?: return
            val index = weeks.indexOf(current)
            _navigation.value =
                WeekNavigation(
                    week = current,
                    previous = if (index > 0) weeks[index - 1] else null,
                    next = if (index >= 0) weeks.getOrNull(index + 1) else null,
                )
        }
    }
