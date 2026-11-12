package com.nyamnyam.feature.workout.ui.recordlist

import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import java.time.LocalDate

/**
 * [WorkoutRecordListScreen]이 그리는 불변 상태(시안 W10·W15, 플랜 S15P31E101-644 결정 11-14).
 *
 * @property today 한국 오늘. 주 머리(이번 주·지난주·N주 전)와 오늘 줄 강조의 기준이다
 * @property goals 주 시작일별 목표와 서버 판정. 이력이 최근 30일과 겹치는 주만 주므로 그 앞의 주와 조회하지 못한 주는 없다
 * @property server 첫 구간의 서버 기록을 읽었는지. 오프라인 배너와 실패 안내를 정한다(S15P31E101-117 결정 6)
 * @property canLoadMore 더 앞 구간을 읽을 수 있는지. 기록을 둘 수 있는 가장 이른 날까지 읽었으면 거짓이다
 * @property moreFailed 앞 구간의 서버 기록을 읽지 못했다. 버튼 위에 안내를 보이고 같은 구간을 다시 읽는다
 * @property scheduledDates 세션 ID별 예정일. 수행한 날과 다르면 줄에 예정일을 적는다(화면 설계 2 W10′a)
 */
data class WorkoutRecordListUiState(
    val today: LocalDate,
    val isLoading: Boolean = true,
    val items: List<WorkoutRecordSummary> = emptyList(),
    val server: ServerRecordStatus = ServerRecordStatus.LOADED,
    val goals: Map<LocalDate, RecordWeekGoal> = emptyMap(),
    val canLoadMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    val moreFailed: Boolean = false,
    val scheduledDates: Map<String, LocalDate> = emptyMap(),
) {
    val weeks: List<RecordWeek> by lazy { items.groupByWeek(today, goals) }

    /**
     * 보일 기록이 없고 서버 기록을 읽지 못했다. 연결이 없는 경우도 같다. 서버에 기록이 있을 수 있어
     * "기록 없음"으로 보이지 않고 다시 시도를 준다(S15P31E101-117 리뷰 F1)
     */
    val isError: Boolean get() = !isLoading && items.isEmpty() && server != ServerRecordStatus.LOADED

    /** 읽은 범위에 기록이 없다. [canLoadMore]가 거짓이면 기록이 하나도 없는 W15다 */
    val isEmpty: Boolean get() = !isLoading && items.isEmpty() && server == ServerRecordStatus.LOADED
}
