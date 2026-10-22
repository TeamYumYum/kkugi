package com.nyamnyam.feature.home.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.component.KkugiPageBanner
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.tabularNumbers
import com.nyamnyam.feature.home.data.model.HomeStreaks
import java.time.Instant
import com.nyamnyam.designsystem.R as DesignR

// 아래 크기는 화면 설계(screens/home.js)의 홈 값이다. 규격 토큰에 없는 구성 요소 크기만 이름을 붙여 둔다.

/** 홈 상단 줄(`.hm-top`) 높이. 앱바가 아니라 로고만 있는 줄이다 */
private val TOP_BAR_HEIGHT = 56.dp

/** 꾸기 그림(`nyam('wave', 92)`)의 표시 폭 */
private val CHARACTER_WIDTH = 92.dp

/** 꾸기 그림(`kkugi_character_front.png`, 152 × 209)의 가로세로 비율 */
private const val CHARACTER_ASPECT_RATIO = 152f / 209f

/** 스트릭 타일 아이콘 크기 */
private val STREAK_ICON_SIZE = 20.dp

/** 스트릭 타일 안쪽 여백 */
private val STREAK_TILE_PADDING = 12.dp

/** 스트릭 값 스켈레톤 크기 */
private val STREAK_VALUE_SKELETON_WIDTH = 56.dp
private val STREAK_VALUE_SKELETON_HEIGHT = 22.dp

/** 오프라인 촬영 버튼의 포커스 링. 공통 버튼의 SEED 포커스 링과 같은 굵기 2dp, 요소에서 2dp 간격이다(규격 18) */
private val FOCUS_RING_WIDTH = 2.dp
private val FOCUS_RING_GAP = 2.dp

/**
 * 홈 화면이 받는 콜백 묶음.
 *
 * @property onOpenDevMenu 앱바 로고 길게 누르기. null이면 길게 눌러도 반응하지 않는다(D10)
 */
data class HomeActions(
    val onRefresh: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onCapture: () -> Unit = {},
    val onOpenDevMenu: (() -> Unit)? = null,
)

/**
 * 상태와 콜백만 받는 무상태 홈 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param). 상태 수집은 [HomeRoute]가 맡는다.
 *
 * 화면 설계 `home`의 MVP1 뼈대다. 상단 줄(로고), 꾸기와 촬영 버튼, 식단 스트릭(일)·운동 스트릭(주) 타일, 오늘 칼로리 자리표시 순서다.
 * 남은 칼로리 문장과 오늘 칼로리 값(-208), 카메라 연결(-209), 새 뱃지·말풍선(MVP3), 오늘 먹은 것은 아직 없다.
 * 오프라인이면 맨 위에 배너를 두고 마지막 값을 그대로 보이며 촬영 버튼을 비활성 모양으로 그린다(REQ-HOME-06). 하단 탭 바는 앱 셸이 둔다.
 * 당겨서 새로고침을 쓰기 어려운 화면 낭독기 사용자를 위해 꾸기 영역 제목과 상단 안내에 "새로고침" 접근성 동작을 단다(리뷰 U4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = KkugiTheme.spacing
    Box(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        Column(modifier = Modifier.fillMaxSize()) {
            HomeTopBar(onOpenDevMenu = actions.onOpenDevMenu)
            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = actions.onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StatusNotice(uiState = uiState, onRefresh = actions.onRefresh)
                    KkugiHero(
                        captureUnavailable = uiState.isCaptureUnavailable,
                        onCapture = actions.onCapture,
                        onRefresh = actions.onRefresh,
                    )
                    StreakArea(uiState = uiState, onRetry = actions.onRetry)
                    KkugiDivider()
                    CaloriePlaceholder()
                    Spacer(modifier = Modifier.height(spacing.x4))
                }
            }
        }
        KkugiSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.globalGutter),
        )
    }
}

/**
 * 화면 낭독기의 "새로고침" 사용자 지정 동작. 당겨서 새로고침(`PullToRefreshBox`)은 이 동작을 노출하지 않으므로 따로 단다.
 * 사용자 지정 동작은 화면 낭독기가 초점을 두는 노드에서만 보이므로, 글자가 있거나 하위를 합치는 노드에 붙인다(리뷰 U4).
 */
private fun Modifier.refreshAction(onRefresh: () -> Unit): Modifier =
    semantics {
        customActions =
            listOf(
                CustomAccessibilityAction(HomeTexts.REFRESH_ACTION) {
                    onRefresh()
                    true
                },
            )
    }

