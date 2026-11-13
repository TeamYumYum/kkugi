package com.nyamnyam.feature.home.ui.home

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.home.R
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeNotification
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/**
 * 시안 G의 홈(H1 접힘, H2 요약 펼침, E1 오프라인, E2 일반 오류). 값은 생산 [HomeViewModel]이 준다(S15P31E101-601).
 * 위는 걷는 장면 위에 상단 줄·남은 칼로리·말풍선을 겹치고, 아래는 끌어올리는 오늘 요약 시트다. 촬영은 탭바 가운데 버튼이 맡는다.
 * 시트 열림 상태는 화면을 다시 만들어도 남는다.
 *
 * @param onOpenWeeklyReport 시트의 "지난주 리포트" 카드. 최신 리포트의 주 시작일을 넘긴다
 * @param onOpenNotifications 상단 줄 종 아이콘. 알림함(H4)을 연다(S15P31E101-615)
 * @param onOpenMy 상단 줄 꾸기 그림 단추. 마이를 연다. 마이가 탭에서 빠지면서 생긴 입구다(S15P31E101-654)
 * @param clock 한국 시간 오늘과 지금 시. 말풍선 시간대와 뱃지 받은 날에 쓴다. 테스트가 고정한다
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GHomeScreen(
    uiState: HomeUiState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
    onOpenGrowth: () -> Unit = {},
    onLastMeal: (HomeLastMealFood) -> Unit = {},
    onOpenTargetCalorie: (() -> Unit)? = null,
    onOpenWeeklyReport: (LocalDate) -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenMy: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onNotificationClick: (HomeNotification) -> Unit = {},
    clock: Clock = Clock.systemUTC(),
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var errorDismissed by rememberSaveable { mutableStateOf(false) }
    var lastMealOpen by rememberSaveable { mutableStateOf(false) }
    var lastMealDismissed by rememberSaveable(uiState.lastMeal) { mutableStateOf(false) }
    val now = ZonedDateTime.now(clock.withZone(KOREA))
    val fullError =
        !uiState.isOffline &&
            !uiState.isLoading &&
            uiState.streaks == null &&
            uiState.calorie == null &&
            (uiState.hasError || uiState.calorieError) &&
            !errorDismissed
    val bubble = homeBubble(uiState, now.hour)
    // 펼친 시트는 화면 위에 덮인 층이라 뒤로 가기가 앱을 끝내기 전에 시트부터 접는다
    CollapseOnBack(enabled = expanded && !fullError) { expanded = false }
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        if (fullError) {
            GHomeError(onRetry = actions.onRetry, onHome = {
                expanded = false
                errorDismissed = true
                actions.onRetry()
            })
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                var peek by remember { mutableIntStateOf(0) }
                var expandedTop by remember { mutableIntStateOf(0) }
                val container = constraints.maxHeight
                val peekPx = if (peek > 0) peek else with(density) { SHEET_DEFAULT_PEEK.roundToPx() }
                val minTop = with(density) { SHEET_MIN_TOP.roundToPx() }
                val sheetTop = expandedTop.coerceAtLeast(minTop).coerceAtMost((container - peekPx).coerceAtLeast(0))
                val sheetHeight = container - sheetTop
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = actions.onRefresh,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(with(density) { (container - peekPx).coerceAtLeast(0).toDp() })
                            .semantics {
                                customActions =
                                    listOf(CustomAccessibilityAction(HomeTexts.REFRESH_ACTION) { actions.onRefresh().let { true } })
                            },
                ) {
                    CompositionLocalProvider(LocalHomeTargetCalorie provides onOpenTargetCalorie) {
                        GHomeTop(
                            state = uiState,
                            bubble = bubble,
                            onBubble = {
                                when (it) {
                                    is HomeBubble.Recommendation -> lastMealOpen = true
                                    is HomeBubble.Canned -> expanded = true
                                }
                            },
                            onOpenDietStreak = onOpenDietStreak,
                            onOpenNotifications = onOpenNotifications,
                            onOpenMy = onOpenMy,
                            onOpenDevMenu = actions.onOpenDevMenu,
                            onExpandedTop = { expandedTop = it },
                            covered = expanded,
                        )
                    }
                }
                GHomeSummarySheet(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    collapsedOffset = (sheetHeight - peekPx).coerceAtLeast(0).toFloat(),
                    onPeekHeight = { peek = it },
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(with(density) { sheetHeight.toDp() }),
                ) {
                    GHomeFeedCards(
                        state = uiState,
                        onOpenChat = onOpenChat,
                        onOpenWeeklyReport = onOpenWeeklyReport,
                        onLastMeal = onLastMeal,
                        onOpenNotifications = onOpenNotifications,
                        onNotificationClick = { item ->
                            if (item.type == HomeNotification.TYPE_LAST_MEAL) expanded = false
                            onNotificationClick(item)
                        },
                        lastMealDismissed = lastMealDismissed,
                        onDismissLastMeal = { lastMealDismissed = true },
                    )
                }
            }
        }
        KkugiSnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
    val recommendation = bubble as? HomeBubble.Recommendation
    // 추천이 사라지면 열림도 지운다. 남겨 두면 다음 추천이 생길 때 시트가 저절로 열린다(리뷰 F5)
    LaunchedEffect(recommendation == null) { if (recommendation == null) lastMealOpen = false }
    if (lastMealOpen && recommendation != null) {
        GSheet(onDismiss = { lastMealOpen = false }) {
            GHomeLastMeal(recommendation.lastMeal) { food ->
                lastMealOpen = false
                onLastMeal(food)
            }
        }
    }
}

/**
 * 장면 위에 겹친 상단 줄, 오프라인 배너, 남은 칼로리, 말풍선. 글자가 커져 길어지면 스크롤된다.
 * 꾸기가 서는 아래쪽 땅은 최소 [LANDSCAPE_MIN] 높이를 남겨 글자가 꾸기를 덮지 않게 한다.
 *
 * @param onExpandedTop 펼친 시트의 위쪽 끝(px, 이 영역 기준). 시안처럼 "오늘 남은 칼로리" 아래까지 올라온다
 * @param covered 요약 시트가 펼쳐져 남은 칼로리 아래를 덮는 중. 덮인 숫자·꾸기는 낭독에서 빼고 말풍선은 숨긴다(리뷰 F6)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GHomeTop(
    state: HomeUiState,
    bubble: HomeBubble?,
    onBubble: (HomeBubble) -> Unit,
    onOpenDietStreak: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenMy: () -> Unit,
    onOpenDevMenu: (() -> Unit)?,
    onExpandedTop: (Int) -> Unit,
    covered: Boolean = false,
) {
    val hidden = if (covered) Modifier.clearAndSetSemantics {} else Modifier
    var rootTop by remember { mutableIntStateOf(0) }
    val gap = with(LocalDensity.current) { GTheme.spacing.small.roundToPx() }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { rootTop = it.positionInRoot().y.roundToInt() }) {
        val minHeight = maxHeight
        Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = minHeight)) {
            HomeWalkingScene(
                walking = !state.isOffline,
                sleeping = state.isOffline,
                cheer = state.kkugiCheer,
                modifier = Modifier.matchParentSize().then(hidden),
            )
            Column(Modifier.fillMaxWidth().heightIn(min = minHeight).padding(horizontal = GTheme.spacing.gutter)) {
                Row(Modifier.fillMaxWidth().heightIn(min = GTheme.spacing.touchTarget), verticalAlignment = Alignment.CenterVertically) {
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
                            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                        ) {
                            GHomeStreakChip(
                                R.drawable.home_ic_fork_diagonal,
                                HomeTexts.chipDays(streaks.dietDays),
                                GTheme.colors.primaryInk,
                            )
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
                if (!state.isOffline && (state.hasError || state.calorieError)) GCallout(HomeTexts.PARTIAL_ERROR)
                val remaining = state.calorie?.remainingKcal
                GText(
                    if (remaining != null && remaining < 0) HomeTexts.OVER_TITLE else HomeTexts.REMAINING_TITLE,
                    Modifier
                        .padding(top = GTheme.spacing.tiny)
                        .onGloballyPositioned { onExpandedTop(it.positionInRoot().y.roundToInt() + it.size.height + gap - rootTop) },
                    style = GTheme.typography.label,
                )
                Column(hidden) {
                    GHomeRemaining(state)
                    if (state.isLoading) GText(HomeTexts.LOADING_SHORT, color = GTheme.colors.muted)
                }
                if (!covered) bubble?.let { GHomeBubble(it, onBubble, Modifier.align(Alignment.End).padding(top = GTheme.spacing.small)) }
                Spacer(Modifier.height(LANDSCAPE_MIN))
            }
        }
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
            .background(GTheme.colors.surface.copy(alpha = 0.86f), CircleShape)
            .padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KkugiIcon(icon = icon, contentDescription = null, size = 18.dp, tint = tint)
        GText(text, style = GTheme.typography.label, color = tint)
    }
}

/**
 * 상단 줄 꾸기 그림 단추(시안 2판 H1′a의 `avatar()`). 마이로 간다.
 * 마이가 하단 탭에서 빠지면서 생긴 입구다(S15P31E101-654).
 */
