package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.ExerciseDay
import com.nyamnyam.feature.workout.data.estimatedOneRepMax
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.ui.recordlist.RecordChipGray
import com.nyamnyam.feature.workout.ui.recordlist.RecordFaint
import com.nyamnyam.feature.workout.ui.recordlist.RecordNewPill
import com.nyamnyam.feature.workout.ui.recordlist.RecordOutline
import com.nyamnyam.feature.workout.ui.recordlist.gFailedNotice
import com.nyamnyam.feature.workout.ui.recordlist.withJosa
import java.math.BigDecimal

/**
 * 한 운동의 변화와 현재 PR(화면 설계 2 W54·W55·W56·W57). 위에 운동 이름과 "가슴 · 바벨 · 무게와 횟수", 아래에 변화·현재 PR 탭을 둔다.
 * 변화는 "최고 무게"(선, W54)와 "볼륨"(막대, W55) 칩으로 바꾸고, 그래프 위 큰 숫자는 고른 날(기본은 가장 최근 날)의 값이다.
 * "날짜별"은 최근 다섯 날(더 보기로 모두)이고 누르면 그날 기록 상세로 간다. 현재 PR(W56)은 반복 횟수마다 가장 무거운 기록이다.
 * 무게가 없는 운동(W57)은 빈 그래프 대신 이유를 알리고 날짜별 세트 값을 보인다. 상태와 콜백만 받는다
 *
 * @param onOpenDay 날짜별 줄. 값은 그날 기록의 세션 ID와 서버 ID다
 * @param onOpenPr 현재 PR 줄. 값은 그 기록을 세운 서버 세션 ID다
 */
@Composable
fun ExerciseStatsScreen(
    uiState: ExerciseStatsUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onTab: (StatsTab) -> Unit = {},
    onMetric: (StatsMetric) -> Unit = {},
    onSelectDay: (Int) -> Unit = {},
    onRetryPrs: () -> Unit = {},
    onOpenDay: (String, Long?) -> Unit = { _, _ -> },
    onOpenPr: (Long) -> Unit = {},
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(
            title = stringResource(R.string.w_stats_title),
            modifier = Modifier.padding(horizontal = GTheme.spacing.gutter),
            onBack = onBack,
        )
        when {
            uiState.isLoading -> statsLoading()
            uiState.failed -> gFailedNotice(stringResource(R.string.record_load_failed), onRetry)
            else ->
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    item(key = "head") { statsHead(uiState) }
                    item(key = "tabs") { statsTabs(uiState.tab, onTab) }
                    when {
                        !uiState.weighted -> {
                            item(key = "noweight") { statsNoWeight(uiState) }
                            item(key = "days-head") {
                                statsSectionHead(
                                    stringResource(R.string.w_stats_by_day),
                                    stringResource(
                                        if (uiState.recordType ==
                                            RecordType.DURATION
                                        ) {
                                            R.string.w_stats_per_set_seconds
                                        } else {
                                            R.string.w_stats_per_set_reps
                                        },
                                    ),
                                )
                            }
                            item(key = "days") { statsSetDays(uiState, onOpenDay) }
                        }
                        uiState.tab == StatsTab.CHANGE -> {
                            item(key = "chart") { statsChartCard(uiState, onMetric, onSelectDay) }
                            if (uiState.metric == StatsMetric.VOLUME) {
                                item(key = "volume-note") {
                                    GText(
                                        stringResource(R.string.w_stats_volume_note),
                                        style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                                        color = GTheme.colors.muted,
                                    )
                                }
                            }
                            item(key = "days-head") {
                                statsSectionHead(
                                    stringResource(R.string.w_stats_by_day),
                                    stringResource(R.string.w_stats_weight_and_volume),
                                )
                            }
                            item(key = "days") { statsWeightDays(uiState, onOpenDay) }
                        }
                        else -> item(key = "pr") { statsPrTab(uiState, onRetryPrs, onOpenPr) }
                    }
                    statsLimitNote(uiState.serverChecked, uiState.truncated)?.let { note -> item(key = "limit") { note() } }
                }
        }
    }
}

