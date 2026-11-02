package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiFoodPhoto
import com.nyamnyam.designsystem.component.KkugiIconButton
import com.nyamnyam.designsystem.component.KkugiListHeader
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.tabularNumbers
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.MealSummary
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// 아래 크기는 와이어프레임(meal-list)의 값이다. 규격 토큰에 없는 구성 요소 크기만 이름을 붙여 둔다.

/** 날짜 띠 한 칸의 높이(`.ml-week button`) */
private val DAY_CELL_HEIGHT = 60.dp

/** 탄수화물·단백질·지방 앞의 색 점 */
private val NUTRIENT_DOT_SIZE = 8.dp

/** "기록하기" 떠 있는 버튼이 목록 끝을 가리지 않게 남기는 아래 여백 */
private val RECORD_BUTTON_CLEARANCE = 88.dp

/** 떠 있는 버튼 그림자 */
private val RECORD_BUTTON_ELEVATION = 6.dp

/** 비활성 모양 "기록하기"의 포커스 링. 공통 버튼의 포커스 링과 같은 굵기와 간격이다 */
private val FOCUS_RING_WIDTH = 2.dp
private val FOCUS_RING_GAP = 2.dp

/** 불러오는 중에 보이는 식사 줄 수 */
private const val SKELETON_ROWS = 3

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** 식단 탭이 받는 콜백 묶음 */
data class MealHomeActions(
    val onDateSelected: (LocalDate) -> Unit = {},
    val onPreviousWeek: () -> Unit = {},
    val onNextWeek: () -> Unit = {},
    val onToday: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRecord: () -> Unit = {},
    val onOpenMeal: (Long) -> Unit = {},
)

/**
 * 상태와 콜백만 받는 무상태 식단 탭 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param). 상태 수집은 [MealHomeRoute]가 맡는다.
 * 위에서부터 앱바, 주간 날짜 띠, 하루 합계, 끼니별 식사 목록이다(와이어프레임 meal-list). "기록하기"는 오늘을 볼 때만 떠 있다(D7).
 * 식사 줄을 누르면 그 식사의 상세로 간다(S15P31E101-255).
 */
@Composable
fun MealHomeScreen(
    uiState: MealHomeUiState,
    actions: MealHomeActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(
            title = stringResource(R.string.meal_home_title),
            actions = {
                if (!uiState.isToday) {
                    KkugiAppBarTextAction(text = stringResource(R.string.meal_home_today), onClick = actions.onToday)
                }
            },
        )
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = if (uiState.isToday) RECORD_BUTTON_CLEARANCE else KkugiTheme.spacing.screenBottom),
            ) {
                item(key = "week") { WeekStrip(uiState = uiState, actions = actions) }
                val day = uiState.day
                when {
                    day != null -> dayContent(uiState = uiState, day = day, actions = actions)
                    uiState.failure != null -> item(key = "failure") { FailureBlock(failure = uiState.failure, onRetry = actions.onRetry) }
                    else -> item(key = "loading") { LoadingBlock() }
                }
            }
            if (uiState.isToday) {
                RecordButton(
                    unavailable = uiState.isRecordUnavailable,
                    onClick = actions.onRecord,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(KkugiTheme.spacing.globalGutter)
                            .shadow(RECORD_BUTTON_ELEVATION, RoundedCornerShape(KkugiRadius.r2)),
                )
            }
            KkugiSnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

/**
 * 떠 있는 "기록하기". 기록할 수 있으면 보통 버튼이다. 오프라인이면 비활성 모양으로 그리되 누름은 받아 이유를 알린다(REQ-MEAL-13).
 * 공통 버튼은 비활성일 때 누름과 포커스를 받지 않으므로, 홈 촬영 버튼처럼 안쪽 공통 버튼은 모양만 그리고 그 위에 덮은 투명한 면이
 * 누름, 키보드 포커스를 받는다(플랜 S15P31E101-402 D3). 화면 낭독기에는 "기록하기, 사용할 수 없음, 인터넷 연결 필요"로 읽힌다.
 */
