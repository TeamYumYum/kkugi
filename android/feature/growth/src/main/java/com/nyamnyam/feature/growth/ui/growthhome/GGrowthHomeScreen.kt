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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.max
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import com.nyamnyam.feature.growth.ui.badges.GBadgeMedal
import com.nyamnyam.feature.growth.ui.badges.earnedCount
import java.time.LocalDate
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
 * 과거 날짜도 선택할 수 있도록 [walkFrom]에서 [walkTo]까지 양방향으로 걷는다.
 * 기기 애니메이션 끔 설정이면 걷지 않고 바로 부른다(설계 결정 18). 걷는 도중 화면을 떠나도 부른다(R5).
 */
@Composable
private fun GBlockPath(
    content: GrowthHomeContent,
    walkFrom: Int?,
    walkTo: Int,
    finishOnDispose: Boolean,
    onWalkFinished: (Int) -> Unit,
    height: Dp,
    onSelectBlock: (Int, PathBlock) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback = rememberKkugiPlayback()
    val walkStart = walkFrom?.takeIf { playback == KkugiPlayback.ANIMATED && it in content.path.indices }
    val finishWalk by rememberUpdatedState(onWalkFinished)
    LaunchedEffect(walkFrom, walkStart, walkTo) { if (walkFrom != null && walkStart == null) finishWalk(walkTo) }
    val description = GrowthHomeTexts.pathDescription(content)
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .background(GTheme.colors.sky)
                .semantics { contentDescription = description },
    ) {
        val base = waveBase(height)
        val kkugiWidth = kkugiWidth(height)
        val kkugiHeight = kkugiHeight(kkugiWidth)
        val path = content.path
        // 블럭이 적어 화면을 다 채우지 못해도 오늘 블럭이 같은 자리에 오도록 왼쪽 여백을 늘린다
        val todayCenter = maxWidth * TODAY_VIEWPORT_FRACTION
        val leftPadding = max(PATH_SIDE_PADDING, todayCenter - BLOCK_WIDTH / 2 - BLOCK_STEP * (path.size - 1))
        val rightPadding = max(maxWidth - todayCenter - BLOCK_WIDTH / 2, PATH_SIDE_PADDING)
        val trackWidth = leftPadding + BLOCK_STEP * (path.size - 1) + BLOCK_WIDTH + rightPadding
        val scroll = rememberScrollState()
        LaunchedEffect(path.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
        Box(modifier = Modifier.horizontalScroll(scroll).width(trackWidth).fillMaxHeight()) {
            path.forEachIndexed { index, block ->
                val top = gBlockTop(block.date, base)
                if (index < path.lastIndex) {
                    GrowthPathConnector(
                        endY = gBlockTop(path[index + 1].date, base) - top,
                        modifier =
                            Modifier
                                .offset(
                                    x = leftPadding + BLOCK_STEP * index + BLOCK_WIDTH,
                                    y =
                                        top + BLOCK_FACE_HEIGHT / 2 - 20.dp,
                                ).size(width = BLOCK_STEP - BLOCK_WIDTH, height = 40.dp),
                    )
                }
                GrowthPathBlock(
                    block = block,
                    onClick = { onSelectBlock(index, block) },
                    modifier = Modifier.offset(x = leftPadding + BLOCK_STEP * index, y = top),
                )
            }
            val kkugiX: (Int) -> Dp = { index -> leftPadding + BLOCK_STEP * index + (BLOCK_WIDTH - kkugiWidth) / 2 }
            val kkugiY: (Int) -> Dp = { index -> gBlockTop(path[index].date, base) + KKUGI_FOOT_INSET - kkugiHeight }
            if (walkStart == null) {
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
                // 자리는 바깥 Box가 잡고, 방향은 안쪽 그림만 뒤집는다. 좌우 반전을 자리 잡기와 같은 요소에 걸면
                // 반전이 이동까지 뒤집어 꾸기가 길 밖으로 날아간다(S15P31E101-548)
                Box(
                    Modifier
                        .offset {
                            val from = position.value.toInt().coerceIn(path.indices)
                            val to = (from + 1).coerceAtMost(path.lastIndex)
                            val fraction = position.value - from
                            val x = lerp(kkugiX(from), kkugiX(to), fraction)
                            val y = lerp(kkugiY(from), kkugiY(to), fraction)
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
    }
}

/** 기존 길의 날짜·판정·운동 표시와 입장 동작을 보존한다. */
@Composable
fun GGrowthHomeScreen(
    uiState: GrowthHomeUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
    onWalkFinished: () -> Unit = {},
    onCelebrationDismissed: () -> Unit = {},
    onNewsDismissed: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
    // 탭 루트로 열리면 null이다. 그때는 앱바에 뒤로가기를 두지 않는다(S15P31E101-654)
    onBack: (() -> Unit)? = null,
    topCard: @Composable (Modifier) -> Unit = {},
) {
    var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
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
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            // 앱바 제목에는 heading 표식을 두지 않는다. GAppBar의 Row에 걸면 뒤로가기 버튼까지 한 노드로 합쳐져
            // 화면 읽기 도구가 뒤로가기를 따로 누를 수 없다. 제목만 표시하려면 :designsystem을 고쳐야 한다
            GAppBar("성장 길", onBack = onBack)
            // 다른 기능이 성장 탭 위쪽에 꽂는 카드 자리(S15P31E101-461 D2). 무엇을 꽂을지는 :app이 정하고 growth는 내용을 모른다.
            // 감싸는 레이아웃 없이 바로 부른다. 카드가 아무것도 그리지 않으면 자식이 생기지 않아 간격도 늘지 않는다(리뷰 W2)
            topCard(Modifier.padding(horizontal = GTheme.spacing.gutter))
            val density = LocalDensity.current
            var belowHeight by remember { mutableStateOf<Dp?>(null) }
            var calloutHeight by remember { mutableStateOf(0.dp) }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val pathHeight = blockPathHeight(maxHeight, belowHeight?.plus(if (uiState.hasError) calloutHeight else 0.dp))
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    if (content == null) {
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
                    } else {
                        if (uiState.hasError) {
                            Box(Modifier.onSizeChanged { calloutHeight = with(density) { it.height.toDp() } }) {
                                GCallout("최신 기록을 불러오지 못해 이전 값을 보여 드려요. 새로고침으로 다시 확인해 주세요.")
                            }
                        }
                        GBlockPath(
                            content = content,
                            walkFrom = if (automaticWalk) uiState.walkFrom else selectionWalk?.from,
                            walkTo =
                                if (automaticWalk) {
                                    content.path.lastIndex
                                } else {
                                    (selectionWalk?.to ?: standingIndex).coerceIn(content.path.indices)
                                },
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
                            onSelectBlock = { index, block ->
                                selectedDate = block.date.toString()
                                if (!automaticWalk) {
                                    // 블럭을 값으로 찾지 않는다. indexOf가 못 찾으면 -1이 되고 coerceIn이 그걸 0으로 바꿔
                                    // 꾸기가 엉뚱한 칸으로 간다. 그린 자리의 번호를 그대로 받는다
                                    selectionWalk = SelectionWalk(from = standingIndex, to = index)
                                    replayAfterWalk = block.workout == WorkoutBlockMark.WEEKLY_GOAL
                                }
                            },
                        )
                        Column(
                            Modifier.onSizeChanged { belowHeight = with(density) { it.height.toDp() } }.padding(GTheme.spacing.gutter),
                            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                        ) {
                            content.path.firstOrNull { it.date.toString() == selectedDate }?.let {
                                GCallout(
                                    GrowthHomeTexts.blockDescription(it),
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                            ) {
                                GCard(
                                    Modifier
                                        .weight(1f)
                                        .clickable(role = Role.Button, onClick = onOpenDietStreak)
                                        .clearAndSetSemantics {
                                            role = Role.Button
                                            contentDescription =
                                                GrowthHomeTexts.cardDescription(
                                                    "식단 스트릭",
                                                    GrowthHomeTexts.dietStreakValue(content.dietStreakDays),
                                                )
                                        },
                                    color = GTheme.colors.primarySoft,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                                    ) {
                                        GFlame(Modifier.testTag("growth-diet-flame"), color = GTheme.colors.primary)
                                        GText("식단 스트릭", style = GTheme.typography.label)
                                    }
                                    GText(GrowthHomeTexts.dietStreakValue(content.dietStreakDays), style = GTheme.typography.streak)
                                    GText("자세히 보기 ›")
                                }
                                GCard(
                                    Modifier
                                        .weight(1f)
                                        .clickable(role = Role.Button, onClick = onOpenWorkoutStreak)
                                        .clearAndSetSemantics {
                                            role = Role.Button
                                            contentDescription =
                                                GrowthHomeTexts.cardDescription(
                                                    "운동 스트릭",
                                                    GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks),
                                                )
                                        },
                                    color = GTheme.colors.pinkSoft,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                                    ) {
                                        GIcon("dumb", null, Modifier.testTag("growth-workout-dumb"), tint = GTheme.colors.pink)
                                        GText("운동 스트릭", style = GTheme.typography.label)
                                    }
                                    GText(GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks), style = GTheme.typography.streak)
                                    GText("자세히 보기 ›")
                                }
                            }
                            // 목표 안내를 따로 읽을 수 있도록 카드 밖에 모은다.
                            Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
                                GText(
                                    GrowthHomeTexts.dietStreakCaption(content.dietStreakDays),
                                    style = GTheme.typography.caption,
                                    color = GTheme.colors.muted,
                                )
                                GText(
                                    GrowthHomeTexts.workoutStreakCaption(content.workoutStreakWeeks, content.workoutAchievedThisWeek),
                                    style = GTheme.typography.caption,
                                    color = GTheme.colors.muted,
                                )
                            }
                            uiState.news?.let { news ->
                                GNewsSection(news, onOpen = {
                                    onNewsDismissed()
                                    if (news.isWorkout) onOpenWorkoutStreak() else onOpenDietStreak()
                                })
                            }
                            if (content.badges.isNotEmpty()) {
                                GHomeBadgeSection(content.badges, onOpenBadges)
                            }
                            GButton(
                                if (uiState.hasError) "다시 시도" else "새로고침",
                                onRefresh,
                                Modifier.padding(GTheme.spacing.gutter),
                                enabled = !uiState.isLoading,
                            )
                        }
                    }
                }
            }
        }
        if (showCelebration) {
            // 다시 보기를 닫아도 자동 축하의 소비 기록에는 영향을 주지 않는다.
            val automatic = showAutomaticCelebration && !replayCelebration
            key(automatic) {
                GWeeklyCelebration(
                    weeks = checkNotNull(content).workoutStreakWeeks,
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

/** 스크롤 위치와 관계없이 축하가 본문 전체를 덮어야 하므로 스크롤 밖에 둔다. */
@Composable
private fun GWeeklyCelebration(
    weeks: Int,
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
            Modifier.padding(GTheme.spacing.gutter).verticalScroll(rememberScrollState()),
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

/** 새 소식의 제목과 소멸 안내를 보여 준다. 열면 해당 종류의 스트릭 상세로 이동한다. */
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

/** 한 줄에 놓는 뱃지 수. 뱃지 모음과 같게 둔다 */
private const val BADGES_PER_ROW = 4

/** 서버 목록 전체를 같은 너비로 보여 준다. 메달과 링크는 모두 뱃지 모음으로 이동한다. */
@Composable
private fun GHomeBadgeSection(
    badges: List<BadgeItem>,
    onOpenBadges: () -> Unit,
) {
    Column(
        Modifier.testTag("growth-badge-section"),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GText(
                BadgeTexts.sectionTitle(earnedCount(badges)),
                Modifier.weight(1f).semantics { heading() },
                style = GTheme.typography.section,
            )
            Row(
                Modifier
                    .defaultMinSize(minHeight = GTheme.spacing.touchTarget)
                    .clickable(onClick = onOpenBadges, role = Role.Button),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GText(BadgeTexts.SECTION_LINK, style = GTheme.typography.label, color = GTheme.colors.muted)
                GIcon("chev", null, Modifier.size(16.dp), tint = GTheme.colors.muted)
            }
        }
        // 서버가 주는 뱃지가 여덟 개라 한 줄에 다 놓으면 칸이 40dp가 된다. 옛 화면이 넷일 때의 너비를 지키려고 네 개씩 끊는다(리뷰 F1)
        badges.chunked(BADGES_PER_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                row.forEach { badge ->
                    Column(
                        Modifier.weight(1f).clickable(onClick = onOpenBadges),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
                    ) {
                        GBadgeMedal(badge, Modifier.testTag("growth-badge-${badge.code}"))
                        GText(BadgeTexts.label(badge), style = GTheme.typography.label, textAlign = TextAlign.Center)
                        GText(
                            BadgeTexts.status(badge),
                            style = GTheme.typography.caption,
                            color = GTheme.colors.muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                // 마지막 줄이 모자라면 빈 칸으로 채워 남은 뱃지가 넓어지지 않게 한다
                repeat(BADGES_PER_ROW - row.size) { Box(Modifier.weight(1f)) }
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
            repeat(2) {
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
