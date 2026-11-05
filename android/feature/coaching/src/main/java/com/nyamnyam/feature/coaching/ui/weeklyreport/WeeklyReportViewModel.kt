package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.coaching.data.WeeklyReportRepository
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.WeeklyReport
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

/**
 * 한 주의 리포트를 불러온다(플랜 S15P31E101-461 T1-T4). 경로 인자(주 월요일, ISO 날짜)는 Route가 [open]으로 넘긴다.
 * 불러오면 그 주를 열어 본 것으로 기억해 성장 탭 카드를 숨긴다(설계 결정 D8). 의존성은 Repository 인터페이스뿐이다.
 */
@HiltViewModel
class WeeklyReportViewModel
    @Inject
    constructor(
        private val repository: WeeklyReportRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow<WeeklyReportUiState>(WeeklyReportUiState.Loading)
        val uiState: StateFlow<WeeklyReportUiState> = _uiState.asStateFlow()

        private var week: LocalDate? = null

        /** [weekStartDate] 주를 연다. 같은 주를 다시 넘기면 다시 불러오지 않는다. 날짜가 잘못되면 빈 상태다 */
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
            if (parsed == week) return
            week = parsed
            load(parsed)
        }

        private fun applyGoal(
            report: WeeklyReport,
            goal: HealthGoal?,
        ) {
            if (goal == null) return
            val shown = _uiState.value as? WeeklyReportUiState.Loaded ?: return
            if (shown.report.weekStartDate != report.weekStartDate) return
            _uiState.value = WeeklyReportUiState.Loaded(report.toContent(goal))
        }

        fun onRetry() {
            week?.let(::load)
        }

        private fun load(week: LocalDate) {
            _uiState.value = WeeklyReportUiState.Loading
            viewModelScope.launch {
                // 건강 목표는 체중 칩 색에만 쓴다. 리포트와 함께 읽되 기다리지 않고 리포트부터 보인 뒤, 목표가 오면 칩 색만 바꾼다(리뷰 X5)
                val goal = async { repository.healthGoal() }
                _uiState.value =
                    when (val result = repository.ofWeek(week)) {
                        is WeeklyReportLoad.Loaded -> {
                            repository.rememberOpened(result.report.weekStartDate)
                            launch { applyGoal(result.report, goal.await()) }
                            WeeklyReportUiState.Loaded(result.report.toContent())
                        }
                        WeeklyReportLoad.NotFound -> WeeklyReportUiState.Empty
                        WeeklyReportLoad.Failed -> WeeklyReportUiState.Error
                    }
            }
        }
    }
