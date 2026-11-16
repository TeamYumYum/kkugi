package com.nyamnyam.feature.growth.ui.growthhome

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.LocalGTabBarInset
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.feature.growth.R
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import com.nyamnyam.feature.growth.ui.badges.GBadgeMedal
import com.nyamnyam.feature.growth.ui.badges.earnedCount
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.sin

private val BLOCK_STEP = 72.dp
private val BLOCK_WIDTH = 56.dp
private val BLOCK_FACE_HEIGHT = 46.dp
private val WAVE_AMPLITUDE = 20.dp
private const val WAVE_PHASE_PER_DAY = 0.85
private val PATH_SIDE_PADDING = 20.dp
private const val TODAY_VIEWPORT_FRACTION = 0.62f
private val KKUGI_FOOT_INSET = 14.dp
private const val WALK_MILLIS_PER_BLOCK = 1_700

private data class SelectionWalk(
    val from: Int,
    val to: Int,
)

private fun gBlockTop(
    date: LocalDate,
    base: Dp,
): Dp = base + WAVE_AMPLITUDE * sin(date.toEpochDay() * WAVE_PHASE_PER_DAY).toFloat()

/**
 * 블럭 길. 가로로 스크롤되고, 처음에는 오늘 블럭이 화면 가로의 [TODAY_VIEWPORT_FRACTION]쯤에 오도록 끝까지 밀려 있다.
 * 선택한 날짜의 위치를 유지해야 하므로 꾸기는 선택한 블럭 위에 선다. 운동 표시는 날짜가 확인된 기록만 쓴다.
 * 날짜를 누르면 식단과 운동을 함께 설명한다. 운동 날짜가 없는 서버 응답은 날짜별 운동을 표시하지 않는다.
 *
 * 뒤에서부터 하늘, 먼 산과 언덕, 길과 식물([GardenLand]), 블럭, 꾸기 순서로 쌓는다. 블럭 사이는 흙길이 잇는다.
 *
 * 과거 날짜도 선택할 수 있도록 [walkFrom]에서 [walkTo]까지 양방향으로 걷는다.
 * 기기 애니메이션 끔 설정이면 걷지 않고 바로 부른다(설계 결정 18). 걷는 도중 화면을 떠나도 부른다(R5).
 *
 * @param allowReturnToToday 자동 걷기 중에는 거짓이다. 꾸기가 오늘로 걸어오는 중이라 "오늘로"가 필요 없다
 * @param returnButtonBottom 장면 아래쪽을 덮는 시트의 높이. "오늘로"가 시트에 가리지 않게 이만큼 올린다
 * @param topInset 장면 위쪽에 겹쳐 놓은 제목의 높이. 하늘은 제목 뒤까지 깔고, 블럭과 꾸기는 이만큼 아래 영역에서 자리를 잡는다
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun GBlockPath(
    content: GrowthHomeContent,
    walkFrom: Int?,
    walkTo: Int,
    finishOnDispose: Boolean,
    onWalkFinished: (Int) -> Unit,
    height: Dp,
    onSelectBlock: (Int, PathBlock) -> Unit,
    allowReturnToToday: Boolean,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    returnButtonBottom: Dp = 0.dp,
    horizontalInsets: WindowInsets = WindowInsets(0),
) {
    var consumed by remember { mutableStateOf(WindowInsets(0)) }
    val playback = rememberKkugiPlayback()
    val walkStart = walkFrom?.takeIf { playback == KkugiPlayback.ANIMATED && it in content.path.indices }
    val finishWalk by rememberUpdatedState(onWalkFinished)
    LaunchedEffect(walkFrom, walkStart, walkTo) { if (walkFrom != null && walkStart == null) finishWalk(walkTo) }
    val description = GrowthHomeTexts.pathDescription(content)
    BoxWithConstraints(
        modifier =
            modifier
                .onConsumedWindowInsetsChanged { consumed = it }
                .fillMaxWidth()
                .height(height)
                // 산과 언덕은 길 영역 밖까지 그려 둔다. 아래 카드 위로 비어져 나오지 않게 자른다
                .clipToBounds()
                .testTag("growth-path-scene")
                .semantics { contentDescription = description },
    ) {
        // 꾸기 크기는 제목 아래 영역의 높이로 정한다. 제목과 상태 표시줄 뒤까지 늘어난 하늘 때문에 꾸기가 커지지 않게 한다
        val pathArea = height - topInset
        val kkugiWidth = kkugiWidth(pathArea)
        val kkugiHeight = kkugiHeight(kkugiWidth)
        val base = sceneWaveBase(height, topInset, PATH_BLOCK_FACE_HEIGHT, kkugiHeight - KKUGI_FOOT_INSET, WAVE_AMPLITUDE)
        val faceBase = base + PATH_BLOCK_FACE_HEIGHT / 2
        val path = content.path
        // 블럭이 적어 화면을 다 채우지 못해도 오늘 블럭이 같은 자리에 오도록 왼쪽 여백을 늘린다
        val sidePadding = horizontalInsets.exclude(consumed).asPaddingValues()
        val direction = LocalLayoutDirection.current
        val leftInset = sidePadding.calculateLeftPadding(direction)
        val rightInset = sidePadding.calculateRightPadding(direction)
        val safeWidth = (maxWidth - leftInset - rightInset).coerceAtLeast(0.dp)
        val todayCenter = safeWidth * TODAY_VIEWPORT_FRACTION
        val leftPadding = max(PATH_SIDE_PADDING, todayCenter - BLOCK_WIDTH / 2 - BLOCK_STEP * (path.size - 1))
        val rightPadding = max(safeWidth - todayCenter - BLOCK_WIDTH / 2, PATH_SIDE_PADDING)
        val trackWidth = leftPadding + BLOCK_STEP * (path.size - 1) + BLOCK_WIDTH + rightPadding
        val blockCenterX: (Int) -> Dp = { index -> leftPadding + BLOCK_STEP * index + BLOCK_WIDTH / 2 }
        // 처음부터 끝에 두어, 끝으로 미는 효과가 돌기 전 한 프레임 동안 "오늘로"가 깜박이지 않게 한다
        val scroll = rememberScrollState(initial = Int.MAX_VALUE)
        LaunchedEffect(path.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
        val spots =
            remember(path, leftPadding, base) {
                val today = path.last().date
                path.mapIndexed { index, block ->
                    GardenSpot(
                        block.date,
                        blockCenterX(index),
                        gBlockTop(block.date, base) + PATH_BLOCK_FACE_HEIGHT / 2,
                        gardenPlant(block),
                    )
                } +
                    (1..FUTURE_SLOTS).map { k ->
                        val date = today.plusDays(k.toLong())
                        GardenSpot(
                            date,
                            blockCenterX(path.lastIndex + k),
                            gBlockTop(date, base) + PATH_BLOCK_FACE_HEIGHT / 2,
                            future = true,
                        )
                    }
            }
        GardenSky(scroll, faceBase)
        GardenFar(scroll, faceBase, maxWidth)
        // Paint the land across the cutout; clip dates and blocks to the safe viewport.
        GardenLand(
            spots.map { it.copy(x = it.x + leftInset) },
            Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .requiredWidth(trackWidth + leftInset + rightInset)
                .fillMaxHeight()
                .graphicsLayer { translationX = -scroll.value.toFloat() },
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(horizontalInsets)
                    .clipToBounds()
                    .horizontalScroll(scroll)
                    .width(trackWidth)
                    .fillMaxHeight()
                    .testTag("growth-path-track"),
        ) {
            // 앞으로 올 날의 글자. 점선 자리처럼 누를 수 없고 읽히지 않는다
            spots.filter { it.future }.forEach { spot ->
                PathDateLabel(
                    spot.date,
                    today = false,
                    Modifier.offset(x = spot.x - 32.dp, y = spot.y + 26.dp).alpha(FUTURE_LABEL_ALPHA),
                )
            }
            path.forEachIndexed { index, block ->
                val top = gBlockTop(block.date, base)
                GrowthPathBlock(
                    block = block,
                    onClick = { onSelectBlock(index, block) },
                    modifier = Modifier.offset(x = leftPadding + BLOCK_STEP * index, y = top),
                    selected = index == walkTo,
                )
            }
            val kkugiX: (Int) -> Dp = { index -> leftPadding + BLOCK_STEP * index + (BLOCK_WIDTH - kkugiWidth) / 2 }
            val kkugiY: (Int) -> Dp = { index -> gBlockTop(path[index].date, base) + KKUGI_FOOT_INSET - kkugiHeight }
            // 그림자는 꾸기 발밑, 윗면 가운데보다 조금 아래에 둔다(시안 `.char-shadow`)
            val shadowX: (Dp) -> Dp = { x -> x + kkugiWidth / 2 - KKUGI_SHADOW_WIDTH / 2 }
            val shadowY: (Dp) -> Dp = { y -> y + kkugiHeight - KKUGI_FOOT_INSET + PATH_BLOCK_FACE_HEIGHT / 2 - 2.dp }
            if (walkStart == null) {
                KkugiShadow(Modifier.offset(x = shadowX(kkugiX(walkTo)), y = shadowY(kkugiY(walkTo))))
                AnimatedKkugi(
                    modifier =
                        Modifier
                            .testTag("growth-path-kkugi")
                            .offset(x = kkugiX(walkTo), y = kkugiY(walkTo))
                            .size(width = kkugiWidth, height = kkugiHeight),
                )
            } else {
                // 새 선택이 들어와도 현재 좌표에서 이어 걸어야 위치가 튀지 않는다.
                val position = remember(walkStart) { Animatable(walkStart.toFloat()) }
                var completed by remember(walkStart) { mutableStateOf(false) }
                LaunchedEffect(walkStart, walkTo) {
                    completed = false
                    val duration = (WALK_MILLIS_PER_BLOCK * abs(walkTo - position.value)).toInt()
                    position.animateTo(walkTo.toFloat(), animationSpec = tween(durationMillis = duration, easing = LinearEasing))
                    completed = true
                    finishWalk(walkTo)
                }
                DisposableEffect(finishOnDispose) {
                    onDispose { if (finishOnDispose && !completed) finishWalk(walkTo) }
                }
                val walking: () -> Pair<Dp, Dp> = {
                    val from = position.value.toInt().coerceIn(path.indices)
                    val to = (from + 1).coerceAtMost(path.lastIndex)
                    val fraction = position.value - from
                    lerp(kkugiX(from), kkugiX(to), fraction) to lerp(kkugiY(from), kkugiY(to), fraction)
                }
                KkugiShadow(
                    Modifier.offset {
                        val (x, y) = walking()
                        IntOffset(shadowX(x).roundToPx(), shadowY(y).roundToPx())
                    },
                )
                // 자리는 바깥 Box가 잡고, 방향은 안쪽 그림만 뒤집는다. 좌우 반전을 자리 잡기와 같은 요소에 걸면
                // 반전이 이동까지 뒤집어 꾸기가 길 밖으로 날아간다(S15P31E101-548)
                Box(
                    Modifier
                        .offset {
                            val (x, y) = walking()
                            IntOffset(x.roundToPx(), y.roundToPx())
                        }.testTag("growth-path-walking-kkugi")
                        .size(width = kkugiWidth, height = kkugiHeight),
                ) {
                    WalkingKkugi(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { scaleX = facingScaleX(walkStart, walkTo) },
                    )
                }
            }
        }
        val density = LocalDensity.current
        val todayCenterPx = with(density) { blockCenterX(path.lastIndex).toPx() }
        val viewportPx = with(density) { safeWidth.toPx() }
        // 오늘 블럭의 가운데가 화면 오른쪽 밖으로 나가면 오늘을 놓친 것으로 본다. 스크롤마다 다시 그리지 않도록 참·거짓만 지켜본다
        val todayOutOfView by remember(todayCenterPx, viewportPx) {
            derivedStateOf { scroll.maxValue != Int.MAX_VALUE && todayCenterPx - scroll.value > viewportPx }
        }
        // 버튼 밖에서 만든다. 버튼 안에서 만들면 스크롤 도중 오늘이 화면에 들어와 버튼이 사라질 때 스크롤도 함께 취소돼
        // 오늘 블럭이 화면 오른쪽 끝에 걸린 채 멈춘다
        val scope = rememberCoroutineScope()
        if (showReturnToToday(allowReturnToToday, todayOutOfView, walkTo, path.lastIndex)) {
            ReturnToTodayButton(
                onClick = {
                    scope.launch {
                        if (playback ==
                            KkugiPlayback.ANIMATED
                        ) {
                            scroll.animateScrollTo(scroll.maxValue)
                        } else {
                            scroll.scrollTo(scroll.maxValue)
                        }
                    }
                    // 오늘 블럭을 누른 것과 같은 흐름을 탄다. 설명 카드와 꾸기 걷기가 같은 규칙을 따른다
                    onSelectBlock(path.lastIndex, path.last())
                },
                modifier =
                    Modifier.align(Alignment.BottomEnd).windowInsetsPadding(horizontalInsets).padding(
                        end = 12.dp,
                        bottom =
                            returnButtonBottom + 15.dp,
                    ),
            )
        }
    }
}

/**
 * "오늘로"를 보일지. 길을 과거로 끌어 오늘이 화면 밖에 있거나, 꾸기가 오늘이 아닌 블럭으로 갔으면 보인다.
 * 자동 걷기 중에는 숨긴다. 그리는 코드와 떼어 두어 값으로 테스트한다.
 */
