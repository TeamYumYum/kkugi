package com.nyamnyam.feature.growth.ui.growthhome

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.max
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeRow
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import com.nyamnyam.feature.growth.ui.badges.dietBadges
import com.nyamnyam.feature.growth.ui.badges.earnedCount
import java.time.LocalDate
import kotlin.math.sin

// 아래 크기는 블럭 길 시안(플랜 S15P31E101-253 2단계)의 값이다. 규격 토큰에 없는 구성 요소 크기만 이름을 붙여 둔다.

// 블럭 길 높이와 꾸기 크기는 화면에 남은 높이에 따라 달라져서 GrowthHomeLayout.kt가 계산한다(플랜 S15P31E101-260 설계 결정 1~3)

/** 블럭 사이 간격(블럭 왼쪽 끝에서 다음 블럭 왼쪽 끝까지) */
private val BLOCK_STEP = 72.dp

/** 블럭 윗면 타원의 크기와, 그 아래로 보이는 옆면 두께 */
private val BLOCK_WIDTH = 56.dp
private val BLOCK_FACE_HEIGHT = 46.dp
private val BLOCK_SIDE = 8.dp

/** 블럭 윗면 가운데 아이콘 크기 */
private val BLOCK_ICON_SIZE = 20.dp

/** 물결의 진폭. 가운데 높이는 블럭 길 높이에 따라 정한다([waveBase]) */
private val WAVE_AMPLITUDE = 20.dp

/** 날짜 하나당 물결 위상. 같은 날짜는 언제나 같은 높이에 있다(설계 결정 7) */
private const val WAVE_PHASE_PER_DAY = 0.85

/** 블럭 길 양 끝 여백. 오른쪽은 오늘 블럭이 화면 가로의 이 비율쯤에 오도록 더 둔다 */
private val PATH_SIDE_PADDING = 20.dp
private const val TODAY_VIEWPORT_FRACTION = 0.62f

/** 꾸기 발이 블럭 윗면에 살짝 들어가 서 있어 보이도록 겹치는 깊이 */
private val KKUGI_FOOT_INSET = 14.dp

/** "시작" 깃발과 오늘 블럭의 운동 깃발 크기 */
private val START_FLAG_SIZE = 26.dp
private val WORKOUT_FLAG_SIZE = 20.dp

/** 숫자 카드 앞 아이콘 크기 */
private val CARD_ICON_SIZE = 16.dp

/** 새 소식 카드의 아이콘 바탕 크기와 그 안의 아이콘 크기, 테두리 두께, 안 읽음 점 크기 */
private val NEWS_ICON_BOX = 38.dp
private val NEWS_ICON_SIZE = 20.dp
private val NEWS_BORDER = 1.dp
private val NEWS_DOT_SIZE = 7.dp
private val NEWS_CHEVRON_SIZE = 16.dp

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집은 [GrowthHomeRoute]가 맡는다. 다른 feature나 :app이 조립할 공개 Composable이다(ADR-05).
 *
 * 위에서부터 앱바, 블럭 길(오늘 블럭 위의 움직이는 꾸기), 식단·운동 숫자 카드, 안내 문장이다(플랜 S15P31E101-253 설계 결정 7·11).
 * 숫자 카드를 누르면 각 스트릭 상세를 연다. 하단 탭 바는 앱 셸이 둔다.
 *
 * 들어올 때 새 블럭이 생겼으면 꾸기가 오늘 블럭까지 걸어가고([GrowthHomeUiState.walkFrom]), 걷기가 끝난 뒤 이번 주 운동 목표를 채웠으면
 * 하트 축하 컷신을 본문 위에 띄운다([GrowthHomeUiState.celebrating], 설계 결정 15·16).
 *
 * @param onWalkFinished 꾸기가 오늘 블럭에 도착했거나, 걷는 도중 화면을 떠났을 때 불린다
 * @param onCelebrationDismissed 축하 컷신을 닫았거나, 띄운 채 화면을 떠났을 때 불린다
 */