@Composable
private fun RecordButton(
    unavailable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.meal_home_record)
    if (!unavailable) {
        KkugiButton(text = label, onClick = onClick, modifier = modifier, size = KkugiButtonSize.Medium, prefixIcon = KkugiIcons.plus)
        return
    }
    val unavailableState = stringResource(R.string.meal_home_record_unavailable_state)
    val currentOnClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val ringColor = KkugiTheme.colors.strokeFocusRing
    val shape = RoundedCornerShape(KkugiRadius.r2)
    Box(
        modifier =
            modifier.drawWithContent {
                drawContent()
                if (focused) {
                    val stroke = FOCUS_RING_WIDTH.toPx()
                    val inset = FOCUS_RING_GAP.toPx() + stroke / 2
                    val outline = shape.createOutline(Size(size.width + inset * 2, size.height + inset * 2), layoutDirection, this)
                    translate(left = -inset, top = -inset) {
                        drawOutline(outline = outline, color = ringColor, style = Stroke(width = stroke))
                    }
                }
            },
    ) {
        KkugiButton(
            text = label,
            onClick = {},
            modifier = Modifier.clearAndSetSemantics {},
            size = KkugiButtonSize.Medium,
            enabled = false,
            prefixIcon = KkugiIcons.plus,
        )
        // 안쪽 버튼보다 나중에 그려 위에 놓인다. 터치는 위에 놓인 이 면만 받고 안쪽 버튼에는 닿지 않는다
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .semantics {
                        contentDescription = label
                        stateDescription = unavailableState
                    }.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = { currentOnClick() },
                    ),
        )
    }
}

private fun LazyListScope.dayContent(
    uiState: MealHomeUiState,
    day: DailyMeals,
    actions: MealHomeActions,
) {
    item(key = "total") { DayTotal(date = uiState.selectedDate, isToday = uiState.isToday, total = day.total, targetKcal = day.targetKcal) }
    val groups = uiState.groups
    if (groups.isEmpty()) {
        item(key = "empty") { EmptyBlock(isToday = uiState.isToday) }
        return
    }
    groups.forEach { group ->
        item(key = "header-${group.mealType}") {
            KkugiListHeader(
                text = MealType.entries.firstOrNull { it.name == group.mealType }?.label ?: group.mealType,
                modifier = Modifier.padding(top = KkugiTheme.spacing.x2),
                trailing = {
                    Text(
                        text = stringResource(R.string.meal_home_kcal, group.kcal.kcalText()),
                        style = KkugiTheme.typography.t4.tabularNumbers(),
                        color = KkugiTheme.colors.fgNeutralSubtle,
                    )
                },
            )
        }
        items(group.meals, key = { "meal-${it.id}" }) { meal -> MealRow(meal = meal, onClick = { actions.onOpenMeal(meal.id) }) }
    }
}

/** 이번 주 머리(연월, 앞뒤 주 이동)와 7일 날짜 띠. 오늘 뒤의 날짜는 비활성이다(D3) */
@Composable
private fun WeekStrip(
    uiState: MealHomeUiState,
    actions: MealHomeActions,
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.meal_home_month, uiState.selectedDate.year, uiState.selectedDate.monthValue),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold),
                color = KkugiTheme.colors.fgNeutral,
            )
            KkugiIconButton(
                icon = KkugiIcons.chevronLeft,
                contentDescription = stringResource(R.string.meal_home_previous_week),
                onClick = actions.onPreviousWeek,
            )
            KkugiIconButton(
                icon = KkugiIcons.chevronRight,
                contentDescription = stringResource(R.string.meal_home_next_week),
                onClick = actions.onNextWeek,
                enabled = uiState.canGoNextWeek,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.x1).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.x1),
        ) {
            uiState.week.forEach { date ->
                DayCell(
                    date = date,
                    selected = date == uiState.selectedDate,
                    enabled = date <= uiState.today,
                    onClick = { actions.onDateSelected(date) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val contentColor =
        when {
            selected -> colors.staticWhite
            enabled -> colors.fgNeutral
            else -> colors.fgDisabled
        }
    val description =
        stringResource(
            R.string.meal_home_day_description,
            date.monthValue,
            date.dayOfMonth,
            date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN),
        )
    Column(
        modifier =
            modifier
                .height(DAY_CELL_HEIGHT)
                .clip(RoundedCornerShape(KkugiRadius.r3))
                .background(if (selected) colors.bgNeutralSolid else Color.Transparent)
                .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN),
            style = KkugiTheme.typography.t2,
            color =
                if (selected) {
                    contentColor
                } else if (enabled) {
                    colors.fgNeutralMuted
                } else {
                    colors.fgDisabled
                },
        )
        Text(
            text = date.dayOfMonth.toString(),
            style =
                KkugiTheme.typography.t5
                    .copy(fontWeight = FontWeight.Bold)
                    .tabularNumbers(),
            color = contentColor,
        )
    }
}