/** 시안 `exHead`: 19px 굵은 이름과 "가슴 · 바벨 · 무게와 횟수" */
@Composable
private fun statsHead(uiState: ExerciseStatsUiState) {
    val sub =
        listOfNotNull(
            uiState.bodyPart?.let { stringResource(it.labelRes()) },
            uiState.equipment?.let { stringResource(it.labelRes()) },
            stringResource(
                when (uiState.recordType) {
                    RecordType.WEIGHT_REPS -> R.string.w_stats_type_weight_reps
                    RecordType.REPS -> R.string.w_stats_type_reps
                    RecordType.DURATION -> R.string.w_stats_type_duration
                },
            ),
        ).joinToString(" · ")
    Column {
        GText(
            uiState.name,
            Modifier.semantics { heading() },
            style = GTheme.typography.body.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold),
        )
        GText(sub, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted)
    }
}

/** 시안 `tabs2`: 회색 바탕 안의 두 칸. 고른 칸은 흰 바탕과 굵은 글자다 */
@Composable
private fun statsTabs(
    tab: StatsTab,
    onTab: (StatsTab) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(RecordChipGray, RoundedCornerShape(12.dp))
            .padding(3.dp),
    ) {
        listOf(StatsTab.CHANGE to R.string.w_stats_tab_change, StatsTab.PR to R.string.w_stats_tab_pr).forEach { (value, label) ->
            val on = value == tab
            val shape = RoundedCornerShape(9.dp)
            Box(
                Modifier
                    .weight(1f)
                    .height(32.dp)
                    .then(
                        if (on) {
                            Modifier.gCssShadow(
                                shape,
                                GCssShadow(y = 1.dp, blur = 3.dp, color = GTheme.colors.text.copy(alpha = 0.08f)),
                            )
                        } else {
                            Modifier
                        },
                    ).clip(shape)
                    .background(if (on) GTheme.colors.surface else RecordChipGray)
                    .clickable(role = Role.Tab) { onTab(value) }
                    .semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) {
                GText(
                    stringResource(label),
                    style = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                    color = if (on) GTheme.colors.text else GTheme.colors.muted,
                )
            }
        }
    }
}

/** 변화 카드: 최고 무게·볼륨 칩, 고른 날의 큰 숫자와 날짜, 그래프(W54·W55) */
@Composable
private fun statsChartCard(
    uiState: ExerciseStatsUiState,
    onMetric: (StatsMetric) -> Unit,
    onSelectDay: (Int) -> Unit,
) {
    val days = uiState.days
    val day = uiState.selectedDay
    val selected = uiState.selectedIndex ?: days.lastIndex
    GCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
        verticalSpacing = 0.dp,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            statsMetricChip(
                stringResource(R.string.w_stats_max_weight),
                uiState.metric == StatsMetric.MAX_WEIGHT,
            ) { onMetric(StatsMetric.MAX_WEIGHT) }
            statsMetricChip(stringResource(R.string.w_stats_volume), uiState.metric == StatsMetric.VOLUME) { onMetric(StatsMetric.VOLUME) }
        }
        if (day == null) {
            GText(
                stringResource(R.string.w_stats_no_days),
                Modifier.padding(vertical = 24.dp),
                style = GTheme.typography.caption.copy(fontSize = 12.sp),
                color = GTheme.colors.muted,
            )
            return@GCard
        }
        val value =
            if (uiState.metric == StatsMetric.MAX_WEIGHT) {
                day.maxWeightKg?.statsKg() ?: stringResource(R.string.w_record_none)
            } else {
                day.volumeKg.statsVolume()
            }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
            GText(
                value,
                style =
                    GTheme.typography.body
                        .copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        .gNum(),
            )
            GText(
                stringResource(R.string.w_stats_kg),
                Modifier.padding(start = 4.dp, bottom = 3.dp),
                style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                color = GTheme.colors.muted,
            )
            uiState.selectedChange?.let { statsChangePill(it, uiState.metric, Modifier.padding(start = 8.dp, bottom = 3.dp)) }
            Box(Modifier.weight(1f))
            GText(
                stringResource(R.string.w_stats_selected_day, day.date.statsMonthDay()),
                Modifier.padding(bottom = 3.dp),
                style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                color = GTheme.colors.muted,
            )
        }
        val shown = days.takeLast(CHART_DAYS)
        val offset = days.size - shown.size
        val chartSelected = (selected - offset).coerceIn(0, shown.lastIndex)
        if (uiState.metric == StatsMetric.MAX_WEIGHT) {
            val points = shown.filter { it.maxWeightKg != null }
            val description =
                stringResource(
                    R.string.w_stats_line_description,
                    uiState.name,
                    shown.first().date.statsMonthDay(),
                    shown.last().date.statsMonthDay(),
                    day.maxWeightKg?.statsKg().orEmpty(),
                )
            ExerciseLineChart(
                points = points.map { ChartPoint(it.date.statsShort(), it.maxWeightKg!!.toDouble()) },
                selected = points.indexOf(days.getOrNull(selected)).takeIf { it >= 0 } ?: points.lastIndex,
                unit = stringResource(R.string.w_stats_kg),
                description = description,
                onSelect = { onSelectDay(days.indexOf(points[it])) },
            )
        } else {
            val description =
                stringResource(R.string.w_stats_bar_description, uiState.name, day.date.statsMonthDay(), day.volumeKg.statsVolume())
            ExerciseBarChart(
                points = shown.map { ChartPoint(it.date.statsShort(), it.volumeKg.toDouble()) },
                selected = chartSelected,
                description = description,
                onSelect = { onSelectDay(offset + it) },
            )
        }
        GText(
            stringResource(R.string.w_stats_chart_range, CHART_DAYS),
            Modifier.fillMaxWidth().padding(top = 4.dp),
            style = GTheme.typography.caption.copy(fontSize = 11.sp),
            color = GTheme.colors.muted,
            textAlign = TextAlign.End,
        )
    }
}