@Composable
private fun GHomeMy(onClick: () -> Unit) {
    Box(
        Modifier
            .size(MY_BUTTON)
            .clip(CircleShape)
            .background(GTheme.colors.primarySoft)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = HomeTexts.MY_BUTTON },
        contentAlignment = Alignment.Center,
    ) {
        GCharacter("f-idle", Modifier.size(MY_CHARACTER), contentDescription = null)
    }
}

/** 상단 줄 오른쪽 종 아이콘(시안 H1). 안 읽은 알림이 있으면 오른쪽 위에 분홍 점을 둔다(S15P31E101-615 D4) */
@Composable
private fun GHomeBell(
    hasUnread: Boolean,
    onClick: () -> Unit,
) {
    Box {
        GIconButton("bell", HomeTexts.notificationBell(hasUnread), onClick, tint = GTheme.colors.muted)
        if (hasUnread) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(GTheme.spacing.small)
                    .size(BELL_DOT)
                    .clip(CircleShape)
                    .background(GTheme.colors.pink),
            )
        }
    }
}

@Composable
private fun GHomeRemaining(state: HomeUiState) {
    val calorie = state.calorie
    val onOpen = LocalHomeTargetCalorie.current
    val openable = onOpen != null && calorie?.goalReady == true && calorie.targetKcal != null
    val click = if (openable) Modifier.clickable(role = Role.Button, onClickLabel = "목표 칼로리 근거 보기") { onOpen?.invoke() } else Modifier
    Row(
        Modifier.then(click).semantics(mergeDescendants = true) {
            if (openable) contentDescription = HomeTexts.calorieCardDescription(calorie, state.recalcPending)
        },
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
    ) {
        GFlame(Modifier.size(28.dp).padding(bottom = GTheme.spacing.small), GTheme.colors.primary)
        if (calorie != null && !calorie.goalReady) {
            GText(HomeTexts.GOAL_CALCULATING, style = GTheme.typography.title)
        } else {
            GText(HomeTexts.remainingValue(calorie?.remainingKcal), style = GTheme.typography.display)
            GText("kcal", Modifier.padding(bottom = GTheme.spacing.small), style = GTheme.typography.section)
        }
    }
}

