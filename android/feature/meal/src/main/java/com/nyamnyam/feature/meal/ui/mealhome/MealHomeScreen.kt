package com.nyamnyam.feature.meal.ui.mealhome

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GKeyword
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.LocalGTabBarInset
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.MealFoodSummary
import com.nyamnyam.feature.meal.data.model.MealSummary
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.MEAL_BODY_TOP
import com.nyamnyam.feature.meal.ui.MEAL_THUMB_MAX_EDGE_PX
import com.nyamnyam.feature.meal.ui.mealdetail.formatClock
import com.nyamnyam.feature.meal.ui.mealdetail.formatGrams
import com.nyamnyam.feature.meal.ui.mealdetail.formatKcal
import com.nyamnyam.feature.meal.ui.mealdetail.mealName
import com.nyamnyam.feature.meal.ui.mealdetail.mealTypeLabel
import com.nyamnyam.feature.meal.ui.rememberDecodedMealPhoto
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** [MealHomeScreen]의 사용자 동작. :app은 [MealHomeRoute]로 연결한다 */
@Immutable
data class MealHomeActions(
    val onDateSelected: (LocalDate) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onCapture: () -> Unit = {},
    val onPickPhoto: () -> Unit = {},
    val onSearchFood: () -> Unit = {},
    val onOpenMeal: (Long) -> Unit = {},
)

/** 기록 방법 메뉴를 닫은 뒤 날짜 입력을 무시하는 시간(ms). 메뉴 항목을 연타한 남은 탭을 거른다 */
internal const val DATE_INPUT_GUARD_MS = 600L

/** 칼로리 막대(`.kb1`)의 테스트 태그. 진행률은 [ProgressBarRangeInfo]로 읽는다 */
internal const val MEAL_KCAL_BAR_TAG = "mealKcalBar"

/** 식사 카드 꺾쇠의 테스트 태그 */
internal const val MEAL_CARD_CHEVRON_TAG = "mealCardChevron"

/** 동심원 고리의 테스트 태그. 바깥부터 단백질, 탄수화물, 지방 */
internal const val MEAL_RING_PROTEIN_TAG = "mealRingProtein"
internal const val MEAL_RING_CARB_TAG = "mealRingCarb"
internal const val MEAL_RING_FAT_TAG = "mealRingFat"

/** 기록 방법 메뉴 뒤 덮개의 테스트 태그 */
internal const val MEAL_ADD_MENU_SCRIM_TAG = "mealAddMenuScrim"

/** `오늘` 알약 되돌림 화살표의 테스트 태그 */
internal const val MEAL_TODAY_ICON_TAG = "mealTodayIcon"

/**
 * 식사 탭(화면 설계 2 `mealScreen`, M7 오늘·M7-P 지난 날짜). 연결이 없으면([MealHomeUiState.isOffline]) M9 배치를 그린다.
 * 하단 탭 바는 :app이 이 화면 아래에 붙인다(`.bd.tb`).
 */
@Composable
fun MealHomeScreen(
    uiState: MealHomeUiState,
    actions: MealHomeActions,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        when {
            uiState.isOffline -> OfflineContent(uiState)
            uiState.day == null && uiState.failure != null ->
                GErrorState(
                    onRetry = actions.onRetry,
                    modifier = Modifier.align(Alignment.Center),
                    message = "기록은 그대로 있어요.\n잠시 뒤에 다시 시도해 주세요.",
                )
            else -> ListContent(uiState, actions)
        }
    }
}

/** `.bd`: 위 [MEAL_BODY_TOP], 좌우 18. 항목 간격은 화면마다 다르다(M7 8, M9 12) */
@Composable
private fun BodyColumn(
    spacing: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = MEAL_BODY_TOP, bottom = GTheme.spacing.gap),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        content()
        Spacer(Modifier.height(LocalGTabBarInset.current))
    }
}