@Composable
fun GrowthHomeScreen(
    uiState: GrowthHomeUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
    onWalkFinished: () -> Unit = {},
    onCelebrationDismissed: () -> Unit = {},
    onNewsDismissed: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(title = "성장")
        val content = uiState.content
        val bodyModifier = Modifier.fillMaxWidth().weight(1f)
        when {
            content != null ->
                Box(modifier = bodyModifier) {
                    val showCelebration = uiState.celebrating && uiState.walkFrom == null
                    GrowthHomeBody(
                        content = content,
                        hasError = uiState.hasError,
                        walkFrom = uiState.walkFrom,
                        news = uiState.news,
                        onOpenDietStreak = onOpenDietStreak,
                        onOpenWorkoutStreak = onOpenWorkoutStreak,
                        onWalkFinished = onWalkFinished,
                        onNewsDismissed = onNewsDismissed,
                        onOpenBadges = onOpenBadges,
                        // 컷신이 떠 있는 동안 화면 읽기 도구가 뒤에 깔린 본문을 읽지 않게 한다(리뷰 F1)
                        modifier = Modifier.fillMaxSize().then(if (showCelebration) Modifier.clearAndSetSemantics { } else Modifier),
                    )
                    if (showCelebration) {
                        WeeklyCelebration(weeks = content.workoutStreakWeeks, onDismiss = onCelebrationDismissed)
                    }
                }
            uiState.hasError -> GrowthHomeError(onRetry = onRefresh, modifier = bodyModifier)
            else -> GrowthHomeLoading(modifier = bodyModifier)
        }
    }
}

/**
 * 불러온 값을 그리는 본문. 세로로 스크롤한다. 다시 불러오다 실패하면([hasError]) 이전 값을 그대로 두고 위에 한 줄 안내만 붙인다.
 *
 * 블럭 길은 남은 높이를 모두 쓴다(플랜 S15P31E101-260 설계 결정 1). 스크롤 안에서는 `weight`를 쓸 수 없어서,
 * 본문 높이를 [BoxWithConstraints]로 받고 블럭 길 말고 다른 요소의 높이를 재어 [blockPathHeight]로 계산한다.
 * 재기 전 첫 프레임은 [MIN_PATH_HEIGHT]로 그린다.
 */
@Composable
private fun GrowthHomeBody(
    content: GrowthHomeContent,
    hasError: Boolean,
    walkFrom: Int?,
    news: GrowthNews?,
    onOpenDietStreak: () -> Unit,
    onOpenWorkoutStreak: () -> Unit,
    onWalkFinished: () -> Unit,
    onNewsDismissed: () -> Unit,
    onOpenBadges: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val density = LocalDensity.current
    var calloutHeight by remember { mutableStateOf(0.dp) }
    var belowHeight by remember { mutableStateOf<Dp?>(null) }
    // 안내가 사라지면 그 높이를 빼지 않는다. 남겨 두면 복구한 뒤에도 그만큼 화면 아래가 빈다(리뷰 F2)
    val othersHeight = belowHeight?.plus(if (hasError) calloutHeight else 0.dp)
    BoxWithConstraints(modifier = modifier) {
        val pathHeight = blockPathHeight(viewport = maxHeight, others = othersHeight)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (hasError) {
                // 바깥 여백까지 포함한 높이를 재야 한다. padding 안쪽에서 재면 위아래 여백이 빠진다(리뷰 F2)
                Box(modifier = Modifier.onSizeChanged { calloutHeight = with(density) { it.height.toDp() } }) {
                    KkugiCallout(
                        text = "최신 기록을 불러오지 못해 이전 값을 보여 드려요.",
                        modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
                    )
                }
            }
            BlockPath(content = content, walkFrom = walkFrom, onWalkFinished = onWalkFinished, height = pathHeight)
            Column(modifier = Modifier.onSizeChanged { belowHeight = with(density) { it.height.toDp() } }) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = spacing.globalGutter, top = spacing.x4, end = spacing.globalGutter),
                    horizontalArrangement = Arrangement.spacedBy(spacing.x2),
                ) {
                    StreakCard(
                        icon = KkugiIcons.flameFill,
                        iconTint = colors.fgBrand,
                        background = colors.bgBrandWeak,
                        title = "식단 스트릭",
                        value = GrowthHomeTexts.dietStreakValue(content.dietStreakDays),
                        onClick = onOpenDietStreak,
                        modifier = Modifier.weight(1f),
                    )
                    StreakCard(
                        icon = KkugiIcons.flag,
                        iconTint = colors.fgInformative,
                        background = colors.bgInformativeWeak,
                        title = "운동 스트릭",
                        value = GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks),
                        onClick = onOpenWorkoutStreak,
                        modifier = Modifier.weight(1f),
                    )
                }
                // 캡션은 문장이라 결정 2에 따라 fg-neutral-muted로 쓴다
                Column(
                    modifier =
                        Modifier.padding(
                            start = spacing.globalGutter,
                            top = spacing.x3,
                            end = spacing.globalGutter,
                            bottom = spacing.x5,
                        ),
                    verticalArrangement = Arrangement.spacedBy(spacing.x1),
                ) {
                    Text(
                        text = GrowthHomeTexts.dietStreakCaption(content.dietStreakDays),
                        color = colors.fgNeutralMuted,
                        style = KkugiTheme.typography.t3,
                    )
                    Text(
                        text = GrowthHomeTexts.workoutStreakCaption(content.workoutStreakWeeks, content.workoutAchievedThisWeek),
                        color = colors.fgNeutralMuted,
                        style = KkugiTheme.typography.t3,
                    )
                }
                if (news != null) {
                    NewsSection(
                        news = news,
                        onOpen = {
                            onNewsDismissed()
                            onOpenDietStreak()
                        },
                    )
                }
                BadgeSection(
                    days = content.dietStreakDays,
                    longestDays = content.dietLongestDays,
                    onOpenBadges = onOpenBadges,
                )
            }
        }
    }
}

