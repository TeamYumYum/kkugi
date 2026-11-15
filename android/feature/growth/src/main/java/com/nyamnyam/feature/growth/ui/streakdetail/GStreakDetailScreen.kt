package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import com.nyamnyam.feature.growth.ui.badges.GBadgeMedal
import com.nyamnyam.feature.growth.ui.badges.G_BADGE_MEDAL_SIZE
import com.nyamnyam.feature.growth.ui.growthhome.StreakMark
import com.nyamnyam.feature.growth.ui.growthhome.StreakMarkIcon
import java.time.YearMonth

private val GOLD_FACE = Color(0xFFF6D745)
private val GOLD_ICON = Color(0xFFAC7711)

/** 식단과 운동을 같은 월 달력에서 확인한다. 월 선택은 Route가 보존한다. */
@Composable
fun GStreakDetailScreen(
    uiState: StreakDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    selectedMonth: YearMonth? = null,
    onMonthChange: (YearMonth) -> Unit = {},
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .verticalScroll(rememberScrollState())
            .padding(GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GAppBar("스트릭", onBack = onBack)
        val content = uiState.content
        if (content == null) {
            if (uiState.hasError) {
                GText("기록을 불러오지 못했어요.")
            } else {
                CircularProgressIndicator(
                    color = GTheme.colors.primary,
                    trackColor = GTheme.colors.line,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = "스트릭 기록 불러오는 중" },
                )
            }
        } else {
            if (uiState.hasError) GCallout("최신 기록을 불러오지 못해 이전 값을 보여 드려요. 아래 다시 시도로 확인해 주세요.")
            StreakSummaryStrip(content)
            val month = (selectedMonth ?: content.currentMonth).coerceIn(content.firstMonth, content.lastMonth)
            GCard(Modifier.fillMaxWidth(), verticalSpacing = GTheme.spacing.tiny) {
                StreakCalendar(content, month, onMonthChange)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = GTheme.spacing.small)
                        .height(1.dp)
                        .background(GTheme.colors.line),
                )
                StreakLegend()
            }
            GText(
                "마일스톤",
                Modifier.fillMaxWidth().padding(top = GTheme.spacing.small).semantics { heading() },
                style = GTheme.typography.section,
            )
            StreakMilestones("식단", content.dietMilestones)
            StreakMilestones("운동", content.workoutMilestones)
            GText("이렇게 쌓이고 끊겨요", Modifier.fillMaxWidth().semantics { heading() }, style = GTheme.typography.section)
            GCallout(
                "식단은 하루 목표를 달성하면 다음 날 1일이 쌓이고, 못 지킨 날이 지나면 0일부터 다시 시작해요.\n" +
                    "운동은 주간 목표를 채우면 바로 1주가 쌓이고, 못 채운 주가 끝나면 0주가 돼요. 최고 기록은 그대로 남아요.",
            )
        }
        // 새로고침 단추는 두지 않는다. 불러오기에 실패했을 때만 다시 시도를 보인다(S15P31E101-675)
        if (uiState.hasError) GButton("다시 시도", onRefresh, enabled = !uiState.isLoading)
        GButton("닫기", onBack, Modifier.fillMaxWidth())
    }
}

/** 식단·운동 스트릭을 흰 띠 하나에 반씩 나눠 보인다. 그림은 달력·성장 길과 같은 포크·덤벨이다 */
@Composable
private fun StreakSummaryStrip(content: StreakDetailContent) {
    GCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = GTheme.spacing.small)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            StreakSummaryHalf(
                label = "식단 스트릭",
                short = "식단",
                value = content.dietCurrent,
                unit = "일",
                best = content.dietBest,
                mark = StreakMark.DIET,
                soft = GTheme.colors.primarySoft,
                ink = GTheme.colors.primaryInk,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .padding(vertical = 4.dp)
                    .width(1.dp)
                    .background(GTheme.colors.line),
            )
            StreakSummaryHalf(
                label = "운동 스트릭",
                short = "운동",
                value = content.workoutCurrent,
                unit = "주",
                best = content.workoutBest,
                mark = StreakMark.WORKOUT,
                soft = GTheme.colors.pinkSoft,
                ink = GTheme.colors.pink,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StreakSummaryHalf(
    label: String,
    short: String,
    value: Int,
    unit: String,
    best: Int,
    mark: StreakMark,
    soft: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .padding(horizontal = GTheme.spacing.small)
            .clearAndSetSemantics { contentDescription = "$label $value$unit 연속, 최고 $best$unit" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        Box(Modifier.size(40.dp).background(soft, CircleShape), contentAlignment = Alignment.Center) {
            StreakMarkIcon(mark, 22.dp, ink)
        }
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                GText("$value", style = GTheme.typography.number)
                GText(unit, Modifier.padding(start = 2.dp, bottom = 3.dp), style = GTheme.typography.label, color = GTheme.colors.muted)
            }
            GText("$short · 최고 $best$unit", style = GTheme.typography.caption, color = GTheme.colors.muted)
        }
    }
}

