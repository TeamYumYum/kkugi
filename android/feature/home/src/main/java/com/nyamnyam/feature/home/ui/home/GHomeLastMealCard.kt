package com.nyamnyam.feature.home.ui.home

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeLastMealPage
import java.time.Instant

/**
 * 왼쪽 위의 펼치는 마지막 끼니 카드(시안 E05 `KKD_card`, `kit/home-d.js`의 `renderCard`).
 *
 * 접힘은 두 줄이다. 제목과 남은 시간, 그리고 음식 이름·열량·"눌러서 보기"다. 누르면 화면 폭으로 펼쳐져 장 넘김, 음식마다 양·탄단지·열량,
 * 서버가 준 추천 이유, 다시 추천(남은 횟수), 이대로 기록, 거두는 시각이 나온다. 다시 추천을 처리하는 동안은 카드 위에 진행 안내를 덮는다.
 * 남은 시간이 한 시간 이하면 시간 표시를 분홍으로 바꾼다.
 *
 * @param pageIndex 지금 보이는 장의 순서(0부터)
 * @param now 남은 시간을 셀 지금 시각
 * @param onTouched 펼친 카드 안을 만졌다. 저절로 접는 예약을 끈다
 * @param onPage 넘길 장의 순서(0부터)
 * @param onRecord 보던 장의 음식 전부
 */
@Composable
internal fun GHomeLastMealCard(
    meal: HomeLastMeal,
    page: HomeLastMealPage,
    pageIndex: Int,
    open: Boolean,
    now: Instant,
    collapsedWidth: Dp,
    expandedWidth: Dp,
    onOpen: () -> Unit,
    onCollapse: () -> Unit,
    onTouched: () -> Unit,
    onPage: (Int) -> Unit,
    onRefresh: () -> Unit,
    onRecord: (List<HomeLastMealFood>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = spring<Dp>(dampingRatio = CARD_DAMPING, stiffness = Spring.StiffnessMediumLow)
    val width by animateDpAsState(if (open) expandedWidth else collapsedWidth, motion, label = "last-meal-card-width")
    val minutesLeft = meal.expiresAt?.let { HomeTexts.lastMealMinutesLeft(it, now) } ?: 0
    val names = page.foods.map { it.name }
    val shape = RoundedCornerShape(GTheme.radius.card)
    val interaction =
        if (open) {
            // 펼친 카드 안의 빈 곳을 눌러도 아래의 바깥 누르기 층으로 넘어가 접히지 않게 여기서 받는다
            Modifier.pointerInput(Unit) { detectTapGestures { onTouched() } }
        } else {
            Modifier
                .clickable(onClickLabel = HomeTexts.LAST_MEAL_EXPAND, role = Role.Button, onClick = onOpen)
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription =
                        listOfNotNull(
                            HomeTexts.lastMealCardDescription(minutesLeft, names, page.totalKcal),
                            HomeTexts.LAST_MEAL_REFRESHING.takeIf { meal.refreshing },
                        ).joinToString(", ")
                    onClick(label = HomeTexts.LAST_MEAL_EXPAND) {
                        onOpen()
                        true
                    }
                }
        }
    Box(
        modifier
            .testTag(CARD_TAG)
            .width(width)
            .gCssShadow(
                shape,
                GCssShadow(y = 12.dp, blur = 25.dp, spread = (-15).dp, color = GTheme.colors.ink.copy(alpha = CARD_SHADOW_ALPHA)),
            ).clip(shape)
            .background(GTheme.colors.surface.copy(alpha = CARD_ALPHA))
            .animateContentSize(spring(dampingRatio = CARD_DAMPING, stiffness = Spring.StiffnessMediumLow)),
    ) {
        Column(
            interaction.padding(start = CARD_PADDING, end = CARD_PADDING, top = CARD_PADDING, bottom = CARD_PADDING_BOTTOM),
            verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        ) {
            CardHeader(open = open, minutesLeft = minutesLeft, onCollapse = onCollapse)
            if (open) {
                ExpandedBody(meal, page, pageIndex, onTouched, onPage, onRefresh, onRecord)
            } else {
                CollapsedBody(names, page)
            }
        }
        if (meal.refreshing) RefreshingCover(open, Modifier.matchParentSize())
    }
}

