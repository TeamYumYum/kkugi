package com.nyamnyam.feature.home.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GProgressRing
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/**
 * 시안 G H1·H2의 끌어올리는 오늘 요약 시트(`.gsh`). 접히면 손잡이와 머리줄만 보이고, 펼치면 [content] 카드가 나온다(S15P31E101-601 D5).
 * 머리줄을 누르거나 30dp 넘게 끌면 여닫는다. 접힌 동안에는 카드를 그리지 않아 화면 낭독기가 가려진 카드를 읽지 않는다.
 *
 * @param collapsedOffset 접혔을 때 시트를 아래로 내리는 거리(px). 펼치면 0이다
 * @param onPeekHeight 접혔을 때 보일 높이(손잡이와 머리줄, px)를 알린다. 화면이 시트 높이를 정할 때 쓴다
 */
@Composable
internal fun GHomeSummarySheet(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    collapsedOffset: Float,
    reportWeek: LocalDate?,
    onOpenWeeklyReport: (LocalDate) -> Unit,
    onPeekHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(if (expanded) 0f else collapsedOffset) }
    var dragging by remember { mutableStateOf(false) }
    var dragStart by remember { mutableFloatStateOf(0f) }
    var settledExpanded by remember { mutableStateOf(expanded) }
    val threshold = with(LocalDensity.current) { DRAG_THRESHOLD.toPx() }
    // 열림이 바뀔 때만 움직인다. 배너가 생기거나 글자가 커져 높이만 바뀌면 바로 맞춘다(리뷰 F1)
    LaunchedEffect(expanded, collapsedOffset) {
        if (dragging) return@LaunchedEffect
        val target = if (expanded) 0f else collapsedOffset
        if (expanded != settledExpanded) {
            settledExpanded = expanded
            offset.animateTo(target, SHEET_SPEC)
        } else {
            offset.snapTo(target)
        }
    }
    // 접혀 멈춘 동안에는 카드를 그리지 않는다. 높이만 바뀌는 프레임에 카드가 잠깐 보이지 않게 위치 대신 상태로 정한다
    val showCards = expanded || dragging || offset.isRunning
    val shape = RoundedCornerShape(topStart = SHEET_RADIUS, topEnd = SHEET_RADIUS)
    Column(
        modifier
            .offset { IntOffset(0, offset.value.roundToInt()) }
            .shadow(SHEET_ELEVATION, shape)
            .background(GTheme.colors.background, shape)
            .padding(horizontal = GTheme.spacing.medium),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { onPeekHeight(it.height) }
                .draggable(
                    orientation = Orientation.Vertical,
                    state =
                        rememberDraggableState { delta ->
                            scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, collapsedOffset)) }
                        },
                    onDragStarted = {
                        dragging = true
                        dragStart = offset.value
                    },
                    onDragStopped = { velocity ->
                        val moved = offset.value - dragStart
                        val next =
                            when {
                                moved < -threshold || velocity < -FLING_VELOCITY -> true
                                moved > threshold || velocity > FLING_VELOCITY -> false
                                else -> expanded
                            }
                        dragging = false
                        settledExpanded = next
                        onExpandedChange(next)
                        offset.animateTo(if (next) 0f else collapsedOffset, SHEET_SPEC)
                    },
                ),
        ) {
            Box(
                Modifier
                    .padding(top = GTheme.spacing.small, bottom = GTheme.spacing.tiny)
                    .align(Alignment.CenterHorizontally)
                    .size(GRIP_WIDTH, GRIP_HEIGHT)
                    .background(GTheme.colors.disabled.copy(alpha = .6f), CircleShape),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    HomeTexts.SUMMARY_TITLE,
                    Modifier
                        .weight(1f)
                        .heightIn(min = GTheme.spacing.touchTarget)
                        .clickable(onClickLabel = if (expanded) HomeTexts.SUMMARY_COLLAPSE else HomeTexts.SUMMARY_EXPAND) {
                            onExpandedChange(!expanded)
                        }.semantics {
                            role = Role.Button
                            stateDescription = if (expanded) HomeTexts.SUMMARY_EXPANDED else HomeTexts.SUMMARY_COLLAPSED
                        }.padding(vertical = GTheme.spacing.gap),
                    style = GTheme.typography.section,
                )
                reportWeek?.let { week ->
                    Row(
                        Modifier
                            .heightIn(min = GTheme.spacing.touchTarget)
                            .clickable(role = Role.Button) { onOpenWeeklyReport(week) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GText(HomeTexts.WEEKLY_REPORT, style = GTheme.typography.label, color = GTheme.colors.primaryInk)
                        GIcon("chev", null, Modifier.size(GTheme.spacing.medium), tint = GTheme.colors.primaryInk)
                    }
                }
            }
        }
        if (showCards) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = GTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(CARD_GAP),
                content = content,
            )
        }
    }
}