/** 큰 숫자 옆 차이 칩: 늘면 파랑 "지난번보다 +2.5kg", 같으면 회색 "지난번과 같아요", 줄면 회색 "지난번보다 −5kg" */
@Composable
private fun statsChangePill(
    change: BigDecimal,
    metric: StatsMetric,
    modifier: Modifier = Modifier,
) {
    val amount = change.abs().let { if (metric == StatsMetric.MAX_WEIGHT) it.statsKg() else it.statsVolume() }
    val up = change.signum() > 0
    val text =
        when (change.signum()) {
            1 -> stringResource(R.string.w_stats_change_up, amount)
            0 -> stringResource(R.string.w_stats_change_same)
            else -> stringResource(R.string.w_stats_change_down, amount)
        }
    GText(
        text,
        modifier
            .background(if (up) GTheme.colors.primarySoft else RecordChipGray, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style =
            GTheme.typography.caption
                .copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                .gNum(),
        color = if (up) GTheme.colors.primaryInk else GTheme.colors.subtleText,
        maxLines = 1,
    )
}

/** 시안 `.fchip`(높이 28, 12px). 고른 칩은 회색 바탕, 아니면 회색 테두리다 */
@Composable
private fun statsMetricChip(
    text: String,
    on: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .height(28.dp)
            .clip(CircleShape)
            .then(if (on) Modifier.background(GTheme.colors.neutral) else Modifier.border(1.dp, RecordOutline, CircleShape))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        GText(
            text,
            style = GTheme.typography.body.copy(fontSize = 12.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
            color = if (on) GTheme.colors.text else GTheme.colors.subtleText,
        )
    }
}

/** 날짜별(W54·W55): 최근 날들의 "10/27 화", 최고 무게, 볼륨. 고른 지표 쪽이 굵다 */
@Composable
private fun statsWeightDays(
    uiState: ExerciseStatsUiState,
    onOpenDay: (String, Long?) -> Unit,
) {
    val weight = uiState.metric == StatsMetric.MAX_WEIGHT
    statsDayRows(uiState.days, { day ->
        GText(
            day.maxWeightKg?.let { stringResource(R.string.w_stats_kg_value, it.statsKg()) } ?: stringResource(R.string.w_record_none),
            style = statsValueStyle(weight),
            color = if (weight) GTheme.colors.text else GTheme.colors.muted,
        )
        Box(Modifier.weight(1f))
        GText(
            stringResource(R.string.w_stats_kg_value, day.volumeKg.statsVolume()),
            style = statsValueStyle(!weight),
            color = if (!weight) GTheme.colors.text else GTheme.colors.muted,
        )
        GIcon("chev", null, tint = RecordFaint, size = 13.dp)
    }, onOpenDay)
}

/** 날짜별(W57): 세트마다 횟수 "10 · 10 · 8회" 또는 시간 "60 · 60초" */
@Composable
private fun statsSetDays(
    uiState: ExerciseStatsUiState,
    onOpenDay: (String, Long?) -> Unit,
) {
    val unit = stringResource(if (uiState.recordType == RecordType.DURATION) R.string.w_stats_seconds_unit else R.string.w_stats_reps_unit)
    statsDayRows(
        uiState.days,
        { day ->
            GText(day.setValues.joinToString(" · ") + unit, style = statsValueStyle(true))
            Box(Modifier.weight(1f))
            GIcon("chev", null, tint = RecordFaint, size = 13.dp)
        },
        onOpenDay,
    )
}

@Composable
private fun statsValueStyle(bold: Boolean) =
    GTheme.typography.body
        .copy(fontSize = 13.5.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        .gNum()

/** 최근 다섯 날의 줄과 "날짜 더 보기 · N개"(누르면 모든 날). 줄을 누르면 그날 기록 상세(W9′)로 간다 */
@Composable
private fun statsDayRows(
    days: List<ExerciseDay>,
    content: @Composable RowScope.(ExerciseDay) -> Unit,
    onOpenDay: (String, Long?) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val recent = (if (expanded) days else days.takeLast(RECENT_DAYS)).reversed()
    GCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 12.dp),
        verticalSpacing = 0.dp,
    ) {
        if (recent.isEmpty()) {
            GText(
                stringResource(R.string.w_stats_no_days),
                Modifier.padding(vertical = 14.dp),
                style = GTheme.typography.caption.copy(fontSize = 12.sp),
                color = GTheme.colors.muted,
            )
        }
        recent.forEachIndexed { index, day ->
            if (index > 0) HorizontalDivider(thickness = GTheme.spacing.hairline, color = GTheme.colors.line)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .clickable(role = Role.Button) { onOpenDay(day.clientId, day.serverId) },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GText(
                    day.date.statsShortWithDay(),
                    Modifier.width(62.dp),
                    style =
                        GTheme.typography.body
                            .copy(fontSize = 12.5.sp)
                            .gNum(),
                    color = GTheme.colors.subtleText,
                )
                content(day)
            }
        }
        val hidden = days.size - recent.size
        if (hidden > 0) {
            HorizontalDivider(thickness = GTheme.spacing.hairline, color = GTheme.colors.line)
            GText(
                stringResource(R.string.w_stats_more_days, hidden),
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .clickable(role = Role.Button) { expanded = true }
                    .padding(vertical = 12.dp),
                style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                color = GTheme.colors.primaryInk,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 현재 PR(W56): 같은 횟수끼리만 비교한다는 기준, 횟수마다 가장 무거운 기록, 이번 운동에서 세운 줄의 "새 기록",
 * 추정 최대 1회(참고 값), 맨몸과 시간 기록은 세지 않는다는 안내
 */
@Composable
private fun statsPrTab(
    uiState: ExerciseStatsUiState,
    onRetry: () -> Unit,
    onOpenPr: (Long) -> Unit,
) {
    val prs = uiState.prs
    if (!uiState.showsPr) {
        statsAssistanceNote()
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        GText(
            stringResource(R.string.w_stats_pr_rule),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
            color = GTheme.colors.muted,
        )
        when {
            prs.isLoading -> GText(stringResource(R.string.personal_records_loading), color = GTheme.colors.muted)
            prs.failed -> {
                GCallout(text = stringResource(R.string.personal_records_failed), modifier = Modifier.fillMaxWidth())
                GButton(stringResource(R.string.record_retry), onRetry, tone = GButtonTone.Neutral)
            }
            prs.records.isEmpty() -> GText(stringResource(R.string.personal_records_empty), color = GTheme.colors.muted)
            else -> {
                GCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(start = 14.dp, end = 12.dp),
                    verticalSpacing = 0.dp,
                ) {
                    prs.records.forEachIndexed { index, record ->
                        if (index > 0) HorizontalDivider(thickness = GTheme.spacing.hairline, color = GTheme.colors.line)
                        statsPrRow(
                            record,
                            uiState.weightType,
                            isNew = record.kind == PersonalRecordResponse.Kind.RECORD && record.sessionId == uiState.newRecordSessionId,
                        ) { onOpenPr(record.sessionId) }
                    }
                }
                estimatedOneRepMax(prs.records)?.takeIf { uiState.showsOneRepMax }?.let { max ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(GTheme.colors.neutral, RoundedCornerShape(GTheme.radius.card))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GIcon("trophy", null, size = 18.dp)
                        Column(Modifier.weight(1f)) {
                            GText(
                                stringResource(R.string.w_stats_one_rep_max, max.weightKg.statsKg()),
                                style =
                                    GTheme.typography.body
                                        .copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        .gNum(),
                                color = GTheme.colors.subtleText,
                            )
                            GText(
                                stringResource(R.string.w_stats_one_rep_max_note, max.from.weightKg.statsKg(), max.from.reps),
                                style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                                color = GTheme.colors.muted,
                            )
                        }
                    }
                }
            }
        }
        // 맨몸 추가는 PR을 세므로 "맨몸은 세지 않는다" 대신 더한 무게로 비교한다고 적는다(D25)
        val scope = if (uiState.weightType == WeightType.ADDITIONAL) R.string.w_stats_pr_scope_additional else R.string.w_stats_pr_scope
        GText(
            stringResource(scope),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
            color = GTheme.colors.muted,
        )
    }
}

@Composable
private fun statsPrRow(
    record: PersonalRecordResponse,
    weightType: WeightType,
    isNew: Boolean,
    onClick: () -> Unit,
) {
    val reps = stringResource(R.string.record_value_reps, record.reps)
    val weight = prWeightLabel(record.weightKg, weightType)
    val date = record.achievedAt.statsAchievedDay()
    val description = listOfNotNull(reps, weight, date, if (isNew) stringResource(R.string.record_new_record) else null).joinToString(", ")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            reps,
            Modifier.width(40.dp),
            style =
                GTheme.typography.body
                    .copy(fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    .gNum(),
            color = GTheme.colors.subtleText,
        )
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    weight,
                    style =
                        GTheme.typography.body
                            .copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            .gNum(),
                )
                if (isNew) RecordNewPill()
            }
            GText(date, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted)
        }
        GIcon("chev", null, tint = RecordFaint, size = 13.dp)
    }
}