/**
 * 홈 상단 줄(`.hm-top`). 왼쪽에 로고만 둔다. 알림 버튼은 갈 화면이 아직 없어 뺐다.
 * [onOpenDevMenu]가 있으면 로고를 길게 눌러 개발 메뉴를 연다. 화면 낭독기에서는 길게 누르기 동작으로 노출한다(D10).
 */
@Composable
private fun HomeTopBar(onOpenDevMenu: (() -> Unit)?) {
    val currentOnOpenDevMenu by rememberUpdatedState(onOpenDevMenu)
    val logoModifier =
        if (onOpenDevMenu != null) {
            Modifier
                .pointerInput(Unit) { detectTapGestures(onLongPress = { currentOnOpenDevMenu?.invoke() }) }
                .semantics {
                    onLongClick(label = HomeTexts.DEV_MENU) {
                        currentOnOpenDevMenu?.invoke()
                        true
                    }
                }
        } else {
            Modifier
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(TOP_BAR_HEIGHT)
                .padding(horizontal = KkugiTheme.spacing.globalGutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = HomeTexts.LOGO,
            modifier = logoModifier.semantics { heading() },
            style = KkugiTheme.typography.t7.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
            color = KkugiTheme.colors.fgNeutral,
        )
    }
}

/**
 * 본문 맨 위 안내. 오프라인이면 페이지 배너(마지막 값이 있으면 기준 시각, 없으면 연결 없음 안내)를,
 * 값이 있는데 다시 불러오다 오류가 나면 한 줄 안내를 둔다. 처음부터 오류면 스트릭 자리에서 다시 시도를 보인다.
 */
@Composable
private fun StatusNotice(
    uiState: HomeUiState,
    onRefresh: () -> Unit,
) {
    val spacing = KkugiTheme.spacing
    val noticeModifier = Modifier.padding(start = spacing.globalGutter, end = spacing.globalGutter, bottom = spacing.x2)
    when {
        // 배너는 스스로 하위를 합치므로 그 노드에 새로고침 동작이 더해진다
        uiState.isOffline ->
            KkugiPageBanner(
                title = HomeTexts.OFFLINE_TITLE,
                text = HomeTexts.offlineBanner(uiState.offlineSince),
                modifier = noticeModifier.refreshAction(onRefresh),
            )
        // 안내는 하위를 합치지 않으므로 합쳐서 글자와 새로고침 동작을 한 노드에 둔다
        uiState.hasError && uiState.streaks != null ->
            KkugiCallout(
                text = HomeTexts.REFRESH_FAILED,
                modifier = noticeModifier.semantics(mergeDescendants = true) {}.refreshAction(onRefresh),
            )
    }
}

/**
 * 꾸기 영역(`.hm-hero`). 연한 주황 카드 안에 제목과 꾸기, 촬영 버튼을 둔다. 오프라인이면 화면 설계 `home-offline`처럼 회색 카드다.
 * 남은 칼로리 문장은 오늘 칼로리 요약(-208)이 채운다.
 */
@Composable
private fun KkugiHero(
    captureUnavailable: Boolean,
    onCapture: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = KkugiTheme.colors
    val spacing = KkugiTheme.spacing
    val typography = KkugiTheme.typography
    Column(
        modifier =
            Modifier
                .padding(top = spacing.x1, start = spacing.globalGutter, end = spacing.globalGutter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(KkugiTheme.radius.r5))
                .background(if (captureUnavailable) colors.bgNeutralWeak else colors.bgBrandWeak)
                .padding(spacing.x5),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = HomeTexts.HERO_TITLE,
                    // 모든 상태에서 보이는 제목이므로 새로고침 동작을 여기에 둔다(리뷰 U4)
                    modifier = Modifier.semantics { heading() }.refreshAction(onRefresh),
                    style = typography.t8.copy(fontWeight = FontWeight.Bold),
                    color = colors.fgNeutral,
                )
                Text(
                    text = HomeTexts.HERO_SUBTITLE,
                    modifier = Modifier.padding(top = spacing.x1),
                    style = typography.t4,
                    color = colors.fgNeutralMuted,
                )
            }
            Image(
                painter = painterResource(DesignR.drawable.kkugi_character_front),
                // 꾸기 그림의 대체 텍스트(규격 7.5)
                contentDescription = HomeTexts.KKUGI_DESCRIPTION,
                modifier = Modifier.padding(start = spacing.x2).width(CHARACTER_WIDTH).aspectRatio(CHARACTER_ASPECT_RATIO),
            )
        }
        CaptureButton(
            unavailable = captureUnavailable,
            onClick = onCapture,
            modifier = Modifier.padding(top = spacing.x4).fillMaxWidth(),
        )
    }
}