@Composable
private fun CardHeader(
    open: Boolean,
    minutesLeft: Long,
    onCollapse: () -> Unit,
) {
    val urgent = minutesLeft <= URGENT_MINUTES
    Row(
        Modifier.fillMaxWidth().heightIn(min = HEADER_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HEADER_GAP),
    ) {
        Box(
            Modifier.size(ICON_BOX).clip(RoundedCornerShape(ICON_RADIUS)).background(GTheme.colors.primarySoft),
            contentAlignment = Alignment.Center,
        ) {
            GText(HomeTexts.LAST_MEAL_ICON, Modifier.clearAndSetSemantics {}, style = GTheme.typography.caption)
        }
        GText(
            HomeTexts.LAST_MEAL_TITLE,
            Modifier.weight(1f).semantics { heading() },
            style = GTheme.typography.label.copy(fontWeight = FontWeight.ExtraBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            Modifier
                .clip(CircleShape)
                .background(if (urgent) GTheme.colors.pinkSoft else GTheme.colors.primarySoft)
                .padding(horizontal = 7.dp, vertical = 2.dp)
                .clearAndSetSemantics { contentDescription = HomeTexts.lastMealTimeLeftSpoken(minutesLeft) }
                .testTag(TIME_TAG),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val tint = if (urgent) GTheme.colors.pink else GTheme.colors.primaryInk
            GIcon("clock", null, size = 10.dp, tint = tint)
            GText(
                HomeTexts.lastMealTimeLeft(minutesLeft),
                style = GTheme.typography.caption.copy(fontWeight = FontWeight.ExtraBold),
                color = tint,
                maxLines = 1,
            )
        }
        if (open) {
            Box(
                Modifier
                    .size(SMALL_TOUCH)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onCollapse)
                    .semantics { contentDescription = HomeTexts.LAST_MEAL_COLLAPSE },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(COLLAPSE_DOT).clip(CircleShape).background(GTheme.colors.neutral),
                    contentAlignment = Alignment.Center,
                ) {
                    GIcon("chev", null, Modifier.rotate(-90f), size = 12.dp, tint = GTheme.colors.text)
                }
            }
        }
    }
}

@Composable
private fun CollapsedBody(
    names: List<String>,
    page: HomeLastMealPage,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FOOD_GAP)) {
        FoodBadge()
        Column(Modifier.weight(1f)) {
            GText(
                HomeTexts.lastMealFoodsLine(names),
                style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            GText(
                HomeTexts.lastMealCollapsedDetail(page.totalKcal),
                style = GTheme.typography.caption,
                color = GTheme.colors.muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ExpandedBody(
    meal: HomeLastMeal,
    page: HomeLastMealPage,
    pageIndex: Int,
    onTouched: () -> Unit,
    onPage: (Int) -> Unit,
    onRefresh: () -> Unit,
    onRecord: (List<HomeLastMealFood>) -> Unit,
) {
    val pageCount = meal.pages.size
    if (pageCount > 1) {
        Pager(pageIndex, pageCount) { index ->
            onTouched()
            onPage(index)
        }
    }
    page.foods.forEach { FoodRow(it) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(REASON_RADIUS))
            .background(GTheme.colors.background)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        GCharacter("f-smile", Modifier.size(REASON_CHARACTER), contentDescription = null)
        GText(page.reason, style = GTheme.typography.small, color = GTheme.colors.subtleText)
    }
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val canRefresh = meal.canRefresh
        Row(
            Modifier
                .heightIn(min = SMALL_TOUCH)
                .clip(CircleShape)
                .background(GTheme.colors.neutral)
                .clickable(enabled = canRefresh, role = Role.Button) {
                    onTouched()
                    onRefresh()
                }.semantics { contentDescription = HomeTexts.lastMealRefreshDescription(meal.refreshRemaining) }
                .graphicsLayer { alpha = if (canRefresh) 1f else DISABLED_ALPHA }
                .padding(horizontal = 10.dp)
                .testTag(REFRESH_TAG),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            GIcon("sync", null, size = 14.dp, tint = GTheme.colors.text)
            GText(meal.refreshRemaining.toString(), style = GTheme.typography.label.copy(fontWeight = FontWeight.ExtraBold))
        }
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = SMALL_TOUCH)
                .clip(CircleShape)
                .background(GTheme.colors.ink)
                .clickable(enabled = !meal.refreshing, role = Role.Button) { onRecord(page.foods) },
            contentAlignment = Alignment.Center,
        ) {
            GText(HomeTexts.LAST_MEAL_RECORD, style = GTheme.typography.buttonSmall, color = GTheme.colors.surface)
        }
    }
    meal.expiresAt?.let {
        GText(
            HomeTexts.lastMealExpiryNote(it),
            Modifier.fillMaxWidth(),
            style = GTheme.typography.caption,
            color = GTheme.colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

/** 장 넘김(`‹ 1/3 ›`). 장이 둘 이상일 때만 보인다. 첫 장과 마지막 장에서는 그쪽 화살표가 비활성이다 */
@Composable
private fun Pager(
    index: Int,
    count: Int,
    onPage: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        PagerArrow(HomeTexts.LAST_MEAL_PREVIOUS, 180f, enabled = index > 0) { onPage(index - 1) }
        GText(
            HomeTexts.lastMealPage(index + 1, count),
            Modifier.clearAndSetSemantics { contentDescription = HomeTexts.lastMealPageSpoken(index + 1, count) },
            style = GTheme.typography.caption.copy(fontWeight = FontWeight.Bold),
            color = GTheme.colors.muted,
        )
        PagerArrow(HomeTexts.LAST_MEAL_NEXT, 0f, enabled = index < count - 1) { onPage(index + 1) }
    }
}

@Composable
private fun PagerArrow(
    description: String,
    rotation: Float,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(SMALL_TOUCH)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA },
        contentAlignment = Alignment.Center,
    ) {
        GIcon("chev", null, Modifier.rotate(rotation), size = 12.dp, tint = GTheme.colors.muted)
    }
}

