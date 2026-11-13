package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** 펼친 달력의 테스트 태그 */
internal const val MEAL_MONTH_CALENDAR_TAG = "mealMonthCalendar"

/**
 * 날짜 띠와 펼친 달력의 페이지 상태. 보이는 주·달은 화면 상태이고, 고른 날짜는 ViewModel이 가진다.
 * 오늘이 든 주와 달이 각 페이저의 마지막 페이지라 미래로는 넘어가지 않는다.
 */
@Stable
internal class MealDatePagerState(
    val today: LocalDate,
    val week: PagerState,
    val month: PagerState,
) {
    private val todayMonday = mondayOf(today)
    private val todayMonth = YearMonth.from(today)

    val lastWeekPage: Int get() = WEEK_PAGES - 1
    val lastMonthPage: Int get() = MONTH_PAGES - 1

    fun weekStart(page: Int): LocalDate = todayMonday.minusWeeks((lastWeekPage - page).toLong())

    fun weekPageOf(date: LocalDate): Int =
        (lastWeekPage - ChronoUnit.WEEKS.between(mondayOf(date), todayMonday).toInt()).coerceIn(0, lastWeekPage)

    fun month(page: Int): YearMonth = todayMonth.minusMonths((lastMonthPage - page).toLong())

    fun monthPageOf(date: LocalDate): Int =
        (lastMonthPage - ChronoUnit.MONTHS.between(YearMonth.from(date), todayMonth).toInt()).coerceIn(0, lastMonthPage)

    companion object {
        /** 날짜 띠가 거슬러 갈 수 있는 주 수(약 10년) */
        const val WEEK_PAGES = 520

        /** 펼친 달력이 거슬러 갈 수 있는 달 수(10년) */
        const val MONTH_PAGES = 120
    }
}

internal fun mondayOf(date: LocalDate): LocalDate = date.minusDays((date.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())

/**
 * 날짜 띠(`dstrip`)와 그 아래 펼치기 단추. 밀면 보이는 주만 바뀌고 고른 날짜는 그대로이며, 날짜를 눌러야 [onDateSelected]를 부른다.
 * 펼치면 날짜 띠 자리에 한 달 달력이 펼쳐지고(M18), 날짜를 고르면 다시 접힌다.
 */
@Composable
internal fun MealDateStrip(
    selectedDate: LocalDate,
    pagers: MealDatePagerState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onDateSelected: (LocalDate) -> Unit,
) {
    // 다른 곳(달력, 오늘 알약)에서 고른 날짜가 바뀌면 날짜 띠를 그 주로 옮긴다. 밀기만 했을 때는 고른 날짜가 그대로라 움직이지 않는다
    LaunchedEffect(selectedDate) {
        val page = pagers.weekPageOf(selectedDate)
        if (pagers.week.currentPage != page) pagers.week.animateScrollToPage(page)
    }
    val pick: (LocalDate) -> Unit = { date ->
        onExpandedChange(false)
        onDateSelected(date)
    }
    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(visible = !expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            WeekPager(selectedDate, pagers, pick)
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            MonthCalendar(selectedDate, pagers, pick)
        }
        ExpandToggle(expanded) { onExpandedChange(!expanded) }
    }
}

/** 주 단위 페이저. 접근성 사용자 지정 동작으로도 이전 주·다음 주로 넘긴다 */
@Composable
private fun WeekPager(
    selectedDate: LocalDate,
    pagers: MealDatePagerState,
    onPick: (LocalDate) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pager = pagers.week
    HorizontalPager(
        state = pager,
        modifier =
            Modifier.fillMaxWidth().semantics {
                customActions =
                    listOfNotNull(
                        if (pager.currentPage > 0) {
                            CustomAccessibilityAction("이전 주") {
                                scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
                                true
                            }
                        } else {
                            null
                        },
                        if (pager.currentPage < pagers.lastWeekPage) {
                            CustomAccessibilityAction("다음 주") {
                                scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                                true
                            }
                        } else {
                            null
                        },
                    )
            },
    ) { page ->
        val monday = pagers.weekStart(page)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            (0L until DAYS_IN_WEEK).map(monday::plusDays).forEach { date ->
                DayCell(
                    date = date,
                    modifier = Modifier.weight(1f),
                    selected = date == selectedDate,
                    today = date == pagers.today,
                    future = date > pagers.today,
                    onClick = { onPick(date) },
                )
            }
        }
    }
}

/**
 * `.dd`: 위아래 5, 모서리 12. 위 숫자 14px 500 #868E96(미래 #C5CCD3), 아래 요일 10px #ADB5BD(오늘이면 `오늘`).
 * 고른 날은 #E7ECF2 알약, 숫자 #1F2328 700, 요일 #495057 500. 고르지 않은 오늘은 진한 파랑이다. 미래는 누를 수 없다
 */