internal fun showReturnToToday(
    allowed: Boolean,
    todayOutOfView: Boolean,
    standingIndex: Int,
    todayIndex: Int,
): Boolean = allowed && (todayOutOfView || standingIndex != todayIndex)

/** "오늘로" 버튼 테두리. 정원 풀빛에 맞춘 연한 초록 회색이라 G 토큰에 없어 값으로 둔다(시안 `.return-today`) */
private val RETURN_TODAY_BORDER = Color(0xFFD9E4DF)

/** 앞으로 올 날의 글자 투명도. 아직 오지 않은 날이라 지난날보다 흐리게 쓴다 */
private const val FUTURE_LABEL_ALPHA = 0.65f

private val KKUGI_SHADOW_WIDTH = 42.dp
private val KKUGI_SHADOW_HEIGHT = 10.dp

/** 꾸기 발밑 그림자 색(시안 `#5B65533B`). 정원 그림 전용이라 G 토큰에 없어 값으로 둔다 */
private val KKUGI_SHADOW = Color(0x3B5B6553)

/** 꾸기 발밑의 납작한 그림자. 흐림 효과는 기기 버전에 따라 동작하지 않아, 가장자리를 투명하게 풀어 시안의 2px 흐림을 대신한다 */
@Composable
private fun KkugiShadow(modifier: Modifier = Modifier) {
    Spacer(
        modifier.size(KKUGI_SHADOW_WIDTH, KKUGI_SHADOW_HEIGHT).drawBehind {
            val radius = size.width / 2
            scale(scaleX = 1f, scaleY = size.height / size.width, pivot = center) {
                drawCircle(
                    Brush.radialGradient(
                        0f to KKUGI_SHADOW,
                        0.7f to KKUGI_SHADOW,
                        1f to KKUGI_SHADOW.copy(alpha = 0f),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        },
    )
}

/** 길 오른쪽 아래의 흰 알약 버튼. 보이는 크기와 관계없이 누르는 영역은 48dp 이상이다 */
@Composable
private fun ReturnToTodayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .testTag("growth-return-today")
            .defaultMinSize(minWidth = 68.dp, minHeight = GTheme.spacing.touchTarget)
            .clip(CircleShape)
            .background(GTheme.colors.surface.copy(alpha = 0xE8 / 255f))
            .border(1.dp, RETURN_TODAY_BORDER, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = GrowthHomeTexts.RETURN_TO_TODAY_DESCRIPTION }
            .padding(horizontal = GTheme.spacing.small),
        contentAlignment = Alignment.Center,
    ) {
        // 화살표까지 읽히지 않도록 글자는 숨기고 버튼 이름만 읽는다
        GText(
            GrowthHomeTexts.RETURN_TO_TODAY,
            Modifier.clearAndSetSemantics { },
            style = GTheme.typography.body.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        )
    }
}

/**
 * 기존 길의 날짜·판정·운동 표시와 입장 동작을 보존한다.
 *
 * 성장 탭은 창 맨 위(상태 표시줄 뒤)부터 그린다. 하늘 장면은 상태 표시줄 뒤까지 깔고, 글자와 조작 요소만 그 높이만큼 내린다.
 * 다른 경로에 쌓여 열려 바깥이 위쪽 여백을 이미 썼으면 남은 높이가 0이라 두 번 내려가지 않는다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GGrowthHomeScreen(
    uiState: GrowthHomeUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenStreak: () -> Unit = {},
    onWalkFinished: () -> Unit = {},
    onCelebrationDismissed: () -> Unit = {},
    onNewsDismissed: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
    // 탭 루트로 열리면 null이다. 그때는 앱바에 뒤로가기를 두지 않는다(S15P31E101-654)
    onBack: (() -> Unit)? = null,
    topCard: @Composable (Modifier) -> Unit = {},
    horizontalInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
    bottomInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
) {
    var consumed by remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
    val density = LocalDensity.current
    val statusBarTop =
        with(density) {
            WindowInsets.safeDrawing
                .only(WindowInsetsSides.Top)
                .exclude(consumed)
                .getTop(density)
                .toDp()
        }
    GGrowthHomeBody(
        uiState = uiState,
        onRefresh = onRefresh,
        statusBarTop = statusBarTop,
        horizontalInsets = horizontalInsets,
        bottomInsets = bottomInsets.exclude(consumed),
        modifier = modifier.onConsumedWindowInsetsChanged { consumed = it },
        onOpenStreak = onOpenStreak,
        onWalkFinished = onWalkFinished,
        onCelebrationDismissed = onCelebrationDismissed,
        onNewsDismissed = onNewsDismissed,
        onOpenBadges = onOpenBadges,
        onBack = onBack,
        topCard = topCard,
    )
}

/**
 * 성장 탭 본문. 상태 표시줄 높이를 값으로 받는다. 테스트 환경은 창 여백이 0이라, 테스트가 여기에 높이를 넣어 겹침을 확인한다.
 *
 * @param statusBarTop 아직 쓰이지 않은 위쪽 시스템 여백. 장면은 이 뒤까지 깔고 글자와 버튼은 이만큼 내린다
 */
@Composable
internal fun GGrowthHomeBody(
    uiState: GrowthHomeUiState,
    onRefresh: () -> Unit,
    statusBarTop: Dp,
    modifier: Modifier = Modifier,
    onOpenStreak: () -> Unit = {},
    onWalkFinished: () -> Unit = {},
    onCelebrationDismissed: () -> Unit = {},
    onNewsDismissed: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    topCard: @Composable (Modifier) -> Unit = {},
    horizontalInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
    bottomInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
) {
    var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
    val bodyScroll = rememberScrollState()
    val content = uiState.content
    val pathEnd = content?.path?.lastOrNull()?.date
    var standingIndex by remember(pathEnd) { mutableStateOf(content?.path?.lastIndex ?: 0) }
    var selectionWalk by remember(pathEnd) { mutableStateOf<SelectionWalk?>(null) }
    var replayAfterWalk by remember(pathEnd) { mutableStateOf(false) }
    var replayCelebration by remember(pathEnd) { mutableStateOf(false) }
    val automaticWalk = uiState.walkFrom != null
    val showAutomaticCelebration = content != null && uiState.celebrating && !automaticWalk && selectionWalk == null
    val showCelebration = content != null && (showAutomaticCelebration || replayCelebration)
    LaunchedEffect(uiState.walkFrom) {
        if (automaticWalk) {
            selectionWalk = null
            replayAfterWalk = false
            replayCelebration = false
        }
    }
    Box(modifier.fillMaxSize().testTag("growth-home-content")) {
        Column(
            Modifier
                .fillMaxSize()
                .background(GTheme.colors.background)
                .then(if (showCelebration) Modifier.clearAndSetSemantics { } else Modifier),
        ) {
            if (onBack != null) {
                // 쌓여 열린 화면은 가운데 앱바를 그대로 둔다. 이 앱바 제목에는 heading 표식을 두지 않는다. GAppBar의 Row에 걸면
                // 뒤로가기 버튼까지 한 노드로 합쳐져 화면 읽기 도구가 뒤로가기를 따로 누를 수 없다. 제목만 표시하려면 :designsystem을 고쳐야 한다
                Box(Modifier.windowInsetsPadding(horizontalInsets).padding(top = statusBarTop)) { GAppBar("성장 길", onBack = onBack) }
            }
            // 탭 루트에서는 상태 표시줄과 제목을 하늘 장면 위에 얹는다. 장면은 그 뒤까지 깔리고, 블럭은 제목 아래 영역에서 자리를 잡는다
            val headerInset = if (onBack == null) statusBarTop + TAB_HEADER_TOP + TAB_HEADER_HEIGHT else 0.dp
            val density = LocalDensity.current
            val tabBarInset = maxOf(LocalGTabBarInset.current, bottomInsets.asPaddingValues().calculateBottomPadding())
            var sheetHeight by remember { mutableStateOf<Dp?>(null) }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                // 시트가 장면을 [SHEET_OVERLAP]만큼 덮고, 시트 아래에는 탭 바 자리를 남긴다. 그 나머지를 장면이 쓴다
                val pathHeight =
                    blockPathHeight(
                        viewport = maxHeight,
                        others = sheetHeight?.let { it - SHEET_OVERLAP + tabBarInset },
                        minimum = MIN_PATH_HEIGHT + headerInset,
                    )
                Column(Modifier.fillMaxSize().verticalScroll(bodyScroll)) {
                    if (content == null) {
                        if (onBack == null) {
                            GrowthTabHeader(Modifier.windowInsetsPadding(horizontalInsets).padding(top = statusBarTop))
                        }
                        // 불러오는 동안에는 장면과 시트가 없으므로 위쪽 카드는 제목 아래에 그대로 둔다
                        Column(Modifier.fillMaxWidth().windowInsetsPadding(horizontalInsets)) {
                            topCard(
                                Modifier.padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = GTheme.spacing.gap),
                            )
                            if (uiState.hasError) {
                                // 옛 화면의 느낌표 원을 되살린다. G 아이콘 세트에 느낌표가 없어 글리프로 그린다(리뷰 F1)
                                Box(
                                    Modifier
                                        .padding(GTheme.spacing.gutter)
                                        .size(GTheme.spacing.xlarge)
                                        .background(GTheme.colors.neutral, CircleShape)
                                        .semantics { contentDescription = "오류" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    GText("!", style = GTheme.typography.section, color = GTheme.colors.danger)
                                }
                                GText("성장 기록을 불러오지 못했어요")
                                GButton("다시 시도", onRefresh, Modifier.padding(GTheme.spacing.gutter), enabled = !uiState.isLoading)
                            } else {
                                GGrowthHomeLoading()
                            }
                        }
                    } else {
                        val walkTo =
                            if (automaticWalk) {
                                content.path.lastIndex
                            } else {
                                (selectionWalk?.to ?: standingIndex).coerceIn(content.path.indices)
                            }
                        Box {
                            GBlockPath(
                                content = content,
                                walkFrom = if (automaticWalk) uiState.walkFrom else selectionWalk?.from,
                                walkTo = walkTo,
                                finishOnDispose = automaticWalk,
                                onWalkFinished = { destination ->
                                    standingIndex = destination
                                    if (automaticWalk) {
                                        onWalkFinished()
                                    } else {
                                        selectionWalk = null
                                        replayCelebration = replayAfterWalk
                                        replayAfterWalk = false
                                    }
                                },
                                height = pathHeight,
                                horizontalInsets = horizontalInsets,
                                allowReturnToToday = !automaticWalk,
                                topInset = headerInset,
                                // 시트가 덮는 아래쪽을 비켜 "오늘로"를 놓는다
                                returnButtonBottom = SHEET_OVERLAP,
                                onSelectBlock = { index, block ->
                                    selectedDate = block.date.toString()
                                    if (!automaticWalk) {
                                        // 블럭을 값으로 찾지 않는다. indexOf가 못 찾으면 -1이 되고 coerceIn이 그걸 0으로 바꿔
                                        // 꾸기가 엉뚱한 칸으로 간다. 그린 자리의 번호를 그대로 받는다
                                        selectionWalk = SelectionWalk(from = standingIndex, to = index)
                                        replayAfterWalk =
                                            block.workout == WorkoutBlockMark.WEEKLY_GOAL &&
                                            block.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) ==
                                            pathEnd?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                    }
                                },
                            )
                            if (onBack == null) {
                                GrowthTabHeader(Modifier.windowInsetsPadding(horizontalInsets).padding(top = statusBarTop))
                            }
                        }
                        Column(
                            Modifier
                                .overlapAbove(SHEET_OVERLAP)
                                .onSizeChanged { sheetHeight = with(density) { it.height.toDp() } }
                                .fillMaxWidth()
                                .background(GTheme.colors.background, RoundedCornerShape(topStart = SHEET_RADIUS, topEnd = SHEET_RADIUS))
                                .windowInsetsPadding(horizontalInsets)
                                .padding(horizontal = GTheme.spacing.gutter)
                                .padding(top = SHEET_TOP - STREAK_ROW_SLACK, bottom = GTheme.spacing.gutter),
                        ) {
                            // 다른 기능이 성장 탭에 꽂는 카드 자리(S15P31E101-461 D2). 무엇을 꽂을지는 :app이 정하고 growth는 내용을 모른다.
                            // 장면 위에는 둘 수 없어 시트 맨 위에 둔다. 감싸는 레이아웃 없이 부르므로 카드가 없으면 간격도 생기지 않는다(리뷰 W2)
                            topCard(Modifier.padding(top = STREAK_ROW_SLACK, bottom = GTheme.spacing.gap - STREAK_ROW_SLACK))
                            if (uiState.hasError) {
                                GCallout(
                                    "최신 기록을 불러오지 못해 이전 값을 보여 드려요. 아래 다시 시도로 확인해 주세요.",
                                    Modifier.padding(top = STREAK_ROW_SLACK, bottom = GTheme.spacing.gap - STREAK_ROW_SLACK),
                                )
                            }
                            GStreakRow(content, onOpenStreak)
                            val day = content.path.firstOrNull { it.date.toString() == selectedDate } ?: content.path.last()
                            GDayCard(day, Modifier.padding(top = STREAK_ROW_BOTTOM - STREAK_ROW_SLACK))
                            uiState.news?.let { news ->
                                Column(
                                    Modifier.padding(top = SECTION_TOP),
                                    verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                                ) {
                                    GNewsSection(news, onOpen = {
                                        onNewsDismissed()
                                        onOpenStreak()
                                    })
                                }
                            }
                            if (content.badges.isNotEmpty()) {
                                GHomeBadgeSection(content.badges, onOpenBadges)
                            }
                            // 새로고침 단추는 두지 않는다. 불러오기에 실패했을 때만 다시 시도를 보인다(S15P31E101-680)
                            if (uiState.hasError) {
                                GButton("다시 시도", onRefresh, Modifier.padding(top = SECTION_TOP), enabled = !uiState.isLoading)
                            }
                        }
                    }
                    Spacer(Modifier.height(tabBarInset))
                }
            }
        }
        // 본문은 상태 표시줄 뒤에서 시작해 스크롤된다. 맨 위에서는 하늘이 보이게 두고, 내리면 상태 표시줄 자리를 배경색으로 덮어
        // 글자가 시계·배터리 아이콘 밑으로 지나가지 않게 한다(리뷰 F1)
        if (statusBarTop > 0.dp) {
            val fadePx = with(LocalDensity.current) { statusBarTop.toPx() }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(statusBarTop)
                    .testTag("growth-status-bar-scrim")
                    .graphicsLayer { alpha = statusBarScrimAlpha(bodyScroll.value, fadePx) }
                    .background(GTheme.colors.background),
            )
        }
        if (showCelebration) {
            // 다시 보기를 닫아도 자동 축하의 소비 기록에는 영향을 주지 않는다.
            val automatic = showAutomaticCelebration && !replayCelebration
            key(automatic) {
                GWeeklyCelebration(
                    weeks = checkNotNull(content).workoutStreakWeeks,
                    horizontalInsets = horizontalInsets,
                    bottomInsets = bottomInsets,
                    onDismiss =
                        if (automatic) {
                            onCelebrationDismissed
                        } else {
                            { replayCelebration = false }
                        },
                )
            }
        }
    }
}

