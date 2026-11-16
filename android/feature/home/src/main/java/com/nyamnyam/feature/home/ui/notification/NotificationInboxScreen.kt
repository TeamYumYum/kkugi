package com.nyamnyam.feature.home.ui.notification

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GEmptyState
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeNotification
import java.time.LocalDate

/**
 * 시안 G의 H4 알림함(S15P31E101-615). 안 읽은 알림을 "오늘", "이번 주", "이전"으로 묶어 최신순으로 보인다.
 * 읽은 알림은 ViewModel이 걸러 보이지 않는다(S15P31E101-736). 안 읽은 항목에는 오른쪽에 분홍 점을 둔다. 목록 끝에 닿으면 다음 페이지를 받는다.
 *
 * @param today 한국 시간 오늘. 묶음과 시각 표기의 기준이다. 테스트가 고정한다
 */
@Composable
fun NotificationInboxScreen(
    uiState: NotificationInboxUiState,
    today: LocalDate,
    onBack: () -> Unit,
    onClick: (HomeNotification) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background).padding(horizontal = GTheme.spacing.gutter)) {
        GAppBar(NotificationTexts.TITLE, onBack = onBack, padHorizontal = false)
        when {
            uiState.isLoading -> GLoadingState()
            uiState.error ->
                GErrorState(
                    onRetry = onRetry,
                    message = if (uiState.isOffline) NotificationTexts.OFFLINE else NotificationTexts.ERROR,
                )
            uiState.isEmpty -> GEmptyState(NotificationTexts.EMPTY_TITLE, message = NotificationTexts.EMPTY_MESSAGE)
            else ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                ) {
                    NotificationGrouping.sections(uiState.items, today).forEach { section ->
                        item(key = "title-${section.title}") {
                            GText(
                                section.title,
                                Modifier.padding(top = GTheme.spacing.small).semantics { heading() },
                                style = GTheme.typography.label,
                                color = GTheme.colors.muted,
                            )
                        }
                        item(key = "card-${section.title}") {
                            GCard(Modifier.fillMaxWidth()) {
                                section.items.forEach { item ->
                                    NotificationRow(item, NotificationGrouping.timeLabel(item, today)) { onClick(item) }
                                }
                            }
                        }
                    }
                    item(key = "footer") {
                        NotificationFooter(uiState, onLoadMore)
                    }
                }
        }
    }
}

/** 목록 끝. 다음 페이지가 있으면 보이는 순간 받는다. 실패하면 다시 시도를 둔다 */
@Composable
private fun NotificationFooter(
    uiState: NotificationInboxUiState,
    onLoadMore: () -> Unit,
) {
    when {
        uiState.loadMoreError ->
            GButton(NotificationTexts.LOAD_MORE_RETRY, onLoadMore, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
        uiState.hasNext -> {
            LaunchedEffect(uiState.items.size) { onLoadMore() }
            GLoadingState(message = NotificationTexts.LOADING_MORE)
        }
        else -> Box(Modifier.heightIn(min = GTheme.spacing.bottomSpace))
    }
}

/** 알림 한 줄. 종류 아이콘, 굵은 제목, "본문 · 시각", 안 읽음 점. 한 덩어리로 낭독한다 */
@Composable
private fun NotificationRow(
    item: HomeNotification,
    time: String,
    onClick: () -> Unit,
) {
    val (icon, tint) = iconOf(item.type)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = GTheme.spacing.touchTarget)
            .clickable(role = Role.Button, onClickLabel = NotificationTexts.OPEN, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = NotificationTexts.rowDescription(item.title, item.body, time, !item.read)
            },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        Box(
            Modifier.size(ICON_TILE).clip(RoundedCornerShape(ICON_TILE_RADIUS)).background(GTheme.colors.background),
            contentAlignment = Alignment.Center,
        ) {
            GIcon(icon, null, Modifier.size(ICON), tint = tint)
        }
        Column(Modifier.weight(1f)) {
            GText(item.title, style = GTheme.typography.label)
            GText("${item.body} · $time", style = GTheme.typography.caption, color = GTheme.colors.muted)
        }
        if (!item.read) {
            Box(
                Modifier
                    .padding(top = GTheme.spacing.tiny)
                    .size(UNREAD_DOT)
                    .clip(CircleShape)
                    .background(GTheme.colors.pink),
            )
        }
    }
}

/** 종류별 아이콘과 색(시안 H4). 모르는 종류는 종 아이콘이다 */
@Composable
internal fun iconOf(type: String): Pair<String, Color> =
    when (type) {
        HomeNotification.TYPE_LAST_MEAL -> "meal" to GTheme.colors.sky
        HomeNotification.TYPE_WEEKLY_REPORT -> "chart" to GTheme.colors.primaryInk
        HomeNotification.TYPE_BADGE -> "badge" to GTheme.colors.pink
        else -> "bell" to GTheme.colors.muted
    }

private val ICON_TILE = 34.dp
private val ICON_TILE_RADIUS = 12.dp
private val ICON = 18.dp
private val UNREAD_DOT = 8.dp

/** 알림함 화면의 문구 */
internal object NotificationTexts {
    const val TITLE = "알림"
    const val OPEN = "열기"
    const val EMPTY_TITLE = "새 알림이 없어요"
    const val EMPTY_MESSAGE = "읽은 알림은 목록에서 사라져요. 끼니 추천이나 주간 리포트가 오면 여기에 모여요."
    const val ERROR = "알림을 불러오지 못했어요. 잠시 뒤에 다시 시도해 주세요."
    const val OFFLINE = "인터넷에 연결되어 있지 않아요. 연결을 확인하고 다시 시도해 주세요."
    const val LOADING_MORE = "알림을 더 불러오는 중이에요"
    const val LOAD_MORE_RETRY = "알림 더 불러오기"

    fun rowDescription(
        title: String,
        body: String,
        time: String,
        unread: Boolean,
    ): String = listOfNotNull(title, body, time, if (unread) "안 읽음" else null).joinToString(", ")
}