private val LocalHomeTargetCalorie = staticCompositionLocalOf<(() -> Unit)?> { null }

/** 오른쪽 아래 꼬리가 꾸기를 가리키는 흰 말풍선(`.gbub`). 꺾쇠가 있어 누를 수 있다 */
@Composable
private fun GHomeBubble(
    bubble: HomeBubble,
    onClick: (HomeBubble) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
    val label =
        when (bubble) {
            is HomeBubble.Recommendation -> HomeTexts.OPEN_LAST_MEAL
            is HomeBubble.Canned -> HomeTexts.SUMMARY_EXPAND
        }
    Row(
        modifier
            .heightIn(min = GTheme.spacing.touchTarget)
            .shadow(6.dp, shape)
            .background(GTheme.colors.surface, shape)
            .clickable(onClickLabel = label, role = Role.Button) { onClick(bubble) }
            .semantics { contentDescription = "꾸기: ${bubble.text.replace("\n", " ")}" }
            .padding(horizontal = GTheme.spacing.gap, vertical = GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
    ) {
        GText(bubble.text, style = GTheme.typography.label)
        GIcon("chev", null, Modifier.size(13.dp), tint = GTheme.colors.muted)
    }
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

/** 꾸기와 중경이 서는 장면 아래쪽 최소 높이. 꾸기(140dp)와 땅·중경이 글자에 가리지 않는 높이다 */
private val LANDSCAPE_MIN = 220.dp

/** 종 아이콘의 안 읽음 점 지름(시안 H1의 7px) */
private val BELL_DOT = 7.dp

/** 상단 줄 마이 단추의 지름. 종 아이콘(규격 11의 터치 자리)과 눈높이를 맞춘다 */
private val MY_BUTTON = 32.dp

/** 마이 단추 안 꾸기 그림. 원 안에 여백이 남도록 지름보다 작게 둔다 */
private val MY_CHARACTER = 26.dp
