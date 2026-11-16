package com.nyamnyam.feature.home.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.LocalGTabBarInset
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.home.R
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * E05 홈(시안 `e05-final.html`, `kit/home-e.js`). 꾸기가 걷는 정원이 홈 전체를 채우고, 그 위에 세 가지만 겹친다.
 * 위쪽 줄(스트릭 칩, 마이, 종), 종 아래 세로 레일(대화, 리포트), 왼쪽 위의 펼치는 마지막 끼니 카드다.
 * 남은 칼로리 숫자, 오늘 요약 시트, 꾸기 말풍선, 촬영 입구는 없다. 식사 촬영은 식사 탭에서 시작한다.
 *
 * 정원은 떠 있는 탭 바 아래까지 그리고, 높이는 보이는 화면 높이로 고정한다. 글자가 커져 위쪽 내용이 길어지면 위쪽만
 * 스크롤되고 길의 높이는 그대로다. 카드를 펼친 동안은 레일이 비켜 숨고, 카드 바깥 누르기·접기 단추·뒤로 가기로 접는다.
 * 카드가 홈을 보는 중에 새로 나타나면(보이지 않음 → 보임) [LAST_MEAL_AUTO_OPEN_MS] 동안 펼쳤다가 접는다.
 *
 * @param onOpenWeeklyReport 레일의 "리포트". 최신 리포트의 주 시작일을 넘긴다. 리포트가 없으면 단추를 보이지 않는다
 * @param onOpenNotifications 상단 줄 종 아이콘. 알림함(H4)을 연다(S15P31E101-615)
 * @param onOpenMy 상단 줄 꾸기 그림 단추. 마이를 연다(S15P31E101-654)
 * @param onOpenChat 레일의 "꾸기에게 묻기"
 * @param onLastMeal 카드의 "이대로 기록". 보던 장의 음식을 모두 넘긴다
 * @param onLastMealRefresh 카드의 "다시 추천"
 * @param onLastMealPageSelected 카드의 장 넘김. 넘길 장의 순서(0부터)를 넘긴다
 * @param clock 카드의 남은 시간, 정원의 시각별 빛, 밤 글자색에 쓴다. 한국 시간으로 읽는다. 테스트가 고정한다
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GHomeScreen(
    uiState: HomeUiState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenDietStreak: () -> Unit = {},
    onOpenWeeklyReport: (LocalDate) -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenMy: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onLastMeal: (List<HomeLastMealFood>) -> Unit = {},
    onLastMealRefresh: () -> Unit = {},
    onLastMealPageSelected: (Int) -> Unit = {},
    clock: Clock = Clock.systemUTC(),
    horizontalInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
    bottomInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
) {
    var errorDismissed by rememberSaveable { mutableStateOf(false) }
    val fullError =
        !uiState.isOffline &&
            !uiState.isLoading &&
            uiState.streaks == null &&
            uiState.calorie == null &&
            (uiState.hasError || uiState.calorieError) &&
            !errorDismissed
    val meal = uiState.lastMeal
    val page = uiState.lastMealCurrentPage
    val cardShown = uiState.lastMealVisible && meal != null && page != null && page.foods.isNotEmpty()

    var cardOpen by rememberSaveable { mutableStateOf(false) }
    // 저절로 펼친 중인지. 사용자가 카드를 만지면 끈다. 저절로 접는 예약은 이 값이 켜져 있는 동안만 산다
    var autoOpen by remember { mutableStateOf(false) }
    // 마지막으로 본 카드 표시 여부. 처음 그릴 때의 값으로 시작하므로, 다른 화면에서 돌아올 때는 저절로 펼치지 않는다
    var seenShown by rememberSaveable { mutableStateOf(cardShown) }
    LaunchedEffect(cardShown) {
        if (cardShown && !seenShown) {
            cardOpen = true
            autoOpen = true
        }
        if (!cardShown) {
            cardOpen = false
            autoOpen = false
        }
        seenShown = cardShown
    }
    LaunchedEffect(autoOpen) {
        if (autoOpen) {
            delay(LAST_MEAL_AUTO_OPEN_MS)
            cardOpen = false
            autoOpen = false
        }
    }
    val collapse = {
        cardOpen = false
        autoOpen = false
    }
    val open = cardOpen && cardShown && !fullError
    // 펼친 카드는 화면 위에 덮인 층이라 뒤로 가기가 앱을 끝내기 전에 카드부터 접는다
    CollapseOnBack(enabled = open, onBack = collapse)
    val now = rememberHomeNow(clock)
    val bottomInset = maxOf(LocalGTabBarInset.current, bottomInsets.asPaddingValues().calculateBottomPadding())
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        if (fullError) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(horizontalInsets).windowInsetsPadding(bottomInsets)) {
                GHomeError(onRetry = actions.onRetry, onHome = {
                    errorDismissed = true
                    actions.onRetry()
                })
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val viewport = maxHeight
                val dark = isSceneDark(now)
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = actions.onRefresh,
                    modifier =
                        Modifier.fillMaxSize().semantics {
                            customActions =
                                listOf(CustomAccessibilityAction(HomeTexts.REFRESH_ACTION) { actions.onRefresh().let { true } })
                        },
                ) {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        // 길의 높이가 위쪽 내용 길이를 따라 움직이지 않게 장면은 보이는 화면 높이로 고정한다
                        HomeWalkingScene(
                            walking = !uiState.isOffline,
                            sleeping = uiState.isOffline,
                            cheer = uiState.kkugiCheer,
                            modifier = Modifier.fillMaxWidth().height(viewport).testTag(SCENE_TAG),
                            clock = clock,
                        )
                        // 장면은 전체 폭을 유지하고, 카드와 버튼에만 가로 안전 여백을 준다.
                        BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(horizontalInsets)) {
                            val width = maxWidth
                            GHomeOverlay(
                                minHeight = viewport,
                                bottomInset = bottomInset,
                                top = {
                                    GHomeTop(
                                        state = uiState,
                                        onOpenDietStreak = onOpenDietStreak,
                                        onOpenNotifications = onOpenNotifications,
                                        onOpenMy = onOpenMy,
                                        onOpenDevMenu = actions.onOpenDevMenu,
                                    )
                                },
                                rail = {
                                    GHomeRail(
                                        away = open,
                                        dark = dark,
                                        reportWeek = uiState.latestReportWeek,
                                        reportUnread = uiState.hasUnreadReport,
                                        onOpenChat = onOpenChat,
                                        onOpenWeeklyReport = onOpenWeeklyReport,
                                    )
                                },
                                scrim = {
                                    if (open) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .testTag(SCRIM_TAG)
                                                .pointerInput(Unit) { detectTapGestures { collapse() } },
                                        )
                                    }
                                },
                                card = {
                                    if (cardShown && meal != null && page != null) {
                                        GHomeLastMealCard(
                                            meal = meal,
                                            page = page,
                                            pageIndex = uiState.lastMealPage,
                                            open = open,
                                            now = now,
                                            collapsedWidth = width - SIDE - RAIL_END - RAIL_ITEM - CARD_RAIL_GAP,
                                            expandedWidth = width - SIDE * 2,
                                            onOpen = { cardOpen = true },
                                            onCollapse = collapse,
                                            onTouched = { autoOpen = false },
                                            onPage = onLastMealPageSelected,
                                            onRefresh = onLastMealRefresh,
                                            onRecord = { foods ->
                                                collapse()
                                                onLastMeal(foods)
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        // 떠 있는 탭 바 위로 올린다. 탭 바가 없는 화면에서는 0이다
        KkugiSnackbarHost(
            snackbarHostState,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(horizontalInsets).padding(bottom = bottomInset),
        )
    }
}

/**
 * 장면 위에 겹치는 층. 위쪽 줄(배너 포함)을 먼저 재고, 그 아래에 카드(왼쪽)와 레일(오른쪽)을 놓는다.
 * 그리는 순서는 위쪽 줄 → 레일 → 바깥 누르기 층 → 카드다. 펼친 카드 바깥을 누르면 이 층이 받아 카드를 접는다.
 * 높이는 보이는 화면 높이보다 작아지지 않고, 내용이 길면 탭 바 여백까지 더해 늘어난다(위쪽이 스크롤된다).
 */
@Composable
private fun GHomeOverlay(
    minHeight: Dp,
    bottomInset: Dp,
    top: @Composable () -> Unit,
    rail: @Composable () -> Unit,
    scrim: @Composable () -> Unit,
    card: @Composable () -> Unit,
) {
    Layout(contents = listOf(top, rail, scrim, card), modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val (tops, rails, scrims, cards) = measurables
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val topPlaced = tops.map { it.measure(loose) }
        val topHeight = topPlaced.maxOfOrNull { it.height } ?: 0
        val railPlaced = rails.map { it.measure(loose) }
        val cardPlaced = cards.map { it.measure(loose) }
        val railY = topHeight + RAIL_TOP_GAP.roundToPx()
        val cardY = topHeight + CARD_TOP_GAP.roundToPx()
        val contentBottom =
            maxOf(
                railY + (railPlaced.maxOfOrNull { it.height } ?: 0),
                cardY + (cardPlaced.maxOfOrNull { it.height } ?: 0),
            ) + bottomInset.roundToPx()
        val height = maxOf(minHeight.roundToPx(), contentBottom)
        val scrimPlaced = scrims.map { it.measure(Constraints.fixed(width, height)) }
        layout(width, height) {
            topPlaced.forEach { it.place(0, 0) }
            railPlaced.forEach { it.place(width - RAIL_END.roundToPx() - it.width, railY) }
            scrimPlaced.forEach { it.place(0, 0) }
            cardPlaced.forEach { it.place(SIDE.roundToPx(), cardY) }
        }
    }
}

/** 위쪽 줄(스트릭 칩, 마이, 종)과 그 아래 오프라인 배너·일부 오류 안내 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GHomeTop(
    state: HomeUiState,
    onOpenDietStreak: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenMy: () -> Unit,
    onOpenDevMenu: (() -> Unit)?,
) {
    // 정원은 상태 표시줄 뒤까지 그리므로 위쪽 줄만 상태 표시줄 아래로 내린다(성장 탭과 같은 방식, S15P31E101-704)
    Column(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(start = SIDE, end = SIDE, top = GTheme.spacing.small),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = GTheme.spacing.touchTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TOP_GAP),
        ) {
            state.streaks?.let { streaks ->
                Row(
                    Modifier
                        .heightIn(min = GTheme.spacing.touchTarget)
                        .combinedClickable(
                            onClickLabel = "스트릭 보기",
                            onLongClickLabel = onOpenDevMenu?.let { HomeTexts.DEV_MENU },
                            onLongClick = onOpenDevMenu,
                            onClick = onOpenDietStreak,
                        ).clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = HomeTexts.streakRowDescription(streaks.dietDays, streaks.workoutWeeks)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TOP_GAP),
                ) {
                    GHomeStreakChip(R.drawable.home_ic_fork_diagonal, HomeTexts.chipDays(streaks.dietDays), GTheme.colors.primaryInk)
                    GHomeStreakChip(KkugiIcons.dumbbellFill, HomeTexts.chipWeeks(streaks.workoutWeeks), GTheme.colors.pink)
                }
            }
            Spacer(Modifier.weight(1f))
            // 마이는 탭에서 빠져 여기로 들어온다(S15P31E101-654). 알림이 오른쪽 끝에 남도록 종 왼쪽에 둔다
            GHomeMy(onOpenMy)
            GHomeBell(state.unreadNotificationCount > 0, onOpenNotifications)
        }
        if (state.isOffline) {
            GOfflineBanner(Modifier.fillMaxWidth(), message = HomeTexts.offlineSceneBanner(state.offlineSince))
        }
        if (!state.isOffline && (state.hasError || state.calorieError)) GCallout(HomeTexts.PARTIAL_ERROR, Modifier.fillMaxWidth())
    }
}

/** 상단 스트릭 칩. 그림은 성장 길·스트릭 달력과 같은 포크(식단)·덤벨(운동)이다(S15P31E101-664) */
@Composable
private fun GHomeStreakChip(
    @DrawableRes icon: Int,
    text: String,
    tint: Color,
) {
    Row(
        Modifier
            .background(GTheme.colors.surface.copy(alpha = GLASS_ALPHA), CircleShape)
            .padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KkugiIcon(icon = icon, contentDescription = null, size = 18.dp, tint = tint)
        GText(text, style = GTheme.typography.label, color = tint)
    }
}

/** 상단 줄 꾸기 그림 단추(시안 `.ke-av`). 마이로 간다. 마이가 하단 탭에서 빠지면서 생긴 입구다(S15P31E101-654) */
@Composable
private fun GHomeMy(onClick: () -> Unit) {
    Box(
        Modifier
            .size(MY_BUTTON)
            .gCssShadow(CircleShape, roundShadow())
            .clip(CircleShape)
            .background(GTheme.colors.surface)
            .border(MY_RING, GTheme.colors.surface, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = HomeTexts.MY_BUTTON },
        contentAlignment = Alignment.Center,
    ) {
        GCharacter("f-idle", Modifier.size(MY_CHARACTER), contentDescription = null)
    }
}

/** 상단 줄 오른쪽 종(시안 `.kk-round.glass`). 안 읽은 알림이 있으면 오른쪽 위에 분홍 점을 둔다(S15P31E101-615 D4) */
@Composable
private fun GHomeBell(
    hasUnread: Boolean,
    onClick: () -> Unit,
) {
    GHomeRound(
        icon = "bell",
        dot = hasUnread,
        modifier =
            Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = HomeTexts.notificationBell(hasUnread) },
    )
}

/** 정원 위에 뜨는 둥근 반투명 단추 모양. 종과 레일이 같이 쓴다 */
@Composable
private fun GHomeRound(
    icon: String,
    dot: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        Modifier
            .size(ROUND)
            .gCssShadow(CircleShape, roundShadow())
            .clip(CircleShape)
            .background(GTheme.colors.surface.copy(alpha = GLASS_ALPHA))
            .then(modifier),
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, null, size = ROUND_ICON, tint = GTheme.colors.text)
        if (dot) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DOT_INSET, end = DOT_INSET)
                    .size(DOT)
                    .clip(CircleShape)
                    .background(GTheme.colors.pink),
            )
        }
    }
}

