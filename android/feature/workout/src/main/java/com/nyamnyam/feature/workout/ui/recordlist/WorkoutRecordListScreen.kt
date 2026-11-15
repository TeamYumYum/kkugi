package com.nyamnyam.feature.workout.ui.recordlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.weeklyCountText
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * 주별 운동 기록 목록(시안 G W10)과 빈 상태(W15). 조회만 하며 삭제·수정 행동은 없다(REQ-WORKOUT-30).
 * 운동한 날만 줄로 두고 한국 날짜 기준 주마다 묶는다. 이번 주 카드만 흰색이다(플랜 S15P31E101-644 결정 11-14).
 * 상태와 콜백만 받는 무상태 화면이다(규칙 screen-no-viewmodel-param).
 */
@Composable
fun WorkoutRecordListScreen(
    uiState: WorkoutRecordListUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onOpenRecord: (WorkoutRecordSummary) -> Unit = {},
    onOpenExerciseStats: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(
            title = stringResource(R.string.record_open),
            modifier = Modifier.padding(horizontal = GTheme.spacing.gutter),
            onBack = onBack,
            action = onOpenExerciseStats?.let { { recordStatsAction(it) } },
        )
        if (uiState.server == ServerRecordStatus.OFFLINE && uiState.items.isNotEmpty()) {
            GOfflineBanner(Modifier.padding(horizontal = GTheme.spacing.gutter), message = stringResource(R.string.record_offline_text))
        }
        when {
            uiState.isLoading && uiState.items.isEmpty() -> recordLoadingRows()
            uiState.isError -> gFailedNotice(stringResource(R.string.record_load_failed), onRetry)
            uiState.isEmpty -> recordEmpty(uiState, onLoadMore, Modifier.weight(1f))
            else ->
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(horizontal = GTheme.spacing.gutter, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (uiState.server == ServerRecordStatus.FAILED) {
                        item { gFailedNotice(stringResource(R.string.record_server_failed_partial), onRetry, Modifier) }
                    }
                    uiState.weeks.forEach { week ->
                        item(key = "head-${week.weekStartDate}") { recordWeekHeader(week) }
                        item(key = "card-${week.weekStartDate}") { recordWeekCard(week, uiState, onOpenRecord) }
                    }
                    if (uiState.canLoadMore || uiState.moreFailed) {
                        item(key = "more") { recordLoadMore(uiState, onLoadMore) }
                    }
                }
        }
    }
}

/**
 * 주 머리: "이번 주"·날짜 범위·"2 / 3회". 서버가 달성으로 판정한 주에만 체크가 붙고, 목표를 모르면 횟수만 보인다.
 * 보조기술은 기호 대신 "10월 26일부터 11월 1일까지, 3회 중 2회"처럼 읽는다(리뷰 R2 F6)
 */
@Composable
private fun recordWeekHeader(week: RecordWeek) {
    val title =
        when (week.weeksAgo) {
            0 -> stringResource(R.string.record_week_this)
            1 -> stringResource(R.string.record_week_last)
            else -> stringResource(R.string.record_week_ago, week.weeksAgo)
        }
    val count =
        week.target?.let { weeklyCountText(week.count, it) }
            ?: stringResource(R.string.record_week_count, week.count)
    val spokenCount =
        week.target
            ?.let {
                if (week.count >
                    it
                ) {
                    stringResource(R.string.record_week_count_over_description, it, week.count)
                } else {
                    stringResource(R.string.record_week_count_target_description, it, week.count)
                }
            }
            ?: stringResource(R.string.record_week_count, week.count)
    val description =
        listOfNotNull(
            title,
            stringResource(R.string.record_week_range_description, week.weekStartDate.recordMonthDay(), week.weekEndDate.recordMonthDay()),
            spokenCount,
            if (week.achieved) stringResource(R.string.record_week_achieved) else null,
        ).joinToString(", ")
    val colors = GTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 24.dp)
            .padding(top = 6.dp)
            .clearAndSetSemantics {
                heading()
                contentDescription = description
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(title, style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = colors.subtleText)
        GText(
            recordWeekRange(week.weekStartDate, week.weekEndDate),
            Modifier.weight(1f),
            style = GTheme.typography.body.copy(fontSize = 11.5.sp),
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (week.achieved) GIcon("check", null, tint = colors.primaryInk, size = 12.dp)
        GText(
            count,
            style =
                GTheme.typography.caption
                    .copy(
                        fontSize = 12.sp,
                        fontWeight = if (week.achieved) FontWeight.SemiBold else FontWeight.Medium,
                    ).gNum(),
            color = if (week.achieved) colors.primaryInk else colors.subtleText,
        )
    }
}