/**
 * 요약 카드 네 장(칼로리, 식단 기록, 운동, 뱃지). 카드마다 꺾쇠가 있고 누르면 각 목적지로 간다(D8).
 * 서버가 주지 않는 값(칼로리 기록 시각, 최근 운동일)은 머리줄에 넣지 않는다(ADR-0033).
 *
 * @param today 한국 시간 오늘. 이번 주 요일 점과 뱃지 받은 날을 셀 때 쓴다
 */
@Composable
internal fun ColumnScope.GHomeSummaryCards(
    state: HomeUiState,
    today: LocalDate,
    onOpenTargetCalorie: (() -> Unit)?,
    onOpenDietStreak: () -> Unit,
    onOpenWorkoutStreak: () -> Unit,
    onOpenGrowth: () -> Unit,
) {
    if (state.hasError || state.calorieError) GText(HomeTexts.PARTIAL_ERROR, color = GTheme.colors.muted)
    GHomeCalorieCard(state, onOpenTargetCalorie)
    GHomeDietCard(state, today, onOpenDietStreak)
    GHomeWorkoutCard(state, onOpenWorkoutStreak)
    GHomeBadgeCard(state, today, onOpenGrowth)
    if (state.weeklySummaryError) GText(HomeTexts.WEEKLY_SUMMARY_ERROR, color = GTheme.colors.muted)
}

/** 카드 공통 틀: 색 아이콘·색 제목·회색 시각·꺾쇠 머리줄과 본문(시안 `sumCard`) */
@Composable
private fun SummaryCard(
    title: String,
    titleColor: Color,
    description: String,
    onClick: (() -> Unit)?,
    icon: @Composable () -> Unit,
    time: String? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    // 설명과 클릭을 한 노드에 둔다. GCard는 설명을 바깥 면에, 클릭을 안쪽에 붙여 TalkBack이 두 번 멈춘다(리뷰 F2)
    val shape = RoundedCornerShape(GTheme.radius.card)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(GTheme.spacing.hairline, shape)
            .background(GTheme.colors.surface, shape)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .heightIn(min = GTheme.spacing.touchTarget)
            .padding(GTheme.spacing.cardPadding),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
            Box(Modifier.size(CARD_ICON), contentAlignment = Alignment.Center) { icon() }
            GText(title, Modifier.weight(1f), style = GTheme.typography.label, color = titleColor)
            time?.let { GText(it, style = GTheme.typography.caption, color = GTheme.colors.muted) }
            if (onClick != null) GIcon("chev", null, Modifier.size(CARD_ICON), tint = GTheme.colors.disabled)
        }
        body()
    }
}

/** 큰 숫자와 회색 단위(시안 `big`) */
@Composable
private fun BigValue(
    value: String,
    unit: String,
) {
    Row(verticalAlignment = Alignment.Bottom) {
        GText(value, style = GTheme.typography.number)
        GText(" $unit", Modifier.padding(bottom = GTheme.spacing.tiny), style = GTheme.typography.label, color = GTheme.colors.muted)
    }
}