/** `mealScreen(day)`: 머리 행, 날짜 띠, 칼로리 카드, 영양 카드, 구역 제목, 세로 타임라인 */
@Composable
private fun ListContent(
    state: MealHomeUiState,
    actions: MealHomeActions,
) {
    val day = state.day?.takeIf { it.date == state.selectedDate }
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val week = rememberPagerState(initialPage = weekPageOf(state.today, state.selectedDate)) { MealDatePagerState.WEEK_PAGES }
    val month = rememberPagerState(initialPage = MealDatePagerState.MONTH_PAGES - 1) { MealDatePagerState.MONTH_PAGES }
    val pagers = remember(state.today, week, month) { MealDatePagerState(state.today, week, month) }
    // 펼칠 때마다 고른 날짜가 든 달부터 보인다
    LaunchedEffect(expanded) { if (expanded) month.scrollToPage(pagers.monthPageOf(state.selectedDate)) }
    val away =
        state.selectedDate != state.today ||
            if (expanded) month.currentPage != pagers.lastMonthPage else week.currentPage != pagers.lastWeekPage
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    // 메뉴를 닫은 직후에는 연타가 아래 날짜 띠로 새어 날짜가 바뀐다. 잠깐 날짜 입력을 무시한다
    var dateInputBlocked by remember { mutableStateOf(false) }
    LaunchedEffect(dateInputBlocked) {
        if (dateInputBlocked) {
            delay(DATE_INPUT_GUARD_MS)
            dateInputBlocked = false
        }
    }
    var screenOrigin by remember { mutableStateOf(Offset.Zero) }
    var addBounds by remember { mutableStateOf<Rect?>(null) }
    // 기록 방법 메뉴는 이 상자에 붙은 팝업이다. 팝업은 이 상자의 왼쪽 위에서 시작하므로 + 단추 자리를 이 상자 기준으로 옮겨 쓴다
    Box(Modifier.fillMaxSize().onGloballyPositioned { screenOrigin = it.positionInWindow() }) {
        BodyColumn(LIST_GAP) {
            Header(
                dateText = headerDate(state.selectedDate),
                showToday = away,
                onToday = {
                    expanded = false
                    actions.onDateSelected(state.today)
                    scope.launch { week.animateScrollToPage(pagers.lastWeekPage) }
                },
                addButton =
                    if (state.isToday) {
                        {
                            AddCircle(
                                open = false,
                                description = "식사 기록하기",
                                onClick = { menuOpen = true },
                                modifier = Modifier.onGloballyPositioned { addBounds = it.boundsInWindow() },
                            )
                        }
                    } else {
                        null
                    },
            )
            MealDateStrip(
                selectedDate = state.selectedDate,
                pagers = pagers,
                expanded = expanded,
                onExpandedChange = { expanded = it },
                onDateSelected = { if (!dateInputBlocked) actions.onDateSelected(it) },
            )
            if (day == null) {
                GLoadingState(message = null)
            } else {
                // 날짜가 바뀌면 게이지를 0부터 다시 채운다. 같은 날짜를 다시 불러오면 지금 값에서 이어서 움직인다
                key(day.date) { DayContent(state, day, actions) }
            }
        }
        val anchor = addBounds
        if (menuOpen && state.isToday && anchor != null) {
            AddMenuOverlay(anchor.translate(-screenOrigin), actions, onDismiss = {
                menuOpen = false
                dateInputBlocked = true
            })
        }
    }
}

/** 처음 그릴 때 날짜 띠가 보일 페이지. 오늘이 든 주가 마지막 페이지다 */
private fun weekPageOf(
    today: LocalDate,
    date: LocalDate,
): Int =
    (MealDatePagerState.WEEK_PAGES - 1 - ChronoUnit.WEEKS.between(mondayOf(date), mondayOf(today)).toInt())
        .coerceIn(0, MealDatePagerState.WEEK_PAGES - 1)

@Composable
private fun DayContent(
    state: MealHomeUiState,
    day: DailyMeals,
    actions: MealHomeActions,
) {
    val past = !state.isToday
    CalorieCard(day, past)
    NutritionCard(day)
    SectionTitle(
        title = if (past) "이날 기록" else "오늘 기록",
        total = "${formatKcal(day.total.kcal)}kcal",
    )
    val remaining = day.targetKcal?.minus(day.total.kcal)
    val waiting = state.captureSlot?.takeIf { remaining != null && remaining.signum() > 0 }
    if (day.meals.isNotEmpty() || waiting != null) {
        Timeline {
            day.meals.forEach { meal ->
                TimelineItem(label = mealTypeLabel(meal.mealType), time = clock24(meal.eatenAt)) {
                    MealCard(meal, state.thumbnails[meal.id], onClick = { actions.onOpenMeal(meal.id) })
                }
            }
            if (waiting != null && remaining != null) {
                TimelineItem(label = mealTypeLabel(waiting.name), time = null) {
                    WaitingRow(actions.onCapture)
                }
            }
        }
    }
}

/**
 * 머리 행(높이 32): `식사` 20px 굵게 + `.t4` 12px 날짜 … 오른쪽에 [showToday]면 `오늘` 알약, [addButton]이 있으면(오늘) `.rb` + 단추.
 * [dateText]가 없으면(M9) 제목만 둔다
 */
