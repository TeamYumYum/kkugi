package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.coaching.data.WeeklyReportRepository
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** 성장 탭 위쪽 카드 상태(플랜 S15P31E101-461 T7·T8) */
sealed interface WeeklyReportCardState {
    data object Hidden : WeeklyReportCardState

    data class Visible(
        val weekStartDate: LocalDate,
    ) : WeeklyReportCardState

    /** 최신 리포트를 이미 봤다. 그 리포트로 들어가는 작은 줄을 보인다(플랜 S15P31E101-525 D1) */
    data class Entry(
        val weekStartDate: LocalDate,
    ) : WeeklyReportCardState
}

/**
 * 최신 리포트가 마지막으로 연 주보다 새로우면 도착 카드를, 이미 봤으면 작은 진입 줄을 보인다(461 D8, 525 D1). 리포트가 없거나 조회에 실패하면 숨긴다.
 * 리포트를 열고 돌아오면 다시 판단하도록 화면이 다시 보일 때마다 [refresh]를 부른다.
 */
@HiltViewModel
class WeeklyReportCardViewModel
    @Inject
    constructor(
        private val repository: WeeklyReportRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<WeeklyReportCardState>(WeeklyReportCardState.Hidden)
        val state: StateFlow<WeeklyReportCardState> = _state.asStateFlow()

        fun refresh() {
            viewModelScope.launch {
                _state.value =
                    when (val result = repository.latest()) {
                        is WeeklyReportLoad.Loaded -> {
                            val week = result.report.weekStartDate
                            val opened = repository.lastOpenedWeek()
                            if (opened == null || week.isAfter(opened)) {
                                WeeklyReportCardState.Visible(week)
                            } else {
                                WeeklyReportCardState.Entry(week)
                            }
                        }
                        WeeklyReportLoad.NotFound, WeeklyReportLoad.Failed -> WeeklyReportCardState.Hidden
                    }
            }
        }
    }