@Composable
private fun GHomeCalorieCard(
    state: HomeUiState,
    onOpenTargetCalorie: (() -> Unit)?,
) {
    // 목표가 있으면 카드를 눌러 Coaching의 목표 칼로리 화면으로 간다(S15P31E101-500). 재계산 안내도 그때만 보인다(577 리뷰 F2)
    val calorie = state.calorie
    val openable = onOpenTargetCalorie != null && calorie?.goalReady == true && calorie.targetKcal != null
    val description =
        when {
            calorie != null && openable -> HomeTexts.calorieCardDescription(calorie, state.recalcPending)
            calorie != null -> HomeTexts.calorieDescription(calorie)
            else -> HomeTexts.CARD_CALORIE
        }
    SummaryCard(
        title = HomeTexts.CARD_CALORIE,
        titleColor = GTheme.colors.primaryInk,
        description = description,
        onClick = if (openable) onOpenTargetCalorie else null,
        icon = { GFlame(Modifier.size(CARD_ICON), GTheme.colors.primary) },
    ) {
        if (openable && state.recalcPending) GText(HomeTexts.RECALC_PENDING, color = GTheme.colors.primaryInk)
        when {
            calorie == null ->
                GText(
                    when {
                        state.isLoading -> HomeTexts.CALORIE_LOADING_DESCRIPTION
                        state.isOffline -> HomeTexts.CALORIE_NO_CONNECTION
                        else -> HomeTexts.CALORIE_LOAD_FAILED
                    },
                )
            !calorie.goalReady || calorie.targetKcal == null -> {
                GText(HomeTexts.GOAL_CALCULATING, style = GTheme.typography.section)
                GText("${HomeTexts.kcal(calorie.intakeKcal)} kcal 섭취", color = GTheme.colors.muted)
            }
            else ->
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        BigValue(
                            HomeTexts.remainingValue(calorie.remainingKcal),
                            "kcal ${HomeTexts.remainingLabel(calorie.remainingKcal)}",
                        )
                        GText(
                            "${HomeTexts.kcal(calorie.targetKcal)} kcal 중 ${HomeTexts.kcal(calorie.intakeKcal)} kcal 섭취",
                            style = GTheme.typography.caption,
                            color = GTheme.colors.muted,
                        )
                    }
                    GProgressRing(HomeTexts.calorieProgress(calorie), Modifier.size(RING_SIZE))
                }
        }
    }
}

@Composable
private fun GHomeDietCard(
    state: HomeUiState,
    today: LocalDate,
    onOpen: () -> Unit,
) {
    val days = state.streaks?.dietDays
    SummaryCard(
        title = HomeTexts.CARD_DIET,
        titleColor = HomePalette.DIET_INK,
        description = listOfNotNull(HomeTexts.CARD_DIET, days?.let(HomeTexts::dietDays), "식단 스트릭 보기").joinToString(", "),
        onClick = onOpen,
        icon = { GIcon("meal", null, Modifier.size(CARD_ICON), tint = HomePalette.DIET_INK) },
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                if (days != null) BigValue(days.toString(), "일 연속") else GText(HomeTexts.CALORIE_NO_VALUE)
            }
            state.dietWeek?.let { GHomeWeekDots(it, today) }
        }
    }
}

/** 이번 주 월~일 점. 달성은 분홍, 오늘은 연분홍, 그 밖은 회색이다. 판정이 없는 날을 미달성으로 추정하지 않는다 */
@Composable
private fun GHomeWeekDots(
    week: HomeDietWeek,
    today: LocalDate,
) {
    val monday = week.today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
        listOf("월", "화", "수", "목", "금", "토", "일").forEachIndexed { index, label ->
            val date = monday.plusDays(index.toLong())
            val result = week.judgments[date]
            val state =
                when {
                    result == true -> "달성"
                    result == false -> "미달성"
                    date > today -> "예정"
                    else -> "판정 없음"
                }
            val color =
                when {
                    result == true -> GTheme.colors.pink
                    date == today -> GTheme.colors.pinkSoft
                    result == false -> GTheme.colors.disabled
                    else -> GTheme.colors.line
                }
            Column(
                Modifier.semantics(mergeDescendants = true) { contentDescription = "$date $state" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(Modifier.size(DOT_SIZE).background(color, CircleShape))
                GText(label, style = GTheme.typography.caption, color = GTheme.colors.muted)
            }
        }
    }
}