/** 하루 합계(`.ml-sum`). 칼로리와 탄수화물·단백질·지방은 서버 합계 그대로다(Q-MEAL-19). 목표가 있으면 "먹은 / 목표kcal"로 보인다(REQ-COACH-03) */
@Composable
private fun DayTotal(
    date: LocalDate,
    isToday: Boolean,
    total: Nutrition,
    targetKcal: BigDecimal?,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    KkugiCard(
        modifier = Modifier.fillMaxWidth().padding(start = spacing.globalGutter, end = spacing.globalGutter, top = spacing.x4),
        style = KkugiCardStyle.Weak,
    ) {
        Text(
            text =
                if (isToday) {
                    stringResource(R.string.meal_home_total_today)
                } else {
                    stringResource(R.string.meal_home_total_date, date.monthValue, date.dayOfMonth)
                },
            style = KkugiTheme.typography.t4,
            color = colors.fgNeutralMuted,
        )
        Text(
            text =
                if (targetKcal != null) {
                    stringResource(R.string.meal_home_kcal_with_target, total.kcal.kcalText(), targetKcal.kcalText())
                } else {
                    stringResource(R.string.meal_home_kcal, total.kcal.kcalText())
                },
            modifier = Modifier.padding(top = spacing.x1),
            style =
                KkugiTheme.typography.t9
                    .copy(fontWeight = FontWeight.Bold)
                    .tabularNumbers(),
            color = colors.fgNeutral,
        )
        Row(
            modifier = Modifier.padding(top = spacing.x3),
            horizontalArrangement = Arrangement.spacedBy(spacing.x4),
        ) {
            NutrientText(stringResource(R.string.meal_home_carbohydrate, total.carbohydrateG.gramText()), colors.nutrientCarb)
            NutrientText(stringResource(R.string.meal_home_protein, total.proteinG.gramText()), colors.nutrientProtein)
            NutrientText(stringResource(R.string.meal_home_fat, total.fatG.gramText()), colors.nutrientFat)
        }
    }
}

@Composable
private fun NutrientText(
    text: String,
    dotColor: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(NUTRIENT_DOT_SIZE).background(dotColor, CircleShape))
        Spacer(modifier = Modifier.width(KkugiTheme.spacing.x1))
        Text(text = text, style = KkugiTheme.typography.t3.tabularNumbers(), color = KkugiTheme.colors.fgNeutralMuted)
    }
}

/** 식사 한 줄(`.ml-item`). 누르면 상세로 간다. 사진 표시는 이번 범위 밖이라 빈 음식 사진 칸을 둔다(D9) */
@Composable
private fun MealRow(
    meal: MealSummary,
    onClick: () -> Unit,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
        horizontalArrangement = Arrangement.spacedBy(spacing.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiFoodPhoto()
        Column(modifier = Modifier.weight(1f)) {
            Text(text = meal.eatenAt.format(TIME_FORMAT), style = KkugiTheme.typography.t3.tabularNumbers(), color = colors.fgNeutralSubtle)
            Text(
                text = meal.foodNames.joinToString(", "),
                style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold),
                color = colors.fgNeutral,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(R.string.meal_home_kcal, meal.nutrition.kcal.kcalText()),
            style =
                KkugiTheme.typography.t5
                    .copy(fontWeight = FontWeight.Bold)
                    .tabularNumbers(),
            color = colors.fgNeutral,
        )
    }
}