/** 날짜로 정한 블럭 윗면의 y 좌표(설계 결정 7). 물결의 가운데 높이 [base]는 블럭 길 높이에 따라 달라진다 */
private fun blockTop(
    date: LocalDate,
    base: Dp,
): Dp = base + WAVE_AMPLITUDE * sin(date.toEpochDay() * WAVE_PHASE_PER_DAY).toFloat()

/**
 * 블럭 길. 가로로 스크롤되고, 처음에는 오늘 블럭이 화면 가로의 [TODAY_VIEWPORT_FRACTION]쯤에 오도록 끝까지 밀려 있다.
 * 움직이는 꾸기는 오늘 블럭 위에 서고, 이번 주 운동 목표를 채웠으면 오늘 블럭에 운동 깃발이 꽂힌다(설계 결정 10).
 * 화면 읽기 도구에는 블럭을 하나씩 읽히지 않고 길 전체를 한 문장으로 읽힌다. 꾸기는 "꾸기"로 따로 읽힌다(설계 결정 13).
 *
 * [walkFrom]이 있으면 꾸기가 그 블럭에서 오늘 블럭까지 한 칸에 [WALK_MILLIS_PER_BLOCK]씩 걸어간 뒤 [onWalkFinished]를 부른다.
 * 기기 애니메이션 끔 설정이면 걷지 않고 바로 부른다(설계 결정 18). 걷는 도중 화면을 떠나도 부른다(R5).
 */