/**
 * 촬영 버튼. 기록할 수 있으면 보통 버튼이다. 오프라인이면 비활성 모양으로 그리되 누름은 받아 이유를 알린다(D8).
 * 공통 버튼은 비활성일 때 누름과 포커스를 받지 않고, 비활성이어도 터치를 소비해 부모로 넘기지 않는다. 그래서 안쪽 공통 버튼은
 * 모양만 그리고, 그 위에 덮은 투명한 면 하나가 누름, 키보드 포커스, Enter 키를 받는다(규격 18, 리뷰 U2, S15P31E101-212).
 * 화면 낭독기에는 "식사 사진 찍기, 사용할 수 없음, 인터넷 연결 필요"로 읽히고 두 번 누르면 이유가 나온다.
 * 포커스 링은 공통 버튼의 포커스 링과 같은 굵기, 간격, 색으로 그린다.
 */
@Composable
private fun CaptureButton(
    unavailable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!unavailable) {
        KkugiButton(text = HomeTexts.CAPTURE, onClick = onClick, modifier = modifier, prefixIcon = KkugiIcons.cameraFill)
        return
    }
    val currentOnClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val ringColor = KkugiTheme.colors.strokeFocusRing
    val shape = RoundedCornerShape(KkugiTheme.radius.r3)
    Box(
        modifier =
            modifier
                .drawWithContent {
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
            text = HomeTexts.CAPTURE,
            onClick = {},
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            enabled = false,
            prefixIcon = KkugiIcons.cameraFill,
        )
        // 안쪽 버튼보다 나중에 그려 위에 놓인다. 터치는 위에 놓인 이 면만 받고 안쪽 버튼에는 닿지 않는다
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .semantics {
                        contentDescription = HomeTexts.CAPTURE
                        stateDescription = HomeTexts.CAPTURE_UNAVAILABLE_STATE
                    }.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = { currentOnClick() },
                    ),
        )
    }
}

/**
 * 식단 스트릭(일)과 운동 스트릭(주) 타일(REQ-HOME-02). 두 값은 단위가 달라 합치지 않는다.
 * 처음 불러오는 동안은 값 자리에 스켈레톤을, 처음 불러오기가 오류로 끝나면 안내와 다시 시도를 둔다.
 * 처음부터 오프라인이면 값이 없으므로 타일을 그리지 않고 배너만 보인다(D5).
 */
@Composable
private fun StreakArea(
    uiState: HomeUiState,
    onRetry: () -> Unit,
) {
    val streaks = uiState.streaks
    when {
        streaks != null -> StreakTiles(streaks = streaks)
        uiState.isLoading -> StreakTiles(streaks = null)
        uiState.hasError -> StreakLoadFailed(onRetry = onRetry)
        else -> Spacer(modifier = Modifier.height(KkugiTheme.spacing.x4))
    }
}

/** 타일 2개(`growthRow`). 위 16, 좌우 16, 아래 16, 간격 8. [streaks]가 null이면 값 자리에 스켈레톤을 둔다. */
@Composable
private fun StreakTiles(streaks: HomeStreaks?) {
    val spacing = KkugiTheme.spacing
    val loadingModifier =
        if (streaks == null) Modifier.semantics { contentDescription = HomeTexts.LOADING_DESCRIPTION } else Modifier
    Row(
        modifier = loadingModifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x4),
        horizontalArrangement = Arrangement.spacedBy(spacing.x2),
    ) {
        StreakTile(
            icon = KkugiIcons.flameFill,
            tint = KkugiTheme.colors.fgBrand,
            label = HomeTexts.DIET_STREAK_LABEL,
            value = streaks?.let { HomeTexts.dietStreakValue(it.dietDays) },
            modifier = Modifier.weight(1f),
        )
        StreakTile(
            icon = KkugiIcons.dumbbell,
            tint = KkugiTheme.colors.fgInformative,
            label = HomeTexts.WORKOUT_STREAK_LABEL,
            value = streaks?.let { HomeTexts.workoutStreakValue(it.workoutWeeks) },
            modifier = Modifier.weight(1f),
        )
    }
}