/**
 * 상태 표시줄 덮개의 불투명도. 맨 위에서는 0이라 하늘이 보이고, [fadePx]만큼 내리면 1이 된다.
 * 그리는 코드와 떼어 두어 값으로 테스트한다.
 */
internal fun statusBarScrimAlpha(
    scrolledPx: Int,
    fadePx: Float,
): Float = if (fadePx <= 0f) 0f else (scrolledPx / fadePx).coerceIn(0f, 1f)

/** 시트가 장면을 덮는 높이와 시트 윗모서리, 시트 위 여백(시안 `.below`) */
private val SHEET_OVERLAP = 18.dp
private val SHEET_RADIUS = 24.dp
private val SHEET_TOP = 18.dp

/** 스트릭 칩 높이와 그 줄 아래 여백(시안 `.chip`, `.streak`) */
private val STREAK_CHIP_HEIGHT = 29.dp
private val STREAK_ROW_BOTTOM = 15.dp

/**
 * "스트릭 달력" 링크의 누르는 영역(48dp)이 칩(29dp)보다 높아 줄이 위아래로 늘어나는 양.
 * 그만큼 시트 위 여백과 줄 아래 여백을 줄여, 칩은 시안과 같은 자리에 둔다.
 */
private val STREAK_ROW_SLACK = (48.dp - STREAK_CHIP_HEIGHT) / 2