@Composable
private fun BlockPath(
    content: GrowthHomeContent,
    walkFrom: Int?,
    onWalkFinished: () -> Unit,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val playback = rememberKkugiPlayback()
    val walkStart = walkFrom?.takeIf { playback == KkugiPlayback.ANIMATED && it in 0 until content.path.lastIndex }
    LaunchedEffect(walkFrom, walkStart) { if (walkFrom != null && walkStart == null) onWalkFinished() }
    val description = GrowthHomeTexts.pathDescription(content)
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .background(KkugiTheme.colors.bgPositiveWeak)
                .semantics { contentDescription = description },
    ) {
        val base = waveBase(height)
        val kkugiWidth = kkugiWidth(height)
        val kkugiHeight = kkugiHeight(kkugiWidth)
        val path = content.path
        val startSlot = if (content.pathStartsAtBeginning) BLOCK_STEP else 0.dp
        // 블럭이 적어 화면을 다 채우지 못해도 오늘 블럭이 같은 자리에 오도록 왼쪽 여백을 늘린다
        val todayCenter = maxWidth * TODAY_VIEWPORT_FRACTION
        val leftPadding = max(PATH_SIDE_PADDING + startSlot, todayCenter - BLOCK_WIDTH / 2 - BLOCK_STEP * (path.size - 1))
        val rightPadding = max(maxWidth - todayCenter - BLOCK_WIDTH / 2, PATH_SIDE_PADDING)
        val trackWidth = leftPadding + BLOCK_STEP * (path.size - 1) + BLOCK_WIDTH + rightPadding
        val scroll = rememberScrollState()
        LaunchedEffect(path.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
        Box(modifier = Modifier.horizontalScroll(scroll).width(trackWidth).fillMaxHeight()) {
            if (content.pathStartsAtBeginning) {
                StartFlag(
                    modifier = Modifier.offset(x = leftPadding - BLOCK_STEP, y = blockTop(path.first().date, base) - START_FLAG_SIZE / 2),
                )
            }
            path.forEachIndexed { index, block ->
                PathBlockItem(
                    block = block,
                    showWorkoutFlag = block.kind == BlockKind.TODAY && content.workoutAchievedThisWeek,
                    modifier = Modifier.offset(x = leftPadding + BLOCK_STEP * index, y = blockTop(block.date, base)),
                )
            }
            val kkugiX: (Int) -> Dp = { index -> leftPadding + BLOCK_STEP * index + (BLOCK_WIDTH - kkugiWidth) / 2 }
            val kkugiY: (Int) -> Dp = { index -> blockTop(path[index].date, base) + KKUGI_FOOT_INSET - kkugiHeight }
            if (walkStart == null) {
                AnimatedKkugi(
                    modifier =
                        Modifier
                            .offset(x = kkugiX(path.lastIndex), y = kkugiY(path.lastIndex))
                            .size(width = kkugiWidth, height = kkugiHeight),
                )
            } else {
                val progress = remember(walkStart) { Animatable(0f) }
                LaunchedEffect(walkStart) {
                    val steps = path.lastIndex - walkStart
                    progress.animateTo(1f, animationSpec = tween(durationMillis = WALK_MILLIS_PER_BLOCK * steps, easing = LinearEasing))
                    onWalkFinished()
                }
                DisposableEffect(walkStart) { onDispose { if (progress.value < 1f) onWalkFinished() } }
                WalkingKkugi(
                    modifier =
                        Modifier
                            .offset {
                                val x = lerp(kkugiX(walkStart), kkugiX(path.lastIndex), progress.value)
                                val y = lerp(kkugiY(walkStart), kkugiY(path.lastIndex), progress.value)
                                IntOffset(x.roundToPx(), y.roundToPx())
                            }.size(width = kkugiWidth, height = kkugiHeight),
                )
            }
        }
    }
}

/** 꾸기가 블럭 한 칸을 걸어가는 시간. 걷기 영상의 걸음 빠르기를 두 배로 재생한 값에 맞췄다(설계 결정 21) */
private const val WALK_MILLIS_PER_BLOCK = 1_700

/** 축하 컷신의 꾸기 크기 */
private val CELEBRATION_KKUGI_SIZE = 220.dp

/**
 * 주간 운동 축하 컷신(설계 결정 16). 본문 위를 어둡게 덮고 가운데에 하트를 날리는 꾸기와 축하 문장, "좋아요" 버튼을 둔다.
 * 화면 어디를 눌러도, 뒤로 가기를 눌러도 닫힌다. 띄운 채 화면을 떠나도 닫힌 것으로 처리해 다시 띄우지 않는다(R4·R5).
 * 기기 애니메이션 끔 설정이면 꾸기는 하트 포즈 멈춘 그림이다(R6).
 */