@Composable
private fun Header(
    dateText: String?,
    showToday: Boolean = false,
    onToday: () -> Unit = {},
    addButton: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().height(HEADER_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(ROW_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            "식사",
            Modifier.semantics { heading() },
            style = GTheme.typography.body.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
        if (dateText != null) {
            GText(dateText, style = GTheme.typography.body.copy(fontSize = 12.sp), color = GTheme.colors.muted)
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(
                visible = showToday,
                enter = fadeIn() + scaleIn(initialScale = CHIP_SCALE),
                exit = fadeOut() + scaleOut(targetScale = CHIP_SCALE),
            ) {
                TodayChip(onToday)
            }
            addButton?.invoke()
        }
    }
}

/** `오늘` 알약: 높이 26, #E7F2FE 바탕, 되돌림 화살표 12 + 사이 3 + #2E6DB4 12px 700. 누르면 오늘로 돌아간다 */
@Composable
private fun TodayChip(onClick: () -> Unit) {
    Row(
        Modifier
            .height(26.dp)
            .clip(CircleShape)
            .background(GTheme.colors.primarySoft)
            .clickable(role = Role.Button, onClickLabel = "오늘로 가기", onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BACK_ARROW, null, Modifier.size(12.dp).testTag(MEAL_TODAY_ICON_TAG), tint = GTheme.colors.primaryInk)
        GText("오늘", style = GTheme.typography.body.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = GTheme.colors.primaryInk)
    }
}

/**
 * 시안의 `↶`(왼쪽으로 돌아가는 곡선 화살표). G 아이콘 묶음에 없어 이 화면 안에서 그린다.
 * 24 칸 안에 위로 볼록한 반원(중심 12.5·16, 반지름 7.5)을 오른쪽에서 왼쪽으로 긋고, 왼쪽 끝에 아래를 향한 화살촉을 단다
 */
private val BACK_ARROW: ImageVector by lazy {
    ImageVector
        .Builder(name = "MealBackArrow", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.4f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(20f, 16f)
            arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, x1 = 5f, y1 = 16f)
            moveTo(1.5f, 12.5f)
            lineTo(5f, 16f)
            lineTo(8.5f, 12.5f)
        }.build()
}

/**
 * `.rb` 36 원 + 단추(`plus` 18). 메뉴가 열린 동안([open])에는 덮개 위 같은 자리에 다시 그리고, #2E6DB4 테두리와 아이콘으로 눌린 상태를 보인다
 */
@Composable
private fun AddCircle(
    open: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Box(
        modifier
            .size(36.dp)
            .gCssShadow(CircleShape, GCssShadow(y = 1.dp, blur = 3.dp, color = colors.text.copy(alpha = 0.08f)))
            .clip(CircleShape)
            .background(colors.surface)
            .then(if (open) Modifier.border(ADD_OPEN_BORDER, colors.primaryInk, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GIcon("plus", null, tint = if (open) colors.primaryInk else colors.text, size = 18.dp)
    }
}

/**
 * + 단추를 누르면 여는 기록 방법 메뉴(사진 찍기·앨범에서 고르기·음식 이름으로 찾기).
 * 팝업 창이라 하단 탭 바까지 #1F2328 18% 덮개로 덮는다. 덮개나 열린 + 단추를 누르거나 뒤로 가면 닫힌다.
 * 메뉴를 고르면 닫은 뒤 그 동작을 부른다. [anchor]는 팝업 왼쪽 위를 기준으로 한 + 단추 자리다
 */
@Composable
private fun AddMenuOverlay(
    anchor: Rect,
    actions: MealHomeActions,
    onDismiss: () -> Unit,
) {
    Popup(popupPositionProvider = AnchorTopLeft, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val density = LocalDensity.current
        val gap = with(density) { MENU_OFFSET.roundToPx() }
        val menuWidth = with(density) { MENU_WIDTH.roundToPx() }
        val choose: (() -> Unit) -> Unit = { action ->
            onDismiss()
            action()
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(MENU_SCRIM)
                .testTag(MEAL_ADD_MENU_SCRIM_TAG)
                .clickable(interactionSource = null, indication = null, onClickLabel = "메뉴 닫기", onClick = onDismiss),
        ) {
            AddCircle(
                open = true,
                description = "기록 메뉴 닫기",
                onClick = onDismiss,
                modifier = Modifier.absoluteOffset { IntOffset(anchor.left.roundToInt(), anchor.top.roundToInt()) },
            )
            AddMenu(
                modifier = Modifier.absoluteOffset { IntOffset(anchor.right.roundToInt() - menuWidth, anchor.top.roundToInt() + gap) },
                onCapture = { choose(actions.onCapture) },
                onPickPhoto = { choose(actions.onPickPhoto) },
                onSearchFood = { choose(actions.onSearchFood) },
            )
        }
    }
}

/** 팝업을 붙은 상자(식단 탭 전체)의 왼쪽 위에 둔다 */
private object AnchorTopLeft : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = anchorBounds.topLeft
}

/** 기록 방법 메뉴: 흰 카드(모서리 18, 그림자), 줄 높이 52, 아이콘 20 #2E6DB4 + 15sp 500, 줄 사이 선 */
@Composable
private fun AddMenu(
    modifier: Modifier,
    onCapture: () -> Unit,
    onPickPhoto: () -> Unit,
    onSearchFood: () -> Unit,
) {
    val shape = RoundedCornerShape(MENU_RADIUS)
    Column(
        modifier
            .width(MENU_WIDTH)
            .gCssShadow(shape, GCssShadow(y = 12.dp, blur = 28.dp, color = GTheme.colors.text.copy(alpha = 0.2f)))
            .clip(shape)
            .background(GTheme.colors.surface)
            .padding(vertical = MENU_PADDING),
    ) {
        listOf(
            Triple("cam", "사진 찍기", onCapture),
            Triple("img", "앨범에서 고르기", onPickPhoto),
            Triple("search", "음식 이름으로 찾기", onSearchFood),
        ).forEachIndexed { index, (icon, label, onClick) ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(MENU_ROW_HEIGHT)
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GIcon(icon, null, tint = GTheme.colors.primaryInk, size = MENU_ICON)
                GText(label, style = GTheme.typography.body.copy(fontSize = MENU_TEXT, fontWeight = FontWeight.Medium))
            }
        }
    }
}