/** 스트릭 타일 하나. 화면 낭독기에는 "식단 스트릭 7일째"처럼 한 문장으로 읽힌다. [value]가 null이면 스켈레톤이다. */
@Composable
private fun StreakTile(
    @DrawableRes icon: Int,
    tint: Color,
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
) {
    val tileModifier =
        if (value != null) {
            modifier.clearAndSetSemantics { contentDescription = HomeTexts.streakDescription(label, value) }
        } else {
            modifier
        }
    KkugiCard(modifier = tileModifier, style = KkugiCardStyle.Weak, contentPadding = PaddingValues(STREAK_TILE_PADDING)) {
        Row(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2), verticalAlignment = Alignment.CenterVertically) {
            KkugiIcon(icon, contentDescription = null, size = STREAK_ICON_SIZE, tint = tint)
            Column {
                Text(text = label, style = KkugiTheme.typography.t2, color = KkugiTheme.colors.fgNeutralSubtle)
                if (value != null) {
                    Text(
                        text = value,
                        style =
                            KkugiTheme.typography.t5
                                .copy(fontWeight = FontWeight.Bold)
                                .tabularNumbers(),
                        color = KkugiTheme.colors.fgNeutral,
                    )
                } else {
                    KkugiSkeleton(
                        modifier =
                            Modifier
                                .padding(top = KkugiTheme.spacing.betweenText)
                                .width(STREAK_VALUE_SKELETON_WIDTH)
                                .height(STREAK_VALUE_SKELETON_HEIGHT),
                    )
                }
            }
        }
    }
}

/** 처음 불러오기가 오류(오프라인 아님)로 끝나 보여 줄 스트릭이 없을 때. 한 줄 안내와 다시 시도 버튼을 둔다(규격 6.4). */
@Composable
private fun StreakLoadFailed(onRetry: () -> Unit) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(spacing.globalGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = HomeTexts.LOAD_FAILED, color = KkugiTheme.colors.fgNeutralMuted, style = KkugiTheme.typography.t5)
        KkugiButton(
            text = HomeTexts.RETRY,
            onClick = onRetry,
            modifier = Modifier.padding(top = spacing.x3),
            size = KkugiButtonSize.Medium,
        )
    }
}

/**
 * 오늘 칼로리 자리표시(D7). 카드를 숨기지 않고 값 자리에 "—"를 둔다. 화면 낭독기에는 "오늘 칼로리 요약은 준비 중이에요"로 읽힌다.
 * 오늘 칼로리 요약(-208)이 이 자리를 실제 값으로 바꾼다.
 */
@Composable
private fun CaloriePlaceholder() {
    val spacing = KkugiTheme.spacing
    KkugiSectionHeader(title = HomeTexts.CALORIE_TITLE)
    Text(
        text = HomeTexts.CALORIE_PLACEHOLDER,
        modifier =
            Modifier
                .padding(horizontal = spacing.globalGutter)
                .heightIn(min = spacing.x10)
                .clearAndSetSemantics { contentDescription = HomeTexts.CALORIE_PLACEHOLDER_DESCRIPTION },
        style = KkugiTheme.typography.t7.copy(fontWeight = FontWeight.Bold),
        color = KkugiTheme.colors.fgNeutralSubtle,
    )
}

private val PreviewStreaks =
    HomeStreaks(started = true, dietDays = 7, workoutWeeks = 2, loadedAt = Instant.parse("2026-10-21T03:05:00Z"))

@Preview(name = "홈", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun HomeScreenPreview() {
    KkugiTheme { HomeScreen(uiState = HomeUiState(streaks = PreviewStreaks), actions = HomeActions()) }
}

@Preview(name = "온보딩 직후", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun HomeScreenJustStartedPreview() {
    KkugiTheme {
        HomeScreen(uiState = HomeUiState(streaks = PreviewStreaks.copy(dietDays = 0, workoutWeeks = 0)), actions = HomeActions())
    }
}

@Preview(name = "오프라인 · 마지막 값", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun HomeScreenOfflinePreview() {
    KkugiTheme { HomeScreen(uiState = HomeUiState(streaks = PreviewStreaks, isOffline = true), actions = HomeActions()) }
}

@Preview(name = "오프라인 · 값 없음", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun HomeScreenOfflineNoValuePreview() {
    KkugiTheme { HomeScreen(uiState = HomeUiState(isOffline = true), actions = HomeActions()) }
}

@Preview(name = "불러오는 중", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun HomeScreenLoadingPreview() {
    KkugiTheme { HomeScreen(uiState = HomeUiState(isLoading = true), actions = HomeActions()) }
}

@Preview(name = "오류", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun HomeScreenErrorPreview() {
    KkugiTheme { HomeScreen(uiState = HomeUiState(hasError = true), actions = HomeActions()) }
}
