package com.nyamnyam.feature.home.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeNotification
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.ui.notification.NotificationGrouping
import com.nyamnyam.feature.home.ui.notification.iconOf
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GHomeFeedCards(
    state: HomeUiState,
    onOpenChat: () -> Unit,
    onOpenWeeklyReport: (LocalDate) -> Unit,
    onLastMeal: (HomeLastMealFood) -> Unit,
    onOpenNotifications: () -> Unit,
    onNotificationClick: (HomeNotification) -> Unit,
    lastMealDismissed: Boolean,
    onDismissLastMeal: () -> Unit,
) {
    FeedLinkCard("꾸기 챗봇", "궁금한 영양 이야기를 나눠 보세요", "chat", onOpenChat)
    val week = state.latestReportWeek
    FeedLinkCard(
        HomeTexts.WEEKLY_REPORT,
        week?.let { "${it.monthValue}월 ${it.dayOfMonth}일 주" } ?: "아직 리포트가 없어요",
        "chart",
        week?.let { { onOpenWeeklyReport(it) } },
    )
    val meal = state.lastMeal?.takeIf { !it.hidden && it.status == LastMealStatus.RECOMMENDED && it.food != null }
    if (meal != null && !lastMealDismissed) {
        val dismissState = rememberSwipeToDismissBoxState()
        LaunchedEffect(dismissState.currentValue) {
            if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) onDismissLastMeal()
        }
        SwipeToDismissBox(state = dismissState, backgroundContent = {}) {
            val food = requireNotNull(meal.food)
            FeedLinkCard(
                HomeTexts.LAST_MEAL_TITLE,
                "${food.name} · ${food.grams}g · ${food.nutrition.kcal.toPlainString()} kcal",
                "meal",
                { onLastMeal(food) },
                Modifier.semantics {
                    contentDescription =
                        listOfNotNull(
                            HomeTexts.LAST_MEAL_TITLE,
                            food.name,
                            "${food.grams}g",
                            "${food.nutrition.kcal.toPlainString()} kcal",
                            meal.reason,
                            HomeTexts.LAST_MEAL_RECORD,
                        ).joinToString(", ")
                    dismiss {
                        onDismissLastMeal()
                        true
                    }
                },
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = GTheme.spacing.small), verticalAlignment = Alignment.CenterVertically) {
        GText("알림", Modifier.weight(1f).semantics { heading() }, style = GTheme.typography.section)
        GText(
            "모두 보기 ›",
            Modifier
                .heightIn(min = GTheme.spacing.touchTarget)
                .clickable(role = Role.Button, onClick = onOpenNotifications)
                .padding(vertical = GTheme.spacing.gap),
            style = GTheme.typography.label,
            color = GTheme.colors.muted,
        )
    }
    GCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = GTheme.spacing.gap, vertical = GTheme.spacing.tiny)) {
        if (state.notifications.isEmpty()) {
            GText("새 알림이 없어요", Modifier.padding(vertical = GTheme.spacing.gap), color = GTheme.colors.muted)
        } else {
            val today = LocalDate.now(FEED_KOREA)
            state.notifications
                .sortedByDescending { it.sentAt.toInstant() }
                .take(FEED_NOTIFICATION_LIMIT)
                .forEachIndexed { index, item ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
                    FeedNotificationRow(item, NotificationGrouping.timeLabel(item, today)) { onNotificationClick(item) }
                }
        }
    }
}

@Composable
private fun FeedLinkCard(
    title: String,
    subtitle: String,
    icon: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    GCard(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GTheme.radius.card))
            .alpha(if (onClick == null) .5f else 1f)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {},
        contentPadding = PaddingValues(horizontal = GTheme.spacing.gap, vertical = GTheme.spacing.small),
    ) {
        Row(
            Modifier.heightIn(min = GTheme.spacing.touchTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            Box(
                Modifier.size(FEED_ICON_TILE).background(GTheme.colors.primarySoft, RoundedCornerShape(FEED_ICON_RADIUS)),
                contentAlignment = Alignment.Center,
            ) {
                GIcon(icon, null, Modifier.size(FEED_ICON), tint = GTheme.colors.primaryInk)
            }
            Column(Modifier.weight(1f)) {
                GText(title, style = GTheme.typography.label)
                GText(subtitle, style = GTheme.typography.caption, color = GTheme.colors.muted, maxLines = 1)
            }
            if (onClick != null) GIcon("chev", null, Modifier.size(GTheme.spacing.medium), tint = GTheme.colors.muted)
        }
    }
}

/** 알림함 한 줄과 같은 규칙(종류별 아이콘, 안 읽음 점, 보낸 시각)을 홈에서 짧게 보인다 */
@Composable
private fun FeedNotificationRow(
    item: HomeNotification,
    time: String,
    onClick: () -> Unit,
) {
    val (icon, tint) = iconOf(item.type)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = GTheme.spacing.touchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(item.title, item.body, time, if (!item.read) "안 읽음" else null).joinToString(", ")
            }.padding(vertical = GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        Box(
            Modifier.size(FEED_ICON_TILE).background(tint.copy(alpha = .14f), RoundedCornerShape(FEED_ICON_RADIUS)),
            contentAlignment = Alignment.Center,
        ) {
            GIcon(icon, null, Modifier.size(FEED_ICON), tint = tint)
        }
        Column(Modifier.weight(1f)) {
            GText(
                item.title,
                style = GTheme.typography.label,
                color = if (item.read) GTheme.colors.muted else GTheme.colors.text,
                maxLines = 1,
            )
            GText(item.body, style = GTheme.typography.caption, color = GTheme.colors.muted, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GText(time, style = GTheme.typography.caption, color = GTheme.colors.muted)
            if (!item.read) Box(Modifier.size(FEED_UNREAD_DOT).background(GTheme.colors.pink, CircleShape))
        }
    }
}

private val FEED_ICON_TILE = 36.dp
private val FEED_ICON_RADIUS = 12.dp
private val FEED_ICON = 18.dp
private val FEED_UNREAD_DOT = 8.dp
private const val FEED_NOTIFICATION_LIMIT = 5
private val FEED_KOREA: ZoneId = ZoneId.of("Asia/Seoul")