/**
 * `calCard`(안쪽 10·14·12). 오늘이면 남은 kcal만, 지난 날이면 먹은 kcal과 `/ 목표kcal`, 달성 딱지.
 * 목표가 없으면 먹은 kcal과 `kcal 먹음`을 쓰고 막대는 바탕만, 딱지는 숨긴다. 오늘 목표를 넘으면 넘은 양과 `kcal 초과`를 쓴다
 */
@Composable
private fun CalorieCard(
    day: DailyMeals,
    past: Boolean,
) {
    val colors = GTheme.colors
    val eaten = day.total.kcal
    val target = day.targetKcal
    val left = target?.minus(eaten)
    val (big, unit) =
        when {
            target == null -> formatKcal(eaten) to "kcal 먹음"
            past -> formatKcal(eaten) to "/ ${formatKcal(target)}kcal"
            left != null && left.signum() < 0 -> formatKcal(left.negate()) to "kcal 초과"
            else -> formatKcal(left ?: BigDecimal.ZERO) to "kcal 남음"
        }
    MealSurface(contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(26.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GText(big, Modifier.alignByBaseline(), style = t1(20), color = colors.text)
            GText(unit, Modifier.alignByBaseline(), style = t4().copy(fontSize = 12.sp).gNum(), color = colors.muted)
            Spacer(Modifier.weight(1f))
            // 오늘은 남은 양을 카드 한 곳에만 쓴다. 먹은 양은 아래 구역 제목이, 목표는 지난 날 카드가 보인다
            if (target != null && past) GoalChip(eaten, target, Modifier.align(Alignment.CenterVertically))
        }
        val ratio = if (target != null && target.signum() > 0) (eaten.toFloat() / target.toFloat()).coerceIn(0f, 1f) else 0f
        KcalBar(animatedFill(ratio))
    }
}

/** `.kb1`: 높이 6, 모서리 3, 바탕 #E9ECEF, 채움 #2E6DB4, 위 6 */
@Composable
private fun KcalBar(fill: Float) {
    Box(
        Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(GTheme.colors.line)
            .testTag(MEAL_KCAL_BAR_TAG)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fill, 0f..1f) },
    ) {
        Box(
            Modifier
                .fillMaxWidth(fill)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(GTheme.colors.primaryInk),
        )
    }
}

/** `goalChip`: 목표의 ±10% 안이면 `check` + `목표 달성`(파랑), 넘으면 `N kcal 초과`(분홍), 모자라면 `N kcal 미달`(회색), 먹은 기록이 없으면 `기록 없음`(회색). 11.5px 600 */
@Composable
private fun GoalChip(
    eaten: BigDecimal,
    target: BigDecimal,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val left = target - eaten
    val ok = left.abs() <= target.multiply(GOAL_RANGE)
    val (text, ink, background) =
        when {
            eaten.signum() == 0 -> Triple("기록 없음", TEXT_SECOND, colors.line)
            ok -> Triple("목표 달성", colors.primaryInk, colors.primarySoft)
            left.signum() < 0 -> Triple("${formatKcal(left.negate())}kcal 초과", CHIP_OVER_INK, colors.pinkSoft)
            else -> Triple("${formatKcal(left)}kcal 미달", TEXT_SECOND, colors.line)
        }
    Row(
        modifier
            .clip(CircleShape)
            .background(background)
            .padding(start = if (ok) 7.dp else 9.dp, end = 9.dp, top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ok) GIcon("check", null, tint = ink, size = 12.dp)
        GText(text, style = GTheme.typography.body.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold), color = ink)
    }
}

/** 영양소 하나의 섭취량, 목표, 색 */
private data class MacroLine(
    val name: String,
    val intake: BigDecimal,
    val goal: Int?,
    val color: Color,
    val tag: String,
) {
    val fill: Float
        get() = if (goal != null && goal > 0) (intake.toFloat() / goal).coerceIn(0f, 1f) else 0f
}