@Composable
private fun StreakCalendar(
    content: StreakDetailContent,
    month: YearMonth,
    onMonth: (YearMonth) -> Unit,
) {
    val canPrev = month > content.firstMonth
    val canNext = month < content.lastMonth
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GText("${month.year}년 ${month.monthValue}월", Modifier.weight(1f).semantics { heading() }, style = GTheme.typography.section)
        IconButton(
            onClick = { onMonth(month.minusMonths(1)) },
            enabled = canPrev,
            modifier = Modifier.semantics { contentDescription = "이전 달" },
        ) { GIcon("chev", null, Modifier.rotate(180f), tint = if (canPrev) GTheme.colors.text else GTheme.colors.disabled) }
        IconButton(
            onClick = { onMonth(month.plusMonths(1)) },
            enabled = canNext,
            modifier = Modifier.semantics { contentDescription = "다음 달" },
        ) { GIcon("chev", null, tint = if (canNext) GTheme.colors.text else GTheme.colors.disabled) }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = GTheme.spacing.tiny)) {
        listOf("월", "화", "수", "목", "금", "토", "일").forEach {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GText(it, style = GTheme.typography.caption, color = GTheme.colors.muted)
            }
        }
    }
    content.summary.calendarDays(month).chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            week.forEach { day ->
                Box(Modifier.weight(1f).height(CALENDAR_CELL), contentAlignment = Alignment.Center) {
                    CalendarDay(day)
                }
            }
        }
    }
}

/** 표시가 있는 날만 동그라미를 채운다. 날짜 숫자는 동그라미 위에 작게 둔다. 이전·다음 달 날짜는 흐리게 그린다(S15P31E101-675) */
@Composable
private fun CalendarDay(day: StreakCalendarDay) {
    val colors = GTheme.colors
    val marked = day.mark != StreakMark.NONE || day.weeklyGoal
    val fill =
        when {
            day.weeklyGoal -> GOLD_FACE
            day.mark == StreakMark.WORKOUT -> colors.pinkSoft
            marked -> colors.primarySoft
            else -> Color.Transparent
        }
    Column(
        Modifier
            .alpha(if (day.inMonth) 1f else OTHER_MONTH_ALPHA)
            .clearAndSetSemantics { contentDescription = day.description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GText(
            "${day.date.dayOfMonth}",
            style = GTheme.typography.caption,
            color =
                when {
                    day.isToday -> colors.primaryInk
                    day.isDimmed -> colors.disabled
                    else -> colors.muted
                },
        )
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(CALENDAR_DOT)
                .background(fill, CircleShape)
                .then(
                    when {
                        day.isToday -> Modifier.border(2.dp, colors.primary, CircleShape)
                        !marked && !day.isDimmed -> Modifier.border(1.5.dp, colors.line, CircleShape)
                        else -> Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // 식단=파랑 포크, 운동=분홍 덤벨. 주간 목표를 채운 날은 둘 다 금색이다(S15P31E101-704)
            StreakMarkIcon(
                day.mark,
                CALENDAR_ICON,
                if (day.weeklyGoal) GOLD_ICON else colors.primaryInk,
                workoutTint = if (day.weeklyGoal) GOLD_ICON else colors.pink,
            )
        }
    }
}

@Composable
private fun StreakLegend() {
    val ink = GTheme.colors.primaryInk
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        listOf(StreakMark.DIET to "식단", StreakMark.WORKOUT to "운동", StreakMark.BOTH to "둘 다").forEach { (mark, label) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val soft = if (mark == StreakMark.WORKOUT) GTheme.colors.pinkSoft else GTheme.colors.primarySoft
                Box(Modifier.size(22.dp).background(soft, CircleShape), contentAlignment = Alignment.Center) {
                    StreakMarkIcon(mark, 15.dp, ink, workoutTint = GTheme.colors.pink)
                }
                GText(label, style = GTheme.typography.caption, color = GTheme.colors.muted)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(22.dp).background(GOLD_FACE, CircleShape))
            GText("주간 목표", style = GTheme.typography.caption, color = GTheme.colors.muted)
        }
    }
}

private val CALENDAR_CELL = 58.dp

/** 이전·다음 달 날짜 칸의 불투명도. 이번 달 날짜와 구별되면서 기록 표시는 알아볼 수 있는 값이다 */
private const val OTHER_MONTH_ALPHA = 0.35f
private val CALENDAR_DOT = 36.dp
private val CALENDAR_ICON = 22.dp

// 두 스트릭의 마일스톤을 같은 방식으로 읽을 수 있도록 배치를 공유한다.
@Composable
private fun StreakMilestones(
    title: String,
    badges: List<BadgeItem>,
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        GText(title, Modifier.semantics { heading() }, style = GTheme.typography.label, color = GTheme.colors.muted)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
            maxItemsInEachRow = 4,
        ) {
            badges.forEach { badge ->
                Column(
                    Modifier.widthIn(min = G_BADGE_MEDAL_SIZE).weight(1f).clearAndSetSemantics {
                        contentDescription = BadgeTexts.description(badge, withDate = true)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
                ) {
                    GBadgeMedal(badge)
                    GText(
                        badge.name,
                        style = GTheme.typography.label,
                        color = if (badge.earned) GTheme.colors.text else GTheme.colors.muted,
                    )
                    GText(BadgeTexts.status(badge), style = GTheme.typography.caption, color = GTheme.colors.muted)
                }
            }
        }
    }
}