@Composable
private fun DayCell(
    date: LocalDate,
    modifier: Modifier,
    selected: Boolean,
    today: Boolean,
    future: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) DAY_SELECTED else colors.transparent)
            .selectable(selected = selected, enabled = !future, role = Role.Button, onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GText(
            date.dayOfMonth.toString(),
            style =
                GTheme.typography.body
                    .copy(fontSize = 14.sp, fontWeight = if (selected || today) FontWeight.Bold else FontWeight.Medium, lineHeight = 1.3.em)
                    .gNum(),
            color =
                when {
                    selected -> colors.text
                    today -> colors.primaryInk
                    future -> DAY_FUTURE
                    else -> colors.muted
                },
        )
        GText(
            if (today) "오늘" else DAY_LABELS[date.dayOfWeek.value - 1],
            style =
                GTheme.typography.body.copy(
                    fontSize = 10.sp,
                    fontWeight =
                        if (selected ||
                            today
                        ) {
                            FontWeight.Medium
                        } else {
                            FontWeight.Normal
                        },
                ),
            color =
                when {
                    selected -> TEXT_SECOND
                    today -> colors.primaryInk
                    else -> colors.disabled
                },
        )
    }
}

/** M18 한 달 달력: 머리(‹ 2026년 11월 ›)와 7열 날짜. 밀거나 ‹ ›로 달을 옮긴다. 오늘이 든 달에서는 ›가 꺼진다 */
@Composable
private fun MonthCalendar(
    selectedDate: LocalDate,
    pagers: MealDatePagerState,
    onPick: (LocalDate) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pager = pagers.month
    Column(Modifier.fillMaxWidth().testTag(MEAL_MONTH_CALENDAR_TAG), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            MonthArrow("back", "이전 달", enabled = pager.currentPage > 0) {
                scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
            }
            Spacer(Modifier.weight(1f))
            val month = pagers.month(pager.currentPage)
            GText(
                "${month.year}년 ${month.monthValue}월",
                Modifier.semantics { heading() },
                style = GTheme.typography.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.weight(1f))
            MonthArrow("chev", "다음 달", enabled = pager.currentPage < pagers.lastMonthPage) {
                scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
            MonthGrid(pagers.month(page), selectedDate, pagers.today, onPick)
        }
    }
}

@Composable
private fun MonthArrow(
    icon: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, null, tint = if (enabled) TEXT_SECOND else ARROW_OFF, size = 16.dp)
    }
}

/**
 * `.fcal`: 요일 머리(10.5px)와 날짜 칸. 날짜 띠([DayCell])와 같은 느낌이 나도록 칸 높이 [MONTH_CELL_HEIGHT], 모서리 12, 숫자 14px를 쓴다.
 * 고른 날과 오늘은 700, 나머지는 500이다. 고른 날은 #E7ECF2, 고르지 않은 오늘은 진한 파랑, 미래는 흐리고 누를 수 없다
 */
@Composable
private fun MonthGrid(
    month: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
) {
    val colors = GTheme.colors
    val lead = month.atDay(1).dayOfWeek.value - 1
    val cells: List<LocalDate?> = List(lead) { null } + (1..month.lengthOfMonth()).map(month::atDay)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            DAY_LABELS.forEach { label ->
                GText(
                    label,
                    Modifier.weight(1f).height(20.dp),
                    style = GTheme.typography.body.copy(fontSize = 10.5.sp, textAlign = TextAlign.Center),
                    color = colors.muted,
                )
            }
        }
        cells.chunked(DAYS_IN_WEEK.toInt()).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val selected = date == selectedDate
                        val future = date > today
                        Box(
                            Modifier
                                .weight(1f)
                                .height(MONTH_CELL_HEIGHT)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) DAY_SELECTED else colors.transparent)
                                .selectable(selected = selected, enabled = !future, role = Role.Button) { onPick(date) }
                                .semantics { contentDescription = "${date.monthValue}월 ${date.dayOfMonth}일" },
                            contentAlignment = Alignment.Center,
                        ) {
                            GText(
                                date.dayOfMonth.toString(),
                                style =
                                    GTheme.typography.body
                                        .copy(
                                            fontSize = 14.sp,
                                            fontWeight = if (selected || date == today) FontWeight.Bold else FontWeight.Medium,
                                        ).gNum(),
                                color =
                                    when {
                                        selected -> colors.text
                                        date == today -> colors.primaryInk
                                        future -> DAY_FUTURE
                                        else -> TEXT_SECOND
                                    },
                            )
                        }
                    }
                }
                repeat(DAYS_IN_WEEK.toInt() - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 날짜 띠 아래 펼치기 단추(폭 44, 높이 18, `down` 16). 펼치면 위를 향한다 */
@Composable
private fun ExpandToggle(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "expandArrow")
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .width(44.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = if (expanded) "달력 접기" else "달력 펼치기" },
            contentAlignment = Alignment.Center,
        ) {
            GIcon("down", null, tint = GTheme.colors.disabled, size = 16.dp, modifier = Modifier.rotate(angle))
        }
    }
}

private const val DAYS_IN_WEEK = 7L

/** 펼친 달력의 날짜 칸 높이. 날짜 띠의 고른 칸(약 42)과 비슷하고 폭(약 46)에 가까운 정사각형이다 */
private val MONTH_CELL_HEIGHT = 40.dp
internal val DAY_LABELS = listOf("월", "화", "수", "목", "금", "토", "일")

/** `.dd.on` 바탕 */
private val DAY_SELECTED = Color(0xFFE7ECF2)

/** `.dd.fut b` */
private val DAY_FUTURE = Color(0xFFC5CCD3)

/** 꺼진 달 이동 화살표 */
private val ARROW_OFF = Color(0xFFD5DAE0)