/** `nutCard`(행, 안쪽 10·14, 사이 16): 왼쪽 동심원 `rings3(68, 6, 3)`, 오른쪽 범례(사이 6) */
@Composable
private fun NutritionCard(day: DailyMeals) {
    val colors = GTheme.colors
    val goals = day.macroGoals
    val lines =
        listOf(
            MacroLine("단백질", day.total.proteinG, goals?.proteinG, colors.protein, MEAL_RING_PROTEIN_TAG),
            MacroLine("탄수화물", day.total.carbohydrateG, goals?.carbohydrateG, colors.carb, MEAL_RING_CARB_TAG),
            MacroLine("지방", day.total.fatG, goals?.fatG, colors.fat, MEAL_RING_FAT_TAG),
        )
    val description =
        lines.joinToString(" · ") { line ->
            "${line.name} ${formatGrams(line.intake)}g" + (line.goal?.let { ", 목표 ${it}g" } ?: "")
        }
    MealSurface(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().semantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MacroRings(lines)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEach { MacroLegend(it) }
            }
        }
    }
}

/**
 * `rings3(68, 6, 3)`: 바깥부터 고리마다 같은 색 22% 바탕 고리 위에 목표 대비 비율만큼 둥근 끝 호(12시에서 시계 방향).
 * 들어올 때 0에서 비율까지 차오르고, 고리마다 0.08초씩 늦게 시작한다
 */
@Composable
private fun MacroRings(lines: List<MacroLine>) {
    Box(Modifier.size(RING_SIZE)) {
        lines.forEachIndexed { index, line ->
            val fill = animatedFill(line.fill, delayMillis = index * RING_STAGGER_MS)
            Canvas(
                Modifier
                    .matchParentSize()
                    .testTag(line.tag)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fill, 0f..1f) },
            ) {
                val stroke = RING_STROKE.toPx()
                val radius = (size.minDimension - stroke) / 2 - index * (stroke + RING_GAP.toPx())
                drawCircle(line.color.copy(alpha = RING_TRACK_ALPHA), radius = radius, style = Stroke(stroke))
                if (fill > 0f) {
                    drawArc(
                        color = line.color,
                        startAngle = -90f,
                        sweepAngle = 360f * fill,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

/** `.rl`: 점 7 + 이름 10.5px #868E96 … 오른쪽 `72 / 110g` 12px 500 #495057. 목표를 모르면 섭취량만 쓴다 */
@Composable
private fun MacroLegend(line: MacroLine) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(line.color, CircleShape))
        GText(
            line.name,
            Modifier.weight(1f),
            style = GTheme.typography.body.copy(fontSize = 10.5.sp),
            color = GTheme.colors.muted,
            maxLines = 1,
        )
        val intake = formatGrams(line.intake)
        GText(
            if (line.goal != null) "$intake / ${line.goal}g" else "${intake}g",
            style =
                GTheme.typography.body
                    .copy(fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    .tnum(),
            color = TEXT_SECOND,
        )
    }
}

/** `sec`(높이 20): 제목 13px 600 #495057 … 오른쪽 11.5px `합계 ` + 500 #495057 숫자. 시안의 번호 알약은 쓰지 않는다 */
@Composable
private fun SectionTitle(
    title: String,
    total: String,
) {
    val colors = GTheme.colors
    Row(
        Modifier.fillMaxWidth().height(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            title,
            Modifier.semantics { heading() },
            style = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = TEXT_SECOND,
        )
        Spacer(Modifier.weight(1f))
        Text(
            buildAnnotatedString {
                append("합계 ")
                withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = TEXT_SECOND)) { append(total) }
            },
            style = t4(),
            color = colors.muted,
        )
    }
}

/** `.vt`: 왼쪽 50 띄움, 항목 사이 6. 세로 선은 왼쪽 39, 폭 2, #DDE3EA, 위아래 8 띄움 */
@Composable
private fun Timeline(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val inset = TIMELINE_LINE_INSET.toPx()
                val width = TIMELINE_LINE_WIDTH.toPx()
                if (size.height > inset * 2) {
                    drawRoundRect(
                        color = TIMELINE_LINE,
                        topLeft = Offset(TIMELINE_LINE_X.toPx(), inset),
                        size = Size(width, size.height - inset * 2),
                        cornerRadius = CornerRadius(width / 2),
                    )
                }
            }.padding(start = TIMELINE_INDENT),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/**
 * `.vi`: 왼쪽 시각 칸(왼쪽 -50, 위 7, 폭 34)에 끼니 12px 600 #495057와 24시간제 시각 10px #868E96, 점 `.vdot` 9(왼쪽 -14.5, 위 13.5).
 * [time]이 없으면 남은 끼니 줄(`.vi.wait`)이다. 끼니만 500 #868E96으로 세로 가운데에 두고, 점은 바탕색에 안쪽 2 #B8C4D0 고리다
 */