/** 빈 상태(규격 4장): 점선 빈 칸과 한 줄 안내. 행동 버튼은 떠 있는 "기록하기"가 맡는다 */
@Composable
private fun EmptyBlock(isToday: Boolean) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.x3),
    ) {
        KkugiFoodPhoto()
        Text(
            text = stringResource(if (isToday) R.string.meal_home_empty_today else R.string.meal_home_empty_date),
            style = KkugiTheme.typography.t5,
            color = KkugiTheme.colors.fgNeutralMuted,
        )
    }
}

/** 보일 값 없이 실패했다. 이유와 다시 시도 버튼을 보인다(D6) */
@Composable
private fun FailureBlock(
    failure: MealHomeFailure,
    onRetry: () -> Unit,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.x3),
    ) {
        Text(
            text = stringResource(if (failure == MealHomeFailure.NETWORK) R.string.meal_home_network_failed else R.string.meal_home_failed),
            style = KkugiTheme.typography.t5,
            color = KkugiTheme.colors.fgNeutralMuted,
        )
        KkugiButton(
            text = stringResource(R.string.meal_home_retry),
            onClick = onRetry,
            size = KkugiButtonSize.Medium,
            variant = KkugiButtonVariant.NeutralWeak,
        )
    }
}

/** 보일 값 없이 불러오는 중(규격 4장 스켈레톤). 읽어 줄 때는 한 문장으로 알린다 */
@Composable
private fun LoadingBlock() {
    val spacing = KkugiTheme.spacing
    val description = stringResource(R.string.meal_home_loading)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.globalGutter, vertical = spacing.x4)
                .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(spacing.x4),
    ) {
        KkugiSkeleton(modifier = Modifier.fillMaxWidth().heightIn(min = 108.dp), shape = RoundedCornerShape(KkugiRadius.r4))
        repeat(SKELETON_ROWS) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.x3), verticalAlignment = Alignment.CenterVertically) {
                KkugiSkeleton(modifier = Modifier.size(56.dp), shape = RoundedCornerShape(KkugiRadius.r3))
                KkugiSkeleton(modifier = Modifier.weight(1f).height(20.dp))
            }
        }
    }
}

/** 칼로리는 정수로 반올림해 천 단위 쉼표를 붙인다(REQ-MEAL-08) */
private fun BigDecimal.kcalText(): String = NumberFormat.getIntegerInstance(Locale.KOREA).format(setScale(0, RoundingMode.HALF_UP))

/** 그램은 소수 첫째 자리로 반올림하고 끝의 0은 지운다(REQ-MEAL-08) */
private fun BigDecimal.gramText(): String = setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun MealHomeScreenPreview() {
    val today = LocalDate.of(2026, 10, 26)
    val zero = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    KkugiTheme {
        MealHomeScreen(
            uiState =
                MealHomeUiState(
                    today = today,
                    day =
                        DailyMeals(
                            date = today,
                            meals =
                                listOf(
                                    MealSummary(
                                        1,
                                        "BREAKFAST",
                                        LocalTime.of(8, 12),
                                        listOf("그릭요거트", "그래놀라"),
                                        zero.copy(kcal = BigDecimal(420)),
                                    ),
                                    MealSummary(2, "LUNCH", LocalTime.of(12, 31), listOf("비빔밥"), zero.copy(kcal = BigDecimal(560))),
                                ),
                            total = Nutrition(BigDecimal(980), BigDecimal("134.5"), BigDecimal("34.2"), BigDecimal("25")),
                        ),
                ),
            actions = MealHomeActions(),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun MealHomeScreenOfflinePreview() {
    val today = LocalDate.of(2026, 10, 26)
    KkugiTheme {
        MealHomeScreen(
            uiState = MealHomeUiState(today = today, failure = MealHomeFailure.NETWORK, isOffline = true),
            actions = MealHomeActions(),
        )
    }
}