/** 시트 안 구역 사이 위 여백(시안 `.badge-heading` margin-top) */
private val SECTION_TOP = 18.dp

/** "전체 보기" 누르는 영역(48dp)이 제목 글자 줄(약 23dp)보다 높아 위로 늘어나는 양 */
private val BADGE_HEADING_SLACK = 12.dp

/** 배지 제목 글자 아래 여백(시안 `.badge-heading` margin-bottom) */
private val BADGE_HEADING_BOTTOM = 6.dp

private val BADGE_MEDAL = 64.dp

// 시트 안 글자 색(시안 garden-blocks.html). G 토큰과 가깝지만 같지 않아 시안 값을 그대로 둔다.
// 스트릭 칩은 홈과 같이 식단=파랑(primary 계열), 운동=분홍(pink 계열) 토큰을 쓴다(S15P31E101-704)
private val DAY_CARD_DATE = Color(0xFF74838E)
private val DAY_CARD_TERM = Color(0xFF8A97A0)
private val DAY_CARD_DETAIL = Color(0xFF4F5D67)
private val BADGE_NAME = Color(0xFF5A6872)

/**
 * 식단·운동 스트릭 칩과 스트릭 달력 링크. 칩은 값만 보여 주고, 달력은 링크로 연다.
 * 링크는 작은 글자지만 누르는 영역을 48dp로 둔다.
 */