@Composable
private fun TimelineItem(
    label: String,
    time: String?,
    content: @Composable () -> Unit,
) {
    val colors = GTheme.colors
    val waiting = time == null
    Box(Modifier.fillMaxWidth()) {
        content()
        Column(
            Modifier
                .align(if (waiting) Alignment.CenterStart else Alignment.TopStart)
                .offset(x = -TIMELINE_INDENT, y = if (waiting) 0.dp else 7.dp)
                .width(34.dp),
        ) {
            GText(
                label,
                style =
                    GTheme.typography.body.copy(
                        fontSize = 12.sp,
                        fontWeight = if (waiting) FontWeight.Medium else FontWeight.SemiBold,
                        lineHeight = 1.3.em,
                    ),
                color = if (waiting) colors.muted else TEXT_SECOND,
                maxLines = 1,
            )
            if (time != null) {
                GText(
                    time,
                    style =
                        GTheme.typography.body
                            .copy(fontSize = 10.sp, lineHeight = 1.3.em)
                            .tnum(),
                    color = colors.muted,
                    maxLines = 1,
                )
            }
        }
        val background = colors.background
        val dot = colors.primary
        Box(
            Modifier
                .align(if (waiting) Alignment.CenterStart else Alignment.TopStart)
                .offset(x = DOT_X, y = if (waiting) 0.dp else 13.5.dp)
                .size(DOT_SIZE)
                .drawBehind {
                    val radius = size.minDimension / 2
                    drawCircle(background, radius = radius + DOT_HALO.toPx())
                    if (waiting) {
                        val ring = DOT_WAIT_RING.toPx()
                        drawCircle(background, radius = radius)
                        drawCircle(DOT_WAIT, radius = radius - ring / 2, style = Stroke(ring))
                    } else {
                        drawCircle(dot, radius = radius)
                    }
                },
        )
    }
}

/**
 * `mealCard`(안쪽 8·12·9): `320`(15px 700) + `kcal` … 오른쪽 탄단지 비율 막대와 꺾쇠. 아래 음식 줄(사이 3, 위 5).
 * 음식 줄의 사진은 식사 사진 하나뿐이라 첫 줄에만 쓰고, 나머지와 사진 없는 식사는 기본 칸을 둔다
 */
@Composable
private fun MealCard(
    meal: MealSummary,
    photo: ByteArray?,
    onClick: () -> Unit,
) {
    val foods = meal.foods.ifEmpty { meal.foodNames.map { MealFoodSummary(it, null) } }
    val multi = foods.size > 1
    MealSurface(onClick = onClick, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 9.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            GText(formatKcal(meal.nutrition.kcal), Modifier.alignByBaseline(), style = t1(15), color = GTheme.colors.text)
            GText("kcal", Modifier.alignByBaseline(), style = t4(), color = GTheme.colors.muted)
            Spacer(Modifier.weight(1f))
            MacroRatioBar(meal.nutrition, Modifier.align(Alignment.CenterVertically))
            // 카드가 상세로 가는 자리임을 알리는 꺾쇠(`.fgoi`). 음식 줄의 kcal은 꺾쇠 아래 오른쪽 끝까지 붙인다
            GIcon(
                "chev",
                null,
                Modifier.align(Alignment.CenterVertically).padding(start = 4.dp).testTag(MEAL_CARD_CHEVRON_TAG),
                tint = GTheme.colors.disabled,
                size = 13.dp,
            )
        }
        Column(Modifier.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            foods.forEachIndexed { index, food ->
                FoodRow(food, photo = if (index == 0) photo else null, showKcal = multi)
            }
        }
    }
}

/** `.frow`(최소 높이 21, 사이 8): 24 사진(모서리 7) + 이름 13px 500 #495057 … 음식이 둘 이상이면 그 음식 kcal 12px #868E96 */
@Composable
private fun FoodRow(
    food: MealFoodSummary,
    photo: ByteArray?,
    showKcal: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 21.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MealThumb(photo = photo, size = 24.dp, radius = 7.dp, iconSize = 14.dp)
        GText(food.name, Modifier.weight(1f), style = t3(), color = TEXT_SECOND, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val kcal = food.kcal
        if (showKcal && kcal != null) {
            GText(
                formatKcal(kcal),
                style =
                    GTheme.typography.body
                        .copy(fontSize = 12.sp)
                        .tnum(),
                color = GTheme.colors.muted,
            )
        }
    }
}