@Composable
private fun roundShadow() = GCssShadow(y = 5.dp, blur = 13.dp, spread = (-8).dp, color = GTheme.colors.ink.copy(alpha = SHADOW_ALPHA))

/**
 * 종 아래 세로 레일(시안 `.ke-rail`). 대화와 리포트 단추다. 카드를 펼친 동안은 오른쪽으로 비켜 사라지고 누를 수 없다.
 * 밤 정원(21:20~6:00)에서는 글자 받침을 어둡게, 글자를 희게 바꿔 읽히게 한다(시안 `.ke-night .ke-cap`).
 */
@Composable
private fun GHomeRail(
    away: Boolean,
    dark: Boolean,
    reportWeek: LocalDate?,
    reportUnread: Boolean,
    onOpenChat: () -> Unit,
    onOpenWeeklyReport: (LocalDate) -> Unit,
) {
    val shown by animateFloatAsState(
        if (away) 0f else 1f,
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "home-rail",
    )
    Column(
        Modifier
            .testTag(RAIL_TAG)
            .graphicsLayer {
                alpha = shown
                translationX = (1f - shown) * RAIL_AWAY.toPx()
            }.then(if (away) Modifier.clearAndSetSemantics {} else Modifier),
        verticalArrangement = Arrangement.spacedBy(RAIL_GAP),
    ) {
        GHomeRailButton(
            icon = "chat",
            label = HomeTexts.RAIL_CHAT,
            description = HomeTexts.RAIL_CHAT_DESCRIPTION,
            dot = false,
            enabled = !away,
            dark = dark,
            onClick = onOpenChat,
        )
        // 리포트가 없으면 흐린 채 눌러도 반응이 없는 단추가 되므로 단추를 숨긴다(S15P31E101-704)
        if (reportWeek != null) {
            GHomeRailButton(
                icon = "chart",
                label = HomeTexts.RAIL_REPORT,
                description = HomeTexts.reportRailDescription(reportUnread),
                dot = reportUnread,
                enabled = !away,
                dark = dark,
                onClick = { onOpenWeeklyReport(reportWeek) },
            )
        }
    }
}