@Composable
private fun FoodRow(food: HomeLastMealFood) {
    val n = food.nutrition
    val amount = HomeTexts.lastMealAmount(food.grams, food.count)
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = HomeTexts.lastMealFoodDescription(food.name, amount, n.kcal, n.carbohydrateG, n.proteinG, n.fatG)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FOOD_GAP),
    ) {
        FoodBadge()
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GText(
                    food.name,
                    Modifier.weight(1f, fill = false),
                    style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GText(amount, style = GTheme.typography.caption, color = GTheme.colors.muted, maxLines = 1)
            }
            GText(
                HomeTexts.lastMealMacros(n.carbohydrateG, n.proteinG, n.fatG),
                style = GTheme.typography.caption,
                color = GTheme.colors.muted,
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            GText(HomeTexts.whole(n.kcal), style = GTheme.typography.body.copy(fontWeight = FontWeight.ExtraBold))
            GText("kcal", Modifier.padding(start = 1.dp), style = GTheme.typography.tabLabel, color = GTheme.colors.muted)
        }
    }
}

/** 음식 그림 자리. 서버가 음식 그림을 주지 않으므로 식사 아이콘을 둔다 */
@Composable
private fun FoodBadge() {
    Box(
        Modifier.size(FOOD_BADGE).clip(RoundedCornerShape(FOOD_BADGE_RADIUS)).background(GTheme.colors.neutral),
        contentAlignment = Alignment.Center,
    ) {
        GIcon("meal", null, size = 15.dp, tint = GTheme.colors.muted)
    }
}

/**
 * 다시 추천을 처리하는 동안 카드 위에 덮는 진행 안내(시안 `.kd-load`).
 * 펼친 카드에서는 아래 단추가 눌리지 않게 누름을 받는다. 접힌 카드는 그대로 눌러 펼칠 수 있다.
 */
@Composable
private fun RefreshingCover(
    blockTouches: Boolean,
    modifier: Modifier,
) {
    Box(
        modifier
            .background(GTheme.colors.surface.copy(alpha = COVER_ALPHA))
            .then(if (blockTouches) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = HomeTexts.LAST_MEAL_REFRESHING
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GCharacter("wave", Modifier.size(COVER_CHARACTER), contentDescription = null)
            GText(HomeTexts.LAST_MEAL_REFRESHING, Modifier.clearAndSetSemantics {}, style = GTheme.typography.label)
        }
    }
}

internal const val CARD_TAG = "home-last-meal-card"
internal const val TIME_TAG = "home-last-meal-time"
internal const val REFRESH_TAG = "home-last-meal-refresh"

/** 남은 시간이 이만큼(분) 이하면 시간 표시를 분홍으로 바꾼다 */
private const val URGENT_MINUTES = 60L

// 크기는 G 테마 안의 dp(시안 px ÷ 1.2)다. 누르는 칸은 40(실제 48dp)이다
private val CARD_PADDING = 10.dp
private val CARD_PADDING_BOTTOM = 8.dp
private val ROW_GAP = 5.dp
private val HEADER_HEIGHT = 22.dp
private val HEADER_GAP = 5.dp
private val ICON_BOX = 22.dp
private val ICON_RADIUS = 7.dp
private val SMALL_TOUCH = 40.dp
private val COLLAPSE_DOT = 22.dp
private val FOOD_BADGE = 27.dp
private val FOOD_BADGE_RADIUS = 8.dp
private val FOOD_GAP = 8.dp
private val REASON_RADIUS = 8.dp
private val REASON_CHARACTER = 18.dp
private val COVER_CHARACTER = 44.dp
private const val CARD_ALPHA = .96f
private const val COVER_ALPHA = .9f
private const val CARD_SHADOW_ALPHA = .55f
private const val DISABLED_ALPHA = .45f
private const val CARD_DAMPING = .78f