/** `rbar`: 폭 56, 높이 5, 모서리 3, 조각 사이 1.5. 단백질·탄수화물·지방 순서로 칼로리 기준(g×4/4/9) 비율만큼 */
@Composable
private fun MacroRatioBar(
    nutrition: Nutrition,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val parts =
        listOf(
            Triple("단백질", nutrition.proteinG.toFloat() * KCAL_PER_GRAM_PROTEIN_CARB, colors.protein),
            Triple("탄수화물", nutrition.carbohydrateG.toFloat() * KCAL_PER_GRAM_PROTEIN_CARB, colors.carb),
            Triple("지방", nutrition.fatG.toFloat() * KCAL_PER_GRAM_FAT, colors.fat),
        )
    val sum = parts.sumOf { it.second.toDouble() }.toFloat()
    val description =
        if (sum > 0f) parts.joinToString(", ") { (name, kcal, _) -> "$name ${(kcal / sum * 100).toInt()}%" } else ""
    Row(
        modifier
            .width(56.dp)
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .semantics { if (description.isNotEmpty()) contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        parts.filter { it.second > 0f }.forEach { (_, kcal, color) ->
            Box(Modifier.weight(kcal).fillMaxHeight().background(color))
        }
    }
}

/**
 * 남은 끼니 줄(오늘만): 안쪽 7·12, 사이 8, 모서리 16, 안쪽 1.5 #D5DDE6 테두리, 투명 바탕.
 * 꾸기 `laptop` 28 + `아직 기록 전이에요` … `chev` 13 #ADB5BD. 누르면 촬영으로 간다.
 * 남은 kcal은 칼로리 카드가 이미 보이므로 여기서 되풀이하지 않는다
 */
@Composable
private fun WaitingRow(onCapture: () -> Unit) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.5.dp, WAIT_OUTLINE, shape)
            .clickable(role = Role.Button, onClick = onCapture)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GCharacter("laptop", Modifier.size(28.dp), contentDescription = null)
        Text(
            "아직 기록 전이에요",
            Modifier.weight(1f),
            style = t3(),
            color = TEXT_SECOND,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GIcon("chev", null, tint = colors.disabled, size = 13.dp)
    }
}

/** 식사 사진 칸. 사진이 없으면 #E7F2FE 바탕에 `meal` 아이콘 #2E6DB4 */
@Composable
private fun MealThumb(
    photo: ByteArray?,
    size: Dp,
    radius: Dp,
    iconSize: Dp,
) {
    val decoded = rememberDecodedMealPhoto(photo, MEAL_THUMB_MAX_EDGE_PX)
    val bitmap = remember(decoded) { decoded?.asImageBitmap() }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(radius)).background(GTheme.colors.primarySoft),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            GIcon("meal", null, tint = GTheme.colors.primaryInk, size = iconSize)
        }
    }
}