@Composable
private fun GHomeWorkoutCard(
    state: HomeUiState,
    onOpen: () -> Unit,
) {
    val week = state.workoutWeek
    val weeks = state.streaks?.workoutWeeks
    SummaryCard(
        title = HomeTexts.CARD_WORKOUT,
        titleColor = GTheme.colors.ink,
        description =
            listOfNotNull(
                HomeTexts.CARD_WORKOUT,
                week?.let { HomeTexts.workoutThisWeek(it.countedCount, it.targetCount) },
                weeks?.let(HomeTexts::workoutWeeks),
                "운동 스트릭 보기",
            ).joinToString(", "),
        onClick = onOpen,
        icon = { GIcon("dumb", null, Modifier.size(CARD_ICON), tint = GTheme.colors.ink) },
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                if (week != null) {
                    BigValue(week.countedCount.toString(), "/ ${week.targetCount}회 이번 주")
                } else {
                    GText(HomeTexts.WORKOUT_GOAL_UNKNOWN, color = GTheme.colors.muted)
                }
            }
            weeks?.let { GText(HomeTexts.workoutWeeks(it), style = GTheme.typography.caption, color = GTheme.colors.muted) }
        }
    }
}

/** 최근 7일 안에 받은 뱃지가 있으면 그 뱃지를, 없으면 받은 개수를 보인다. 누르면 성장 길로 간다(사용자 결정, D8) */
@Composable
private fun GHomeBadgeCard(
    state: HomeUiState,
    today: LocalDate,
    onOpen: () -> Unit,
) {
    val streaks = state.streaks
    val recent =
        streaks?.recentBadge?.let { badge ->
            val days = ChronoUnit.DAYS.between(badge.earnedAt.atZone(KOREA).toLocalDate(), today)
            if (days in 0 until RECENT_BADGE_DAYS) badge to days else null
        }
    val text =
        when {
            recent != null -> HomeTexts.badgeEarned(recent.first.name)
            streaks != null -> HomeTexts.badgeCount(streaks.earnedBadgeCount)
            else -> HomeTexts.CALORIE_NO_VALUE
        }
    val time = recent?.second?.let(HomeTexts::daysAgo)
    SummaryCard(
        title = if (recent != null) HomeTexts.CARD_NEW_BADGE else HomeTexts.CARD_BADGE,
        titleColor = GTheme.colors.primaryInk,
        description = listOfNotNull(HomeTexts.CARD_BADGE, time, text, "성장 길 열기").joinToString(", "),
        onClick = onOpen,
        icon = { GIcon("badge", null, Modifier.size(CARD_ICON), tint = GTheme.colors.primaryInk) },
        time = time,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
            if (recent != null) GCharacter("heart", Modifier.size(BADGE_CHARACTER), contentDescription = null)
            GText(text, Modifier.weight(1f))
        }
    }
}

/** 홈에서만 쓰는 시안 색. 시안 `sumCard`의 식단 기록 제목색(#D6406A)은 공통 토큰에 없다 */
internal object HomePalette {
    val DIET_INK = Color(0xFFD6406A)
}

private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")
private const val RECENT_BADGE_DAYS = 7L
private val SHEET_RADIUS = 24.dp
private val SHEET_ELEVATION = 12.dp
private val GRIP_WIDTH = 40.dp
private val GRIP_HEIGHT = 5.dp
private val DRAG_THRESHOLD = 30.dp
private const val FLING_VELOCITY = 1200f
private val CARD_GAP = 9.dp
private val CARD_ICON = 16.dp
private val RING_SIZE = 38.dp
private val DOT_SIZE = 9.dp
private val BADGE_CHARACTER = 38.dp
private val SHEET_SPEC = tween<Float>(350, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))

/** 펼친 시트가 덮지 않고 남겨 둘 장면 위쪽 높이의 최소값. 시트가 화면 전체를 덮지 않게 한다 */
internal val SHEET_MIN_TOP = 96.dp

/** 접힌 시트 높이를 아직 재지 못했을 때 쓰는 값 */
internal val SHEET_DEFAULT_PEEK = 72.dp