@Composable
private fun GHomeRailButton(
    icon: String,
    label: String,
    description: String,
    dot: Boolean,
    enabled: Boolean,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val capBackground = if (dark) GTheme.colors.ink.copy(alpha = NIGHT_CAP_ALPHA) else GTheme.colors.surface.copy(alpha = DAY_CAP_ALPHA)
    val capText = if (dark) GTheme.colors.surface else GTheme.colors.text
    Column(
        Modifier
            .width(RAIL_ITEM)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CAP_GAP),
    ) {
        GHomeRound(icon = icon, dot = dot)
        // 칸 폭(약 56dp)에는 "꾸기에게 묻기"가 한 줄로 들어가지 않는다. 띄어쓰기에서 두 줄로 나뉘도록 줄 수를 2로 둔다(S15P31E101-704)
        GText(
            label,
            Modifier
                .background(capBackground, RoundedCornerShape(CAP_RADIUS))
                .padding(horizontal = 3.dp, vertical = 1.dp),
            style = GTheme.typography.tabLabel.copy(fontWeight = FontWeight.ExtraBold),
            color = capText,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/** 시안의 `isNight`. 정원이 어두워지는 시각(21:20)부터 날이 밝기 전(6:00)까지다 */
internal fun isSceneDark(now: Instant): Boolean {
    val time = now.atZone(KOREA)
    val minute = time.hour * 60 + time.minute
    return minute >= NIGHT_START_MINUTE || minute < NIGHT_END_MINUTE
}

/** 지금 시각. 1분마다(`ACTION_TIME_TICK`)와 시계를 바꿀 때 다시 읽는다. 카드의 남은 시간과 밤 글자색이 따라 바뀐다 */
@Composable
private fun rememberHomeNow(clock: Clock): Instant {
    val context = LocalContext.current
    var now by remember(clock) { mutableStateOf(clock.instant()) }
    DisposableEffect(context, clock) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context?,
                    intent: Intent?,
                ) {
                    now = clock.instant()
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        now = clock.instant()
        onDispose { context.unregisterReceiver(receiver) }
    }
    return now
}

/** E2. 기록이 남아 있다는 안내를 먼저 보이고, 버튼은 아래에 둔다. 글자가 크면 스크롤된다 */
@Composable
private fun GHomeError(
    onRetry: () -> Unit,
    onHome: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight)
                .padding(GTheme.spacing.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.medium),
        ) {
            Spacer(Modifier.weight(1f))
            GCharacter(pose = "f-wow", contentDescription = "놀란 꾸기", modifier = Modifier.size(120.dp))
            GText("잠깐 문제가 생겼어요", style = GTheme.typography.title)
            GText("기록은 그대로 있어요. 잠시 뒤에 다시 시도해 주세요.", color = GTheme.colors.muted)
            Spacer(Modifier.weight(1f))
            GButton(HomeTexts.RETRY, onRetry, Modifier.fillMaxWidth())
            GButton("홈으로", onHome, Modifier.fillMaxWidth(), tone = GButtonTone.Outline)
            Spacer(Modifier.height(LocalGTabBarInset.current))
        }
    }
}