@Composable
private fun GStreakRow(
    content: GrowthHomeContent,
    onOpenStreak: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StreakChip(
            GrowthHomeTexts.dietStreakChip(content.dietStreakDays),
            textColor = GTheme.colors.primaryInk,
            background = GTheme.colors.primarySoft,
            modifier = Modifier.testTag("growth-streak-diet"),
        ) {
            // 성장 길 포크는 대각선으로 누운 그림이라 45도 세워 칩에 맞춘다
            KkugiIcon(
                R.drawable.growth_ic_fork_diagonal,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { rotationZ = 45f },
                size = STREAK_CHIP_ICON,
                tint = GTheme.colors.primaryInk,
            )
        }
        StreakChip(
            GrowthHomeTexts.workoutStreakChip(content.workoutStreakWeeks),
            textColor = GTheme.colors.pink,
            background = GTheme.colors.pinkSoft,
            modifier = Modifier.testTag("growth-streak-workout"),
        ) {
            GIcon("dumb", null, tint = GTheme.colors.pink, size = STREAK_CHIP_ICON)
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .defaultMinSize(minHeight = GTheme.spacing.touchTarget)
                .testTag("growth-streak-link")
                .clickable(role = Role.Button, onClick = onOpenStreak),
            contentAlignment = Alignment.Center,
        ) {
            GText(GrowthHomeTexts.STREAK_CALENDAR_LINK, style = sectionLinkStyle(), color = GTheme.colors.primaryInk)
        }
    }
}