/** `.v3 .card`: 흰 바탕, 모서리 18, `0 1px 3px rgba(31,35,40,.05)`. G의 [GCard]는 모서리가 16으로 고정이라 이 화면 안에 둔다 */
@Composable
private fun MealSurface(
    contentPadding: PaddingValues,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(CARD_RADIUS)
    Column(
        Modifier
            .fillMaxWidth()
            .gCssShadow(shape, GCssShadow(y = 1.dp, blur = 3.dp, color = GTheme.colors.cardShadow))
            .clip(shape)
            .background(GTheme.colors.surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * 게이지 채움 값. 처음 그릴 때 0에서 [target]까지 0.8초(`FastOutSlowInEasing`) 동안 차오르고, 값이 바뀌면 지금 값에서 이어서 움직인다.
 * 0에서 시작할 때만 [delayMillis]만큼 늦게 시작한다. 기기의 애니메이션 끄기 설정이면 바로 최종 값이다
 * (Compose도 그 설정을 `MotionDurationScale`로 받아 애니메이션을 바로 끝낸다).
 */
@Composable
private fun animatedFill(
    target: Float,
    delayMillis: Int = 0,
): Float {
    val instant = rememberAnimationsDisabled()
    val fill = remember { Animatable(if (instant) target else 0f) }
    LaunchedEffect(target, instant) {
        if (instant) {
            fill.snapTo(target)
        } else {
            val delay = if (fill.value == 0f) delayMillis else 0
            fill.animateTo(target, tween(durationMillis = FILL_DURATION_MS, delayMillis = delay, easing = FastOutSlowInEasing))
        }
    }
    return fill.value
}

/** 개발자 옵션의 애니메이터 길이 배율이 0(애니메이션 끄기)인가 */
@Composable
private fun rememberAnimationsDisabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

@Composable
private fun OfflineContent(state: MealHomeUiState) {
    BodyColumn(GTheme.spacing.gap) {
        Header(dateText = null)
        GOfflineBanner(message = "네트워크 연결을 확인해 주세요")
        state.pendingPhotos?.let { PendingPhotoCard(it) }
        GText("오늘 기록", Modifier.padding(top = GTheme.spacing.tiny), style = GTheme.typography.lbl, color = GTheme.colors.muted)
        state.day
            ?.takeIf { it.date == state.today }
            ?.meals
            .orEmpty()
            .forEach { meal -> OfflineMealCard(meal, state.thumbnails[meal.id]) }
    }
}

/** M9의 작은 식사 카드: 사진 44(모서리 10), 끼니만, 이름 13.5px 굵게, kcal 굵게. chevron 없음 */
@Composable
private fun OfflineMealCard(
    meal: MealSummary,
    photo: ByteArray?,
) {
    GCard(contentPadding = CARD_ROW_PADDING, verticalSpacing = 0.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap), verticalAlignment = Alignment.CenterVertically) {
            MealThumb(photo = photo, size = 44.dp, radius = 10.dp, iconSize = GTheme.spacing.icon)
            Column(Modifier.weight(1f)) {
                GText(mealTypeLabel(meal.mealType), style = GTheme.typography.lbl, color = GTheme.colors.muted)
                GText(
                    mealName(meal.foodNames),
                    style = GTheme.typography.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GText("${formatKcal(meal.nutrition.kcal)}kcal", style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
        }
    }
}

/**
 * M9 "보관 중인 사진" 카드: 안쪽 1.5 #A9D3FB 테두리, 안쪽 12·14. 보관 데이터가 없어 지금은 그려지지 않는다.
 */
@Composable
private fun PendingPhotoCard(pending: MealPendingPhotos) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(GTheme.radius.card)
    GCard(
        modifier = Modifier.fillMaxWidth().border(OUTLINE_WIDTH, colors.sky, shape),
        contentPadding = PaddingValues(horizontal = GTheme.spacing.cardPadding, vertical = GTheme.spacing.gap),
        verticalSpacing = 0.dp,
        shadow = false,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GText("보관 중인 사진 ${pending.count}장", Modifier.weight(1f), style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
            GKeyword("연결 대기")
        }
        Row(
            Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MealThumb(photo = null, size = 56.dp, radius = 12.dp, iconSize = GTheme.spacing.icon)
            GText(
                "${formatClock(pending.takenAt)} · ${mealTypeLabel(pending.mealType)}",
                Modifier.weight(1f),
                style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

/** `.t1`: 800 대신 화면의 인라인 700, 줄 높이 1.2, 고정폭 숫자, 자간 -0.02em */
@Composable
private fun t1(size: Int): TextStyle =
    GTheme.typography.body
        .copy(fontSize = size.sp, fontWeight = FontWeight.Bold, lineHeight = 1.2.em)
        .gNum()

/** `.t3`: 13px 500 #495057 */
@Composable
private fun t3(): TextStyle = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)

/** `.t4`: 11.5px 400 #868E96 */
@Composable
private fun t4(): TextStyle = GTheme.typography.body.copy(fontSize = 11.5.sp)

/** `font-variant-numeric: tabular-nums`만. 자간은 그대로 둔다 */
private fun TextStyle.tnum(): TextStyle = copy(fontFeatureSettings = "tnum")

/** `10월 27일 화요일` */
private fun headerDate(date: LocalDate): String = "${date.monthValue}월 ${date.dayOfMonth}일 ${DAY_LABELS[date.dayOfWeek.value - 1]}요일"

/** 타임라인의 24시간제 시각. `8:10`, `19:10` */
private fun clock24(time: LocalTime): String = "${time.hour}:${time.minute.toString().padStart(2, '0')}"

private val LIST_GAP = 8.dp
private val HEADER_HEIGHT = 32.dp
private val ROW_GAP = 10.dp
private val CARD_RADIUS = 18.dp
private val OUTLINE_WIDTH = 1.5.dp
private val MENU_OFFSET = 42.dp
private val MENU_WIDTH = 240.dp
private val MENU_ROW_HEIGHT = 52.dp
private val MENU_ICON = 20.dp
private val MENU_TEXT = 15.sp
private val MENU_RADIUS = 18.dp
private val MENU_PADDING = 6.dp
private val ADD_OPEN_BORDER = 1.5.dp

/** 기록 방법 메뉴 뒤 덮개: #1F2328 18% */
private val MENU_SCRIM = Color(0x2E1F2328)
private const val CHIP_SCALE = 0.85f
private val CARD_ROW_PADDING = PaddingValues(horizontal = 12.dp, vertical = 10.dp)

private val RING_SIZE = 68.dp
private val RING_STROKE = 6.dp
private val RING_GAP = 3.dp
private const val RING_TRACK_ALPHA = 0.22f
private const val RING_STAGGER_MS = 80
private const val FILL_DURATION_MS = 800

private val TIMELINE_INDENT = 50.dp
private val TIMELINE_LINE_X = 39.dp
private val TIMELINE_LINE_WIDTH = 2.dp
private val TIMELINE_LINE_INSET = 8.dp
private val DOT_X = (-14.5).dp
private val DOT_SIZE = 9.dp
private val DOT_HALO = 3.dp
private val DOT_WAIT_RING = 2.dp

private const val KCAL_PER_GRAM_PROTEIN_CARB = 4f
private const val KCAL_PER_GRAM_FAT = 9f

/** 지난 날짜 달성 판정의 허용 범위(목표의 ±10%) */
private val GOAL_RANGE = BigDecimal("0.1")

/** #495057: 시안의 둘째 글자색. G 토큰에 없다 */
internal val TEXT_SECOND = Color(0xFF495057)

/** `.kchip.over` 글자 */
private val CHIP_OVER_INK = Color(0xFFC2476A)

/** `.vt::before` 선 */
private val TIMELINE_LINE = Color(0xFFDDE3EA)

/** `.vi.wait .vdot` 안쪽 고리 */
private val DOT_WAIT = Color(0xFFB8C4D0)

/** 남은 끼니 줄의 안쪽 테두리 */
private val WAIT_OUTLINE = Color(0xFFD5DDE6)