/**
 * [enabled]인 동안 뒤로 가기를 가로채 [onBack]을 부른다. activity-compose의 BackHandler와 같은 일을 한다.
 * home 모듈은 activity-compose를 의존하지 않으므로(의존성 잠금) 이미 컴파일 경로에 있는 androidx.activity를 직접 쓴다
 */
@Composable
private fun CollapseOnBack(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    val owner = LocalContext.current.backOwner() ?: return
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnBack by rememberUpdatedState(onBack)
    val callback =
        remember {
            object : OnBackPressedCallback(enabled) {
                override fun handleOnBackPressed() = currentOnBack()
            }
        }
    SideEffect { callback.isEnabled = enabled }
    DisposableEffect(owner, lifecycleOwner) {
        owner.onBackPressedDispatcher.addCallback(lifecycleOwner, callback)
        onDispose { callback.remove() }
    }
}

private tailrec fun Context.backOwner(): OnBackPressedDispatcherOwner? =
    when (this) {
        is OnBackPressedDispatcherOwner -> this
        is ContextWrapper -> baseContext.backOwner()
        else -> null
    }

private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

/** 카드가 새로 나타났을 때 저절로 펼쳐 두는 시간(시안 `arrive`의 4.5초) */
internal const val LAST_MEAL_AUTO_OPEN_MS = 4_500L