@Composable
private fun WeeklyCelebration(
    weeks: Int,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    BackHandler(onBack = onDismiss)
    DisposableEffect(Unit) { onDispose(onDismiss) }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bgOverlay)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "축하 닫기",
                    onClick = onDismiss,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(spacing.globalGutter)) {
            CheeringKkugi(modifier = Modifier.size(CELEBRATION_KKUGI_SIZE))
            // 글자 뒤에 덮개를 한 겹 더 깐다. 블럭 길이 길어지면서 이 자리에 숫자 카드가 와, 덮개 한 겹만으로는 글자가 읽히지 않는다
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier
                        .padding(top = spacing.x2)
                        .clip(RoundedCornerShape(KkugiTheme.radius.r4))
                        .background(colors.bgOverlay)
                        .padding(horizontal = spacing.x4, vertical = spacing.x3),
            ) {
                Text(
                    text = GrowthHomeTexts.CELEBRATION_TITLE,
                    modifier = Modifier.semantics { heading() },
                    color = colors.staticWhite,
                    style = KkugiTheme.typography.t8.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = GrowthHomeTexts.celebrationSubtitle(weeks),
                    modifier = Modifier.padding(top = spacing.betweenText),
                    color = colors.staticWhite,
                    style = KkugiTheme.typography.t4,
                    textAlign = TextAlign.Center,
                )
            }
            KkugiButton(
                text = "좋아요",
                onClick = onDismiss,
                modifier = Modifier.padding(top = spacing.x5),
                size = KkugiButtonSize.Medium,
            )
        }
    }
}

/**
 * 블럭 하나와 그 아래 날짜. 윗면 타원 아래로 한 단계 진한 옆면을 그려 두께가 있어 보이게 한다.
 * 색만으로 구분하지 않도록 달성은 체크, 오늘은 불꽃, 판정을 모르는 날은 테두리만 둔다(규격 7.5).
 */
@Composable
private fun PathBlockItem(
    block: PathBlock,
    showWorkoutFlag: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val style = blockStyle(block.kind)
    Column(
        modifier = modifier.width(BLOCK_WIDTH).clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(width = BLOCK_WIDTH, height = BLOCK_FACE_HEIGHT + BLOCK_SIDE)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val face = Size(size.width, BLOCK_FACE_HEIGHT.toPx())
                drawOval(color = style.side, topLeft = Offset(0f, BLOCK_SIDE.toPx()), size = face)
                drawOval(color = style.face, size = face)
                style.outline?.let { drawOval(color = it, size = face, style = Stroke(width = 1.5.dp.toPx())) }
            }
            style.icon?.let { icon ->
                Box(modifier = Modifier.size(width = BLOCK_WIDTH, height = BLOCK_FACE_HEIGHT), contentAlignment = Alignment.Center) {
                    KkugiIcon(icon = icon, contentDescription = null, size = BLOCK_ICON_SIZE, tint = style.iconTint)
                }
            }
            if (showWorkoutFlag) {
                KkugiIcon(
                    icon = KkugiIcons.flag,
                    contentDescription = null,
                    size = WORKOUT_FLAG_SIZE,
                    tint = colors.fgInformative,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = WORKOUT_FLAG_SIZE / 3, y = -WORKOUT_FLAG_SIZE / 2),
                )
            }
        }
        val isToday = block.kind == BlockKind.TODAY
        Text(
            text = GrowthHomeTexts.blockLabel(block),
            modifier = Modifier.padding(top = KkugiTheme.spacing.x1),
            color = if (isToday) colors.fgNeutral else colors.fgNeutralSubtle,
            style = KkugiTheme.typography.t1.copy(fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal),
            maxLines = 1,
        )
    }
}

/** 블럭 종류별 색과 아이콘. */
private data class BlockStyle(
    val face: Color,
    val side: Color,
    val outline: Color? = null,
    @param:DrawableRes val icon: Int? = null,
    val iconTint: Color = Color.Unspecified,
)

/** 오늘 블럭 옆면은 브랜드 주황을 이만큼 옅게 깔아 연한 윗면과 이어지게 한다 */
private const val TODAY_SIDE_ALPHA = 0.45f

