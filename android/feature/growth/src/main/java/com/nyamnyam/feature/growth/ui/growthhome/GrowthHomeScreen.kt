package com.nyamnyam.feature.growth.ui.growthhome

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import java.time.LocalDate
import kotlin.math.sin

// 아래 크기는 블럭 길 시안(플랜 S15P31E101-253 2단계)의 값이다. 규격 토큰에 없는 구성 요소 크기만 이름을 붙여 둔다.

/** 블럭 길 영역의 높이. 가장 높은 블럭 위에 선 꾸기와 가장 낮은 블럭의 날짜까지 들어간다 */
private val PATH_HEIGHT = 250.dp

/** 블럭 사이 간격(블럭 왼쪽 끝에서 다음 블럭 왼쪽 끝까지) */
private val BLOCK_STEP = 72.dp

/** 블럭 윗면 타원의 크기와, 그 아래로 보이는 옆면 두께 */
private val BLOCK_WIDTH = 56.dp
private val BLOCK_FACE_HEIGHT = 46.dp
private val BLOCK_SIDE = 8.dp

/** 블럭 윗면 가운데 아이콘 크기 */
private val BLOCK_ICON_SIZE = 20.dp

/** 물결의 가운데 높이와 진폭. 블럭 윗면 위쪽 끝의 y 좌표다 */
private val WAVE_BASE = 138.dp
private val WAVE_AMPLITUDE = 20.dp

/** 날짜 하나당 물결 위상. 같은 날짜는 언제나 같은 높이에 있다(설계 결정 7) */
private const val WAVE_PHASE_PER_DAY = 0.85

/** 블럭 길 양 끝 여백. 오른쪽은 오늘 블럭이 화면 가로의 이 비율쯤에 오도록 더 둔다 */
private val PATH_SIDE_PADDING = 20.dp
private const val TODAY_VIEWPORT_FRACTION = 0.62f

/** 오늘 블럭 위에 선 꾸기의 크기. 움직이는 꾸기(247 × 270) 비율이다 */
private val KKUGI_WIDTH = 84.dp
private val KKUGI_HEIGHT = 92.dp

/** 꾸기 발이 블럭 윗면에 살짝 들어가 서 있어 보이도록 겹치는 깊이 */
private val KKUGI_FOOT_INSET = 14.dp

/** "시작" 깃발과 오늘 블럭의 운동 깃발 크기 */
private val START_FLAG_SIZE = 26.dp
private val WORKOUT_FLAG_SIZE = 20.dp

/** 숫자 카드 앞 아이콘 크기 */
private val CARD_ICON_SIZE = 16.dp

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
                        onOpenDietStreak = onOpenDietStreak,
                        onOpenWorkoutStreak = onOpenWorkoutStreak,
                        onWalkFinished = onWalkFinished,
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

/** 불러온 값을 그리는 본문. 세로로 스크롤한다. 다시 불러오다 실패하면([hasError]) 이전 값을 그대로 두고 위에 한 줄 안내만 붙인다. */
@Composable
private fun GrowthHomeBody(
    content: GrowthHomeContent,
    hasError: Boolean,
    walkFrom: Int?,
    onOpenDietStreak: () -> Unit,
    onOpenWorkoutStreak: () -> Unit,
    onWalkFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        if (hasError) {
            KkugiCallout(
                text = "최신 기록을 불러오지 못해 이전 값을 보여 드려요.",
                modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
            )
        }
        BlockPath(content = content, walkFrom = walkFrom, onWalkFinished = onWalkFinished)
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
            modifier = Modifier.padding(start = spacing.globalGutter, top = spacing.x3, end = spacing.globalGutter, bottom = spacing.x5),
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
    }
}

/** 날짜로 정한 블럭 윗면의 y 좌표(설계 결정 7) */
private fun blockTop(date: LocalDate): Dp = WAVE_BASE + WAVE_AMPLITUDE * sin(date.toEpochDay() * WAVE_PHASE_PER_DAY).toFloat()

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
                .height(PATH_HEIGHT)
                .background(KkugiTheme.colors.bgPositiveWeak)
                .semantics { contentDescription = description },
    ) {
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
                StartFlag(modifier = Modifier.offset(x = leftPadding - BLOCK_STEP, y = blockTop(path.first().date) - START_FLAG_SIZE / 2))
            }
            path.forEachIndexed { index, block ->
                PathBlockItem(
                    block = block,
                    showWorkoutFlag = block.kind == BlockKind.TODAY && content.workoutAchievedThisWeek,
                    modifier = Modifier.offset(x = leftPadding + BLOCK_STEP * index, y = blockTop(block.date)),
                )
            }
            val kkugiX: (Int) -> Dp = { index -> leftPadding + BLOCK_STEP * index + (BLOCK_WIDTH - KKUGI_WIDTH) / 2 }
            val kkugiY: (Int) -> Dp = { index -> blockTop(path[index].date) + KKUGI_FOOT_INSET - KKUGI_HEIGHT }
            if (walkStart == null) {
                AnimatedKkugi(
                    modifier =
                        Modifier
                            .offset(x = kkugiX(path.lastIndex), y = kkugiY(path.lastIndex))
                            .size(width = KKUGI_WIDTH, height = KKUGI_HEIGHT),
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
                            }.size(width = KKUGI_WIDTH, height = KKUGI_HEIGHT),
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
            Text(
                text = GrowthHomeTexts.CELEBRATION_TITLE,
                modifier = Modifier.padding(top = spacing.x2).semantics { heading() },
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
            modifier = Modifier.fillMaxWidth().height(PATH_HEIGHT).background(KkugiTheme.colors.bgPositiveWeak),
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