internal const val SCENE_TAG = "home-scene"
internal const val SCRIM_TAG = "home-card-scrim"
internal const val RAIL_TAG = "home-rail"

/*
 * 크기는 G 테마 안의 dp다. G 테마가 1.2배로 키우므로 시안 E05(폭 360)의 px ÷ 1.2로 적는다.
 * 예: 둥근 단추 38 → 실제 약 46dp, 레일 칸 46 → 약 56dp, 좌우 여백 12 → 약 14dp.
 */
private val SIDE = 12.dp
private val TOP_GAP = 5.dp
private val ROUND = 38.dp
private val ROUND_ICON = 18.dp
private val RAIL_ITEM = 46.dp

/** 레일 칸 가운데가 종 가운데와 맞도록 오른쪽 여백을 줄인다 */
private val RAIL_END = SIDE - (RAIL_ITEM - ROUND) / 2
private val RAIL_GAP = 7.dp
private val RAIL_TOP_GAP = 8.dp
private val RAIL_AWAY = 25.dp
private val CAP_GAP = 3.dp
private val CAP_RADIUS = 9.dp
private val CARD_TOP_GAP = 6.dp
private val CARD_RAIL_GAP = 7.dp
private val DOT = 6.dp
private val DOT_INSET = 8.dp
private val MY_BUTTON = 35.dp
private val MY_RING = 2.dp
private val MY_CHARACTER = 30.dp

private const val GLASS_ALPHA = .88f
private const val DAY_CAP_ALPHA = .8f
private const val NIGHT_CAP_ALPHA = .6f
private const val SHADOW_ALPHA = .45f
private const val DISABLED_ALPHA = .45f
private const val NIGHT_START_MINUTE = 21 * 60 + 20
private const val NIGHT_END_MINUTE = 6 * 60
