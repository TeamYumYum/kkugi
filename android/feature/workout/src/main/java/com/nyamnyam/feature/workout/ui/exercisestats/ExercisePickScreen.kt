package com.nyamnyam.feature.workout.ui.exercisestats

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.ui.recordlist.RecordFaint
import com.nyamnyam.feature.workout.ui.recordlist.RecordFainter
import com.nyamnyam.feature.workout.ui.recordlist.gFailedNotice

/**
 * 운동 고르기(화면 설계 2 W53). 위 검색은 한 적 있는 운동 안에서만 찾고, 아래는 최근에 한 운동을 최근 순서로 보인다.
 * 줄 오른쪽은 대표 PR(가장 최근에 세운 현재 PR)이고, 횟수·시간으로 기록하는 운동은 PR이 없어 "—"다. 상태와 콜백만 받는다
 */
@Composable
fun ExercisePickScreen(
    uiState: ExercisePickUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onRetry: () -> Unit = {},
    onOpenExercise: (Long) -> Unit = {},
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
            uiState.rows.isEmpty() -> pickEmpty(Modifier.weight(1f))
            else ->
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    item(key = "search") { pickSearch(uiState.query, onQueryChange) }
                    item(key = "head") {
                        statsSectionHead(stringResource(R.string.w_stats_recent), stringResource(R.string.w_stats_current_pr))
                    }
                    item(key = "rows") {
                        GCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(start = 14.dp, end = 12.dp),
                            verticalSpacing = 0.dp,
                        ) {
                            val rows = uiState.visibleRows
                            if (rows.isEmpty()) {
                                GText(
                                    stringResource(R.string.w_stats_no_match),
                                    Modifier.padding(vertical = 14.dp),
                                    style = GTheme.typography.caption.copy(fontSize = 12.sp),
                                    color = GTheme.colors.muted,
                                )
                            }
                            rows.forEachIndexed { index, row ->
                                if (index > 0) HorizontalDivider(thickness = GTheme.spacing.hairline, color = GTheme.colors.line)
                                pickRow(row) { onOpenExercise(row.pick.exerciseId) }
                            }
                        }
                    }
                    statsLimitNote(uiState.serverChecked, uiState.truncated)?.let { note -> item(key = "limit") { note() } }
                }
        }
    }
}

/** 시안 `.fsearch`: 높이 44 흰 칸, 모서리 14, 돋보기 18과 13.5px 글자 */
@Composable
private fun pickSearch(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val label = stringResource(R.string.w_stats_search)
    val colors = GTheme.colors
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = GTheme.typography.body.copy(fontSize = 13.5.sp, color = colors.text),
        cursorBrush = SolidColor(colors.primaryInk),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        decorationBox = { inner ->
            GCard(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                verticalSpacing = 0.dp,
            ) {
                Row(
                    Modifier.heightIn(min = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GIcon("search", null, tint = colors.muted, size = 18.dp)
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) GText(label, style = GTheme.typography.body.copy(fontSize = 13.5.sp), color = colors.muted)
                        inner()
                    }
                }
            }
        },
    )
}

/** 시안 `pickScr` 줄: 이름 600, 아래 "가슴 · 10월 27일 · 횟수 기록", 오른쪽 "8회 82.5kg"(맨몸 추가는 "10회 +10kg"·"10회 맨몸") 또는 "—" */
@Composable
private fun pickRow(
    row: ExercisePickRow,
    onClick: () -> Unit,
) {
    val pick = row.pick
    val sub =
        listOfNotNull(
            row.bodyPart?.let { stringResource(it.labelRes()) },
            pick.lastDate.statsMonthDay(),
            when (pick.recordType) {
                RecordType.WEIGHT_REPS -> null
                RecordType.REPS -> stringResource(R.string.w_stats_reps_record)
                RecordType.DURATION -> stringResource(R.string.w_stats_duration_record)
            },
        ).joinToString(" · ")
    val pr = row.pr
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            GText(
                pick.name,
                style = GTheme.typography.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            GText(sub, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted, maxLines = 1)
        }
        when {
            pr != null ->
                GText(
                    stringResource(R.string.w_stats_pr_short, pr.reps, prWeightLabel(pr.weightKg, pick.weightType)),
                    style =
                        GTheme.typography.caption
                            .copy(fontSize = 12.sp)
                            .gNum(),
                    color = GTheme.colors.subtleText,
                )
            row.prLoaded ->
                GText(
                    stringResource(R.string.w_record_none),
                    style = GTheme.typography.caption.copy(fontSize = 12.sp),
                    color = RecordFainter,
                )
        }
        GIcon("chev", null, tint = RecordFaint, size = 13.dp)
    }
}

/** 한 운동이 하나도 없을 때. 기록 목록의 W15와 같은 모양이다 */
@Composable
private fun pickEmpty(modifier: Modifier) {
    Box(modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter).padding(bottom = 80.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GCharacter("sleep", Modifier.size(110.dp), contentDescription = null)
            GText(
                stringResource(R.string.record_empty_title),
                style = GTheme.typography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
            )
            GText(
                stringResource(R.string.w_stats_empty_message),
                style = GTheme.typography.caption.copy(fontSize = 12.sp),
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 시안의 작은 머리 줄: 왼쪽 12.5px 600 #495057, 오른쪽 11.5px 회색 */
@Composable
internal fun statsSectionHead(
    title: String,
    trailing: String,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        GText(
            title,
            Modifier.weight(1f),
            style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = GTheme.colors.subtleText,
        )
        GText(trailing, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted)
    }
}

/** 읽은 범위가 모자랄 때만 맨 아래에 한 줄로 알린다. 시안에 없는 줄이라 남는 자리에 둔다 */
internal fun statsLimitNote(
    serverChecked: Boolean,
    truncated: Boolean,
): (@Composable () -> Unit)? {
    val res =
        when {
            !serverChecked -> R.string.w_stats_limit_offline
            truncated -> R.string.w_stats_limit_truncated
            else -> return null
        }
    return {
        GText(stringResource(res), style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted)
    }
}

@Composable
internal fun statsLoading() {
    val description = stringResource(R.string.record_loading_description)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter, vertical = 6.dp).semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 44.dp))
        KkugiSkeleton(Modifier.fillMaxWidth().heightIn(min = 200.dp).background(GTheme.colors.background, RoundedCornerShape(16.dp)))
    }
}
