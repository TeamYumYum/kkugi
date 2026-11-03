package com.nyamnyam.feature.workout.ui.recordlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiIconButton
import com.nyamnyam.designsystem.component.KkugiPageBanner
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.ui.g.GWorkoutListItem
import java.time.YearMonth

/**
 * 월별 운동 기록 목록(시안 S15P31E101-117 2장). 조회만 하며 삭제·수정 행동은 없다(REQ-WORKOUT-30).
 * 상태와 콜백만 받는 무상태 화면이다(규칙 screen-no-viewmodel-param).
 */
@Composable
fun GWorkoutRecordListScreen(
    uiState: WorkoutRecordListUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onPreviousMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOpenRecord: (WorkoutRecordSummary) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(
            title = stringResource(R.string.record_open),
            onBack = onBack,
        )
        if (uiState.server == ServerRecordStatus.OFFLINE) {
            KkugiPageBanner(title = stringResource(R.string.record_offline_title), text = stringResource(R.string.record_offline_text))
        }
        gMonthBar(uiState.month, uiState.canGoNext, onPreviousMonth, onNextMonth)
        when {
            uiState.isLoading && uiState.items.isEmpty() -> gLoadingRows()
            uiState.isError -> gFailedNotice(stringResource(R.string.record_load_failed), onRetry)
            uiState.isEmpty -> gEmptyMonth(onPreviousMonth)
            else ->
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (uiState.server == ServerRecordStatus.FAILED) {
                        item { gFailedNotice(stringResource(R.string.record_server_failed_partial), onRetry) }
                    }
                    items(uiState.items, key = { it.clientId }) { record ->
                        GWorkoutListItem(
                            title = record.routineName ?: stringResource(R.string.record_free_workout),
                            detail =
                                stringResource(
                                    R.string.record_item_time,
                                    record.endedAt.recordListDate(),
                                    recordDuration(record.startedAt, record.endedAt),
                                ),
                            suffix = { RecordStateBadge(record.state) },
                            showChevron = true,
                            onClick = { onOpenRecord(record) },
                        )
                    }
                }
        }
    }
}

@Composable
private fun gMonthBar(
    month: YearMonth,
    canGoNext: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiIconButton(
            icon = KkugiIcons.chevronLeft,
            contentDescription = stringResource(R.string.record_month_previous),
            onClick = onPreviousMonth,
        )
        Text(
            text = stringResource(R.string.record_month, month.year, month.monthValue),
            style = GTheme.typography.section.copy(fontWeight = FontWeight.Bold),
        )
        KkugiIconButton(
            icon = KkugiIcons.chevronRight,
            contentDescription = stringResource(R.string.record_month_next),
            onClick = onNextMonth,
            enabled = canGoNext,
        )
    }
}

@Composable
private fun gLoadingRows() {
    val description = stringResource(R.string.record_loading_description)
    Column(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
    ) {
        repeat(G_LOADING_ROWS) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    KkugiSkeleton(Modifier.size(width = 110.dp, height = 20.dp))
                    KkugiSkeleton(Modifier.size(width = 180.dp, height = 16.dp))
                }
                KkugiSkeleton(Modifier.size(width = 64.dp, height = 20.dp))
            }
        }
    }
}

@Composable
private fun gEmptyMonth(onPreviousMonth: () -> Unit) {
    // 점선 빈 칸은 공통 디자인 기반이 마련될 때 맞춘다. 지금은 한 줄 안내와 버튼 하나만 둔다(관제 지시: 동작 우선)
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.record_empty),
            style = GTheme.typography.body,
            color = GTheme.colors.muted,
        )
        GButton(
            text = stringResource(R.string.record_show_previous_month),
            onClick = onPreviousMonth,
            tone = GButtonTone.Dark,
        )
    }
}

@Composable
internal fun gFailedNotice(
    text: String,
    onRetry: (() -> Unit)?,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GCallout(
            text = text,
        )
        if (onRetry != null) {
            GButton(
                text = stringResource(R.string.record_retry),
                onClick = onRetry,
                tone = GButtonTone.Neutral,
            )
        }
    }
}

private const val G_LOADING_ROWS = 3