private val STREAK_CHIP_ICON = 14.dp

/** 시트 안 "스트릭 달력 ›"와 "전체 보기 ›" 링크가 함께 쓰는 글자 형식. 색도 primaryInk로 같다(S15P31E101-704) */
@Composable
private fun sectionLinkStyle() = GTheme.typography.body.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun StreakChip(
    text: String,
    textColor: Color,
    background: Color,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    // 아이콘과 글자를 한 칩으로 묶어 읽는다
    Row(
        modifier
            .semantics(mergeDescendants = true) { }
            .height(STREAK_CHIP_HEIGHT)
            .background(background, RoundedCornerShape(15.dp))
            .padding(horizontal = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        GText(text, style = GTheme.typography.body.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = textColor, maxLines = 1)
    }
}

/**
 * 고른 날의 요약 카드. 처음에는 오늘을, 블럭을 누르면 그날을 보여 준다(시안 `.daily`).
 * 카드 전체를 한 번에 읽고, 다른 날을 고르면 바뀐 내용을 화면 읽기 도구가 알린다.
 */
@Composable
private fun GDayCard(
    block: PathBlock,
    modifier: Modifier = Modifier,
) {
    val body = GTheme.typography.body
    Column(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 112.dp)
            .background(GTheme.colors.surface, RoundedCornerShape(17.dp))
            .padding(horizontal = 15.dp, vertical = 13.dp)
            .testTag("growth-day-card")
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        GText(
            GrowthHomeTexts.dayCardDate(block),
            Modifier.padding(bottom = 4.dp),
            style = body.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = DAY_CARD_DATE,
        )
        GText(
            GrowthHomeTexts.dayCardTitle(block),
            Modifier.padding(bottom = 8.dp),
            style = body.copy(fontSize = 15.sp, lineHeight = 22.5.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.35).sp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            DayCardRow(GrowthHomeTexts.DAY_CARD_DIET, GrowthHomeTexts.dayCardDiet(block.kind))
            DayCardRow(GrowthHomeTexts.DAY_CARD_WORKOUT, GrowthHomeTexts.dayCardWorkout(block.workout))
        }
    }
}

