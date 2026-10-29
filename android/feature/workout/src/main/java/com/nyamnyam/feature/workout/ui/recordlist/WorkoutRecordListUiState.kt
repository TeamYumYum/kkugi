package com.nyamnyam.feature.workout.ui.recordlist

import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import java.time.YearMonth

/**
 * [WorkoutRecordListScreen]이 그리는 불변 상태(시안 S15P31E101-117 2장).
 *
 * @property canGoNext 이번 달보다 앞이면 true. 이번 달 뒤로는 가지 않는다(플랜 결정 2)
 * @property server 서버 기록을 읽었는지. 오프라인 배너와 실패 안내를 정한다(결정 6)
 */
data class WorkoutRecordListUiState(
    val month: YearMonth,
    val canGoNext: Boolean = false,
    val isLoading: Boolean = true,
    val items: List<WorkoutRecordSummary> = emptyList(),
    val server: ServerRecordStatus = ServerRecordStatus.LOADED,
) {
    /**
     * 보일 기록이 없고 서버 기록을 읽지 못했다(시안 2-7). 연결이 없는 경우도 같다. 서버에 기록이 있을 수 있어
     * "기록 없음"으로 보이지 않고 다시 시도를 준다(리뷰 F1)
     */
    val isError: Boolean get() = !isLoading && items.isEmpty() && server != ServerRecordStatus.LOADED

    val isEmpty: Boolean get() = !isLoading && items.isEmpty() && server == ServerRecordStatus.LOADED
}