/** 이번 주는 흰 카드, 지난 주들은 그림자 없는 회색 카드다(NOTE_HIST) */
@Composable
private fun recordWeekCard(
    week: RecordWeek,
    uiState: WorkoutRecordListUiState,
    onOpenRecord: (WorkoutRecordSummary) -> Unit,
) {
    val current = week.weeksAgo == 0
    GCard(
        modifier = Modifier.fillMaxWidth(),
        color = if (current) GTheme.colors.surface else RecordOldCard,
        shadow = current,
        contentPadding = PaddingValues(start = 14.dp, end = 12.dp),
        verticalSpacing = 0.dp,
    ) {
        val perDay = week.records.groupingBy { it.endedAt.koreaDate() }.eachCount()
        week.records.forEachIndexed { index, record ->
            val date = record.endedAt.koreaDate()
            if (index > 0) HorizontalDivider(thickness = GTheme.spacing.hairline, color = GTheme.colors.line)
            recordRow(
                record = record,
                isToday = date == uiState.today,
                current = current,
                // 같은 날 두 번째 줄부터는 날짜를 비운다(W10′a)
                showDate = index == 0 || week.records[index - 1].endedAt.koreaDate() != date,
                showTime = (perDay[date] ?: 0) > 1,
                scheduled = uiState.scheduledDates[record.clientId]?.takeIf { it != date },
            ) { onOpenRecord(record) }
        }
    }
}

/** 위 오른쪽 "운동별"(W10′a). 운동 고르기(W53)로 간다 */
@Composable
private fun recordStatsAction(onClick: () -> Unit) {
    val ink = GTheme.colors.primaryInk
    Row(
        Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon("chart", null, tint = ink, size = 14.dp)
        GText(
            stringResource(R.string.w_record_by_exercise),
            style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = ink,
        )
    }
}

/**
 * 기록 줄(W10′a): 날짜와 요일, 루틴 이름과 상태 칩, "52분 · 5종목". 하루에 두 번 이상 했으면 시작 시각을 앞에 붙이고,
 * 예정일과 다른 날 했으면 "일정은 25일(일)"을 뒤에 붙인다. 서버 저장 완료는 칩이 없다
 */
@Composable
private fun recordRow(
    record: WorkoutRecordSummary,
    isToday: Boolean,
    current: Boolean,
    showDate: Boolean,
    showTime: Boolean,
    scheduled: LocalDate?,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val date = record.endedAt.koreaDate()
    val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)
    val detail =
        listOfNotNull(
            if (showTime) record.startedAt.recordAmPmTime() else null,
            stringResource(R.string.record_row_detail, recordDuration(record.startedAt, record.endedAt), record.exerciseCount),
            scheduled?.let { stringResource(R.string.w_record_row_scheduled, it.recordScheduledShort()) },
        ).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(34.dp)) {
            if (showDate) {
                GText(
                    date.dayOfMonth.toString(),
                    style =
                        GTheme.typography.body
                            .copy(
                                fontSize = 22.sp,
                                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                                lineHeight = 22.sp,
                            ).gNum(),
                    color = if (isToday) colors.text else RecordFaint,
                )
                GText(weekday, style = GTheme.typography.caption.copy(fontSize = 10.5.sp), color = colors.muted)
            }
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    record.routineName ?: stringResource(R.string.record_free_workout),
                    Modifier.weight(1f, fill = false),
                    style =
                        GTheme.typography.body.copy(
                            fontSize = 13.5.sp,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    color = if (current) colors.text else colors.subtleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (record.newRecordExercises.isNotEmpty()) RecordPrBadge(record.newRecordExercises, Modifier.weight(1f, fill = false))
                // 서버에 저장된 기록은 칩 없이 둔다. 폰에만 있는 기록은 전송 상태를 글자 칩으로 알린다(D42, 안 A)
                if (record.state != WorkoutSessionState.SAVED) RecordStatusChip(record.state)
            }
            GText(
                detail,
                style = GTheme.typography.body.copy(fontSize = 11.5.sp),
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GIcon("chev", null, tint = RecordFaint, size = 13.dp)
    }
}