@Composable
private fun DayCardRow(
    term: String,
    detail: String,
) {
    val style = GTheme.typography.body.copy(fontSize = 11.sp, lineHeight = 17.6.sp)
    Row {
        GText(term, Modifier.width(34.dp), style = style.copy(fontWeight = FontWeight.SemiBold), color = DAY_CARD_TERM)
        GText(detail, style = style, color = DAY_CARD_DETAIL)
    }
}

/** 장면 위로 [overlap]만큼 끌어올려 겹친다. 끌어올린 만큼 차지하는 높이도 줄여 아래가 비지 않게 한다 */
private fun Modifier.overlapAbove(overlap: Dp): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val shift = overlap.roundToPx()
        layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) { placeable.place(0, -shift) }
    }

/** 탭 루트 제목 줄의 높이와 위 여백. 식사 탭 `Header`(32dp 행, 위 `MEAL_BODY_TOP` 12dp)와 같게 둔다 */
private val TAB_HEADER_HEIGHT = 32.dp
private val TAB_HEADER_TOP = 12.dp

/**
 * 탭 루트로 열렸을 때의 제목. 식사·운동 탭처럼 왼쪽에 큰 제목을 둔다.
 * 뒤로가기가 없어 제목만 있는 줄이므로 heading을 걸어도 다른 버튼과 합쳐지지 않는다.
 */
@Composable
private fun GrowthTabHeader(modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = TAB_HEADER_TOP)
            .height(TAB_HEADER_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            "성장 길",
            Modifier.semantics { heading() },
            style = GTheme.typography.body.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
    }
}

/** 스크롤 위치와 관계없이 축하가 본문 전체를 덮어야 하므로 스크롤 밖에 둔다. */
@Composable
private fun GWeeklyCelebration(
    weeks: Int,
    horizontalInsets: WindowInsets,
    bottomInsets: WindowInsets,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    DisposableEffect(Unit) { onDispose(onDismiss) }
    Box(
        Modifier
            .fillMaxSize()
            .testTag("growth-celebration-overlay")
            .background(GTheme.colors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "축하 닫기",
                role = Role.Button,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .windowInsetsPadding(horizontalInsets)
                .windowInsetsPadding(bottomInsets)
                .padding(GTheme.spacing.gutter)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            CheeringKkugi(Modifier.size(220.dp).testTag("growth-celebration-kkugi"))
            // 본문의 숫자가 축하 문장과 겹쳐 읽히지 않도록 글자 뒤에도 덮개를 둔다.
            Column(
                Modifier.background(GTheme.colors.scrim, RoundedCornerShape(GTheme.radius.card)).padding(GTheme.spacing.gap),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            ) {
                GText(
                    GrowthHomeTexts.CELEBRATION_TITLE,
                    Modifier.semantics { heading() },
                    style = GTheme.typography.title,
                    color = GTheme.colors.surface,
                    textAlign = TextAlign.Center,
                )
                GText(
                    GrowthHomeTexts.celebrationSubtitle(weeks),
                    color = GTheme.colors.surface,
                    textAlign = TextAlign.Center,
                )
            }
            GButton("좋아요", onDismiss)
        }
    }
}

/** 새 소식의 제목과 소멸 안내를 보여 준다. 열면 통합 스트릭 상세로 이동한다. */
@Composable
private fun GNewsSection(
    news: GrowthNews,
    onOpen: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GText(GrowthHomeTexts.NEWS_SECTION_TITLE, Modifier.weight(1f).semantics { heading() }, style = GTheme.typography.section)
        GText(GrowthHomeTexts.NEWS_SECTION_HINT, style = GTheme.typography.caption, color = GTheme.colors.muted)
    }
    GCard(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = GrowthHomeTexts.newsDescription(news)
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            val broken = news is GrowthNews.DietStreakBroken
            Box(
                Modifier.size(38.dp).background(
                    if (news.isWorkout) {
                        GTheme.colors.pinkSoft
                    } else if (broken) {
                        GTheme.colors.neutral
                    } else {
                        GTheme.colors.trophySoft
                    },
                    RoundedCornerShape(GTheme.radius.field),
                ),
                contentAlignment = Alignment.Center,
            ) {
                // 두 소식의 아이콘을 같은 G 체계와 같은 크기로 둔다. 끊김은 식단 카드와 색이 겹치지 않게 success를 쓴다(리뷰 F4·F5)
                if (news.isWorkout) {
                    GIcon("dumb", null, Modifier.testTag("growth-news-workout"), tint = GTheme.colors.pink)
                } else if (broken) {
                    GIcon("flame", null, Modifier.testTag("growth-news-leaf"), tint = GTheme.colors.success)
                } else {
                    GIcon("trophy", null, Modifier.testTag("growth-news-trophy"), tint = GTheme.colors.trophyInk)
                }
            }
            Column(Modifier.weight(1f)) {
                GText(GrowthHomeTexts.newsTitle(news), style = GTheme.typography.label)
                GText(GrowthHomeTexts.newsBody(news), color = GTheme.colors.muted)
            }
            Box(Modifier.size(7.dp).background(GTheme.colors.primary, CircleShape))
            GIcon("chev", null, Modifier.size(16.dp), tint = GTheme.colors.muted)
        }
    }
}

