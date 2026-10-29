package com.nyamnyam.feature.workout.ui.recordlist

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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiIconButton
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiPageBanner
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import java.time.Instant
import java.time.YearMonth

/**
 * 월별 운동 기록 목록(시안 S15P31E101-117 2장). 조회만 하며 삭제·수정 행동은 없다(REQ-WORKOUT-30).
 * 상태와 콜백만 받는 무상태 화면이다(규칙 screen-no-viewmodel-param).
 */
@Composable
fun WorkoutRecordListScreen(
    uiState: WorkoutRecordListUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onPreviousMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOpenRecord: (WorkoutRecordSummary) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(title = stringResource(R.string.record_open), onBack = onBack)
        if (uiState.server == ServerRecordStatus.OFFLINE) {
            KkugiPageBanner(title = stringResource(R.string.record_offline_title), text = stringResource(R.string.record_offline_text))
        }
        MonthBar(uiState.month, uiState.canGoNext, onPreviousMonth, onNextMonth)
        when {
            uiState.isLoading && uiState.items.isEmpty() -> LoadingRows()
            uiState.isError -> FailedNotice(stringResource(R.string.record_load_failed), onRetry)
            uiState.isEmpty -> EmptyMonth(onPreviousMonth)
            else ->
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (uiState.server == ServerRecordStatus.FAILED) {
                        item { FailedNotice(stringResource(R.string.record_server_failed_partial), onRetry) }
                    }
                    items(uiState.items, key = { it.clientId }) { record ->
                        KkugiListItem(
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
private fun MonthBar(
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
            style = KkugiTheme.typography.t6.copy(fontWeight = FontWeight.Bold),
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
private fun LoadingRows() {
    val description = stringResource(R.string.record_loading_description)
    Column(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
    ) {
        repeat(LOADING_ROWS) {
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
private fun EmptyMonth(onPreviousMonth: () -> Unit) {
    // 점선 빈 칸은 공통 디자인 기반이 마련될 때 맞춘다. 지금은 한 줄 안내와 버튼 하나만 둔다(관제 지시: 동작 우선)
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.record_empty),
            style = KkugiTheme.typography.t5,
            color = KkugiTheme.colors.fgNeutralMuted,
        )
        KkugiButton(
            text = stringResource(R.string.record_show_previous_month),
            onClick = onPreviousMonth,
            size = KkugiButtonSize.Medium,
        )
    }
}

@Composable
internal fun FailedNotice(
    text: String,
    onRetry: (() -> Unit)?,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KkugiCallout(text = text, tone = KkugiCalloutTone.Warning)
        if (onRetry != null) {
            KkugiButton(
                text = stringResource(R.string.record_retry),
                onClick = onRetry,
                size = KkugiButtonSize.XSmall,
                variant = KkugiButtonVariant.NeutralWeak,
            )
        }
    }
}

private const val LOADING_ROWS = 3

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun WorkoutRecordListPreview() {
    val start = Instant.parse("2026-10-27T10:02:00Z")
    KkugiTheme {
        WorkoutRecordListScreen(
            uiState =
                WorkoutRecordListUiState(
                    month = YearMonth.of(2026, 10),
                    isLoading = false,
                    items =
                        listOf(
                            WorkoutRecordSummary("a", null, "상체 A", start, start.plusSeconds(2880), WorkoutSessionState.PENDING_UPLOAD),
                            WorkoutRecordSummary("b", 7, null, start, start.plusSeconds(3900), WorkoutSessionState.SAVED),
                        ),
                    server = ServerRecordStatus.OFFLINE,
                ),
        )
    }
}