/**
 * `.pr`: 트로피와 "새 기록". 노란 알약이다. REQ-WORKOUT-28에 따라 PR 종목 이름을 함께 적는다(시안과 다름, 리뷰 R1 F5).
 * 둘 이상이면 "새 기록 · 벤치프레스 외 1"로 줄이고, 보조기술에는 모든 종목 이름을 읽는다
 */
@Composable
internal fun RecordPrBadge(
    exercises: List<String>,
    modifier: Modifier = Modifier,
) {
    val label =
        if (exercises.size > 1) {
            stringResource(R.string.record_new_record_with_more, exercises.first(), exercises.size - 1)
        } else {
            stringResource(R.string.record_new_record_with, exercises.first())
        }
    val description = stringResource(R.string.record_new_record_description, exercises.joinToString(", "))
    Row(
        modifier
            .clearAndSetSemantics { contentDescription = description }
            .background(GTheme.colors.trophySoft, CircleShape)
            .padding(horizontal = 7.dp, vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon("trophy", null, tint = GTheme.colors.trophyInk, size = 11.dp)
        GText(
            label,
            style = GTheme.typography.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
            color = GTheme.colors.trophyInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun recordLoadMore(
    uiState: WorkoutRecordListUiState,
    onLoadMore: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (uiState.moreFailed) GCallout(stringResource(R.string.record_load_more_failed), Modifier.fillMaxWidth())
        GButton(
            text = stringResource(R.string.record_load_more),
            onClick = onLoadMore,
            modifier = Modifier.fillMaxWidth(),
            enabled = !uiState.isLoadingMore,
            tone = GButtonTone.Neutral,
        )
    }
}

/**
 * W15: 잠자는 꾸기와 두 줄 안내. 기록이 정말 없으면 할 수 있는 일이 없어 버튼을 두지 않는다.
 * 읽은 범위에만 기록이 없고 더 앞을 읽을 수 있으면 "이 기간"으로 말하고 더 보기를 둔다(리뷰 R2 F2)
 */
@Composable
private fun recordEmpty(
    uiState: WorkoutRecordListUiState,
    onLoadMore: () -> Unit,
    modifier: Modifier,
) {
    val more = uiState.canLoadMore || uiState.moreFailed
    Box(modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter).padding(bottom = 80.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GCharacter("sleep", Modifier.size(110.dp), contentDescription = null)
            GText(
                stringResource(if (more) R.string.record_empty_range_title else R.string.record_empty_title),
                style = GTheme.typography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
            )
            GText(
                stringResource(if (more) R.string.record_empty_range_message else R.string.record_empty_message),
                style = GTheme.typography.caption.copy(fontSize = 12.sp),
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
            if (more) recordLoadMore(uiState, onLoadMore)
        }
    }
}

@Composable
private fun recordLoadingRows() {
    val description = stringResource(R.string.record_loading_description)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = GTheme.spacing.gutter, vertical = 6.dp)
                .semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KkugiSkeleton(Modifier.size(width = 180.dp, height = 20.dp))
        repeat(LOADING_ROWS) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KkugiSkeleton(Modifier.size(width = 34.dp, height = 36.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    KkugiSkeleton(Modifier.size(width = 110.dp, height = 18.dp))
                    KkugiSkeleton(Modifier.size(width = 90.dp, height = 14.dp))
                }
            }
        }
    }
}

@Composable
internal fun gFailedNotice(
    text: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier.padding(horizontal = GTheme.spacing.gutter, vertical = 4.dp),
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GCallout(text = text)
        if (onRetry != null) {
            GButton(text = stringResource(R.string.record_retry), onClick = onRetry, tone = GButtonTone.Neutral)
        }
    }
}

private const val LOADING_ROWS = 3