/** 한 줄에 놓는 배지 수. 배지 모음과 같게 둔다 */
private const val BADGES_PER_ROW = 4

/**
 * 받은 배지만 메달과 이름으로 보여 준다. 못 받은 배지까지 모두 보려면 "전체 보기"로 배지 모음에 간다(S15P31E101-675).
 * 칸은 받은 배지 수만큼 같은 너비로 나눈다. 셋이면 셋이 고르게 퍼진다(시안 `.badges`).
 * 메달과 링크는 모두 배지 모음으로 이동한다.
 */
@Composable
private fun GHomeBadgeSection(
    badges: List<BadgeItem>,
    onOpenBadges: () -> Unit,
) {
    Column(Modifier.testTag("growth-badge-section")) {
        // 링크의 누르는 영역(48dp)이 제목 줄을 키우므로, 그만큼 위 여백을 줄여 글자 자리는 시안과 같게 둔다
        Row(
            Modifier.fillMaxWidth().padding(top = SECTION_TOP - BADGE_HEADING_SLACK, start = 3.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GText(
                BadgeTexts.homeSectionTitle(earnedCount(badges)),
                Modifier.weight(1f).semantics { heading() },
                style = GTheme.typography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            )
            Row(
                Modifier
                    .defaultMinSize(minHeight = GTheme.spacing.touchTarget)
                    .clickable(onClick = onOpenBadges, role = Role.Button),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val link = sectionLinkStyle()
                GText(BadgeTexts.SECTION_LINK, style = link, color = GTheme.colors.primaryInk)
                GText(" ›", Modifier.clearAndSetSemantics { }, style = link, color = GTheme.colors.primaryInk)
            }
        }
        val earned = badges.filter { it.earned }
        // 제목 줄이 링크 때문에 늘어난 만큼 다음 줄을 끌어올려, 제목 글자와 메달 사이를 시안의 6으로 맞춘다
        val belowHeading = Modifier.overlapAbove(BADGE_HEADING_SLACK - BADGE_HEADING_BOTTOM)
        if (earned.isEmpty()) {
            GText(BadgeTexts.HOME_NONE_EARNED, belowHeading, style = GTheme.typography.caption, color = GTheme.colors.muted)
        }
        earned.chunked(BADGES_PER_ROW).forEachIndexed { index, row ->
            Row(
                (if (index == 0) belowHeading else Modifier.padding(top = GTheme.spacing.gap)).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
            ) {
                row.forEach { badge ->
                    Column(
                        Modifier.weight(1f).clickable(onClick = onOpenBadges),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GBadgeMedal(badge, Modifier.size(BADGE_MEDAL).testTag("growth-badge-${badge.code}"))
                        GText(
                            BadgeTexts.label(badge),
                            style = GTheme.typography.body.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = BADGE_NAME,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** G 색 토큰 사이를 오가는 뼈대로 길과 기록 카드의 자리를 보여 준다. */
@Composable
private fun GGrowthHomeLoading() {
    val transition = rememberInfiniteTransition(label = "growth-loading")
    val color by transition.animateColor(
        // neutral과 line은 밝기 차가 3%도 안 돼 반짝임이 보이지 않는다. 흰 면까지 오가게 한다(리뷰 F2)
        initialValue = GTheme.colors.line,
        targetValue = GTheme.colors.surface,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "growth-loading-color",
    )
    Column(
        Modifier.semantics { contentDescription = "성장 기록을 불러오는 중이에요" },
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(MIN_PATH_HEIGHT)
                .background(GTheme.colors.sky)
                .testTag("growth-loading-path"),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(BLOCK_STEP - BLOCK_WIDTH)) {
                repeat(4) {
                    Box(Modifier.size(BLOCK_WIDTH, BLOCK_FACE_HEIGHT).background(color, CircleShape).testTag("growth-loading-block"))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter),
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            repeat(1) {
                Box(
                    Modifier
                        .weight(
                            1f,
                        ).height(96.dp)
                        .background(color, RoundedCornerShape(GTheme.radius.field))
                        .testTag("growth-loading-card"),
                )
            }
        }
        Column(Modifier.padding(horizontal = GTheme.spacing.gutter), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            repeat(2) {
                Box(
                    Modifier
                        .fillMaxWidth(
                            0.8f,
                        ).height(16.dp)
                        .background(color, RoundedCornerShape(GTheme.radius.field))
                        .testTag("growth-loading-caption"),
                )
            }
        }
    }
}

/**
 * 걷는 방향에 맞춘 좌우 반전 값. 왼쪽으로 갈 때만 그림을 좌우로 뒤집는다.
 *
 * <p>제자리면 뒤집지 않는다. 그리는 코드와 떼어 두어 값으로 테스트한다.
 */
internal fun facingScaleX(
    from: Int,
    to: Int,
): Float = if (to < from) -1f else 1f