/** PR 무게. 맨몸 추가는 더한 무게만 적어(D25) 0이면 "맨몸", 아니면 "+10kg"이고, 그 밖은 "82.5kg"이다 */
@Composable
internal fun prWeightLabel(
    weightKg: BigDecimal,
    weightType: WeightType,
): String =
    when {
        weightType != WeightType.ADDITIONAL -> stringResource(R.string.w_stats_kg_value, weightKg.statsKg())
        weightKg.signum() == 0 -> stringResource(R.string.w_stats_bodyweight)
        else -> stringResource(R.string.w_stats_added_kg_value, weightKg.statsKg())
    }

/** 보조 무게 운동의 현재 PR 탭. 서버는 보조가 큰(쉬운) 세트를 PR로 세므로 줄 대신 이유를 적는다(D26, Q-WORKOUT-25) */
@Composable
private fun statsAssistanceNote() {
    GCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
        verticalSpacing = 4.dp,
    ) {
        GText(
            stringResource(R.string.w_stats_pr_assistance),
            style = GTheme.typography.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
        )
        GText(
            stringResource(R.string.w_stats_pr_assistance_reason),
            style = GTheme.typography.caption.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
            color = GTheme.colors.muted,
        )
    }
}

/** W57: 무게가 없는 운동은 빈 그래프 대신 이유를 알린다(Q-WORKOUT-25) */
@Composable
private fun statsNoWeight(uiState: ExerciseStatsUiState) {
    GCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
        verticalSpacing = 6.dp,
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GCharacter("f-q", Modifier.size(64.dp), contentDescription = null)
            GText(
                stringResource(R.string.w_stats_no_weight_title),
                style = GTheme.typography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
            )
            GText(
                stringResource(
                    if (uiState.recordType == RecordType.DURATION) R.string.w_stats_no_weight_duration else R.string.w_stats_no_weight_reps,
                    uiState.name.withJosa("은", "는"),
                ),
                style = GTheme.typography.caption.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 그래프에 그리는 최근 날 수. 기간 고르기는 요구사항에 없어 최근 날만 그린다 */
private const val CHART_DAYS = 10

/** 처음 보이는 날짜별 줄 수. 더 있으면 "날짜 더 보기"로 모두 연다 */
private const val RECENT_DAYS = 5