@Composable
private fun blockStyle(kind: BlockKind): BlockStyle {
    val colors = KkugiTheme.colors
    return when (kind) {
        BlockKind.DONE ->
            BlockStyle(
                face = colors.bgBrandSolid,
                side = colors.bgBrandSolidButton,
                icon = KkugiIcons.checkmarkFat,
                iconTint = colors.staticWhite,
            )
        BlockKind.TODAY ->
            BlockStyle(
                face = colors.bgBrandWeak,
                side = colors.bgBrandSolid.copy(alpha = TODAY_SIDE_ALPHA),
                icon = KkugiIcons.flameFill,
                iconTint = colors.fgBrand,
            )
        BlockKind.MISSED -> BlockStyle(face = colors.bgNeutralWeak, side = colors.strokeNeutralWeak)
        BlockKind.UNKNOWN -> BlockStyle(face = colors.bgLayerDefault, side = colors.strokeNeutralWeak, outline = colors.strokeNeutralWeak)
    }
}

/** 성장 시작일에서 길이 시작할 때 맨 앞에 두는 "시작" 깃발(설계 결정 9). */
@Composable
private fun StartFlag(modifier: Modifier = Modifier) {
    Column(modifier = modifier.width(BLOCK_WIDTH).clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
        KkugiIcon(icon = KkugiIcons.flag, contentDescription = null, size = START_FLAG_SIZE, tint = KkugiTheme.colors.fgBrand)
        Text(text = "시작", color = KkugiTheme.colors.fgNeutralMuted, style = KkugiTheme.typography.t1)
    }
}

/**
 * 식단 연속 뱃지 줄(플랜 S15P31E101-260 설계 결정 7·9·12). 받은 뱃지와 잠긴 뱃지를 함께 보여 준다.
 * 메달이든 "전체 보기"든 누르면 뱃지 모음으로 간다. 뱃지 상세 화면은 없다.
 * 받았는지는 최고 기록으로 정하므로 성장 탭에 최고 기록 숫자가 드러나지 않는다(Q-GROWTH-05).
 */
@Composable
private fun BadgeSection(
    days: Int,
    longestDays: Int,
    onOpenBadges: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badges = dietBadges(days = days, longestDays = longestDays)
    Column(modifier = modifier) {
        KkugiSectionHeader(
            title = BadgeTexts.sectionTitle(earnedCount(badges)),
            linkText = BadgeTexts.SECTION_LINK,
            onLinkClick = onOpenBadges,
        )
        BadgeRow(badges = badges, onClickBadge = onOpenBadges)
    }
}

/**
 * 새 소식 자리(플랜 S15P31E101-260 설계 결정 4~6). 알릴 일이 있을 때만 스트릭 카드 아래에 뜨고, 한 번 열면 사라진다.
 * 알릴 일이 없으면 이 Composable 자체를 부르지 않아 자리째 없다.
 *
 * 누르면 식단 스트릭 상세로 간다. 화면 읽기 도구에는 제목·본문·가는 곳이 한 문장으로 읽힌다(설계 결정 13).
 * 최고 기록 숫자는 쓰지 않는다(Q-GROWTH-05, 설계 결정 5).
 */
@Composable
private fun NewsSection(
    news: GrowthNews,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val description = GrowthHomeTexts.newsDescription(news)
    val icon =
        when (news) {
            is GrowthNews.DietStreakBroken -> KkugiIcons.leafFill
            GrowthNews.DietNewRecord -> KkugiIcons.trophyFill
        }
    val iconTint =
        when (news) {
            is GrowthNews.DietStreakBroken -> colors.fgPositive
            GrowthNews.DietNewRecord -> colors.fgWarning
        }
    val iconBackground =
        when (news) {
            is GrowthNews.DietStreakBroken -> colors.bgPositiveWeak
            GrowthNews.DietNewRecord -> colors.bgWarningWeak
        }
    Column(modifier = modifier) {
        KkugiSectionHeader(
            title = GrowthHomeTexts.NEWS_SECTION_TITLE,
            trailing = {
                Text(
                    text = GrowthHomeTexts.NEWS_SECTION_HINT,
                    color = colors.fgNeutralMuted,
                    style = KkugiTheme.typography.t3,
                )
            },
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.globalGutter)
                    .clip(RoundedCornerShape(KkugiTheme.radius.r4))
                    .background(colors.bgLayerFloating)
                    .border(NEWS_BORDER, colors.strokeNeutralWeak, RoundedCornerShape(KkugiTheme.radius.r4))
                    .clickable(role = Role.Button, onClick = onOpen)
                    .clearAndSetSemantics { contentDescription = description }
                    .padding(horizontal = spacing.x4, vertical = spacing.x3),
            horizontalArrangement = Arrangement.spacedBy(spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(NEWS_ICON_BOX).clip(RoundedCornerShape(KkugiTheme.radius.r3)).background(iconBackground),
                contentAlignment = Alignment.Center,
            ) {
                KkugiIcon(icon = icon, contentDescription = null, size = NEWS_ICON_SIZE, tint = iconTint)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = GrowthHomeTexts.newsTitle(news),
                    color = colors.fgNeutral,
                    style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = GrowthHomeTexts.newsBody(news),
                    modifier = Modifier.padding(top = spacing.betweenText),
                    color = colors.fgNeutralMuted,
                    style = KkugiTheme.typography.t3,
                )
            }
            Box(modifier = Modifier.size(NEWS_DOT_SIZE).clip(CircleShape).background(colors.bgBrandSolid))
            KkugiIcon(
                icon = KkugiIcons.chevronRightSmall,
                contentDescription = null,
                size = NEWS_CHEVRON_SIZE,
                tint = colors.fgNeutralSubtle,
            )
        }
    }
}

/**
 * 식단·운동 숫자 카드. 누르면 해당 스트릭 상세를 연다. 최고 기록은 상세에만 두므로 여기에는 없다(Q-GROWTH-05, 설계 결정 11).
 * 화면 읽기 도구에는 "식단 스트릭 7일째, 자세히 보기"처럼 한 번에 읽힌다.
 */
@Composable
private fun StreakCard(
    @DrawableRes icon: Int,
    iconTint: Color,
    background: Color,
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val description = GrowthHomeTexts.cardDescription(title, value)
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(KkugiTheme.radius.r4))
                .background(background)
                .clickable(role = Role.Button, onClick = onClick)
                .clearAndSetSemantics { contentDescription = description }
                .padding(horizontal = spacing.x4, vertical = spacing.x3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.x1)) {
            KkugiIcon(icon = icon, contentDescription = null, size = CARD_ICON_SIZE, tint = iconTint)
            Text(text = title, color = colors.fgNeutralMuted, style = KkugiTheme.typography.t2)
        }
        Text(
            text = value,
            modifier = Modifier.padding(top = spacing.betweenText),
            color = colors.fgNeutral,
            style = KkugiTheme.typography.t8.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Text(text = "자세히 보기 ›", color = colors.fgNeutralSubtle, style = KkugiTheme.typography.t1)
    }
}

/** 처음 불러오는 동안의 스켈레톤(규격 4장). 본문과 같은 자리에 회색 면을 두고, 불러오는 중이라는 안내는 한 번만 읽힌다. */
@Composable
private fun GrowthHomeLoading(modifier: Modifier = Modifier) {
    val spacing = KkugiTheme.spacing
    val radius = KkugiTheme.radius
    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .semantics { contentDescription = "성장 기록을 불러오는 중이에요" },
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(MIN_PATH_HEIGHT).background(KkugiTheme.colors.bgPositiveWeak),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(BLOCK_STEP - BLOCK_WIDTH)) {
                repeat(SKELETON_BLOCK_COUNT) {
                    KkugiSkeleton(modifier = Modifier.size(width = BLOCK_WIDTH, height = BLOCK_FACE_HEIGHT), shape = CircleShape)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = spacing.globalGutter, top = spacing.x4, end = spacing.globalGutter),
            horizontalArrangement = Arrangement.spacedBy(spacing.x2),
        ) {
            repeat(2) {
                KkugiSkeleton(modifier = Modifier.weight(1f).height(SKELETON_CARD_HEIGHT), shape = RoundedCornerShape(radius.r4))
            }
        }
        Column(
            modifier = Modifier.padding(start = spacing.globalGutter, top = spacing.x3, end = spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(spacing.x2),
        ) {
            repeat(2) {
                KkugiSkeleton(
                    modifier = Modifier.fillMaxWidth(CAPTION_SKELETON_FRACTION).height(spacing.x4),
                    shape = RoundedCornerShape(radius.r2),
                )
            }
        }
    }
}

/** 스켈레톤 블럭 수와 카드 높이, 캡션 막대의 가로 비율 */
private const val SKELETON_BLOCK_COUNT = 4
private val SKELETON_CARD_HEIGHT = 96.dp
private const val CAPTION_SKELETON_FRACTION = 0.8f

/** 처음 불러오기에 실패해 보여 줄 값이 없을 때. 한 줄 안내와 다시 시도 버튼을 가운데 둔다(규격 6.4). */
@Composable
private fun GrowthHomeError(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = modifier.padding(spacing.globalGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        KkugiIcon(
            icon = KkugiIcons.exclamationmarkCircle,
            contentDescription = null,
            size = spacing.x10,
            tint = KkugiTheme.colors.fgNeutralSubtle,
        )
        Text(
            text = "성장 기록을 불러오지 못했어요",
            modifier = Modifier.padding(top = spacing.x3),
            color = KkugiTheme.colors.fgNeutralMuted,
            style = KkugiTheme.typography.t5,
            textAlign = TextAlign.Center,
        )
        KkugiButton(
            text = "다시 시도",
            onClick = onRetry,
            modifier = Modifier.padding(top = spacing.x4),
            size = KkugiButtonSize.Medium,
        )
    }
}

@Preview(name = "진행 중", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun GrowthHomeScreenOngoingPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
            onRefresh = {},
        )
    }
}

@Preview(name = "이번 주 운동 달성", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun GrowthHomeScreenWorkoutAchievedPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.workoutAchievedThisWeek.toContent()),
            onRefresh = {},
        )
    }
}

@Preview(name = "새 소식 · 끊긴 날 (큰 폰)", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun GrowthHomeScreenNewsBrokenPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState =
                GrowthHomeUiState(
                    content = GrowthSamples.afterMiss.toContent(),
                    news = GrowthNews.DietStreakBroken(previousDays = 9),
                ),
            onRefresh = {},
        )
    }
}

@Preview(name = "새 소식 · 새 최고 기록 (큰 폰)", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun GrowthHomeScreenNewsRecordPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent(), news = GrowthNews.DietNewRecord),
            onRefresh = {},
        )
    }
}

@Preview(name = "평소 · 큰 폰", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun GrowthHomeScreenLargePhonePreview() {
    KkugiTheme {
        GrowthHomeScreen(uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()), onRefresh = {})
    }
}

@Preview(name = "평소 · 큰 글자", showBackground = true, widthDp = 360, heightDp = 800, fontScale = 1.5f)
@Composable
private fun GrowthHomeScreenLargeFontPreview() {
    KkugiTheme {
        GrowthHomeScreen(uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()), onRefresh = {})
    }
}

@Preview(name = "온보딩 직후", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun GrowthHomeScreenJustStartedPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.justStarted.toContent()),
            onRefresh = {},
        )
    }
}

@Preview(name = "놓친 날 뒤", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun GrowthHomeScreenAfterMissPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.afterMiss.toContent(), hasError = true),
            onRefresh = {},
        )
    }
}

@Preview(name = "불러오는 중", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun GrowthHomeScreenLoadingPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(isLoading = true),
            onRefresh = {},
        )
    }
}

@Preview(name = "오류", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun GrowthHomeScreenErrorPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(hasError = true),
            onRefresh = {},
        )
    }
}

@Preview(name = "주간 운동 축하", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun GrowthHomeScreenCelebrationPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.workoutAchievedThisWeek.toContent(), celebrating = true),
            onRefresh = {},
        )
    }
}
