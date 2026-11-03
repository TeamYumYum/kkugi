package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.max
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import java.time.LocalDate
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

private fun gBlockTop(
    date: LocalDate,
    base: Dp,
): Dp = base + WAVE_AMPLITUDE * sin(date.toEpochDay() * WAVE_PHASE_PER_DAY).toFloat()

/**
 * 블럭 길. 가로로 스크롤되고, 처음에는 오늘 블럭이 화면 가로의 [TODAY_VIEWPORT_FRACTION]쯤에 오도록 끝까지 밀려 있다.
 * 움직이는 꾸기는 오늘 블럭 위에 선다. 날짜가 확인된 운동만 윗면의 덤벨로 표시한다(S15P31E101-300).
 * 날짜를 누르면 식단과 운동을 함께 설명한다. 운동 날짜가 없는 서버 응답은 날짜별 운동을 표시하지 않는다.
 *
 * [walkFrom]이 있으면 꾸기가 그 블럭에서 오늘 블럭까지 한 칸에 [WALK_MILLIS_PER_BLOCK]씩 걸어간 뒤 [onWalkFinished]를 부른다.
 * 기기 애니메이션 끔 설정이면 걷지 않고 바로 부른다(설계 결정 18). 걷는 도중 화면을 떠나도 부른다(R5).
 */
@Composable
private fun GBlockPath(
    content: GrowthHomeContent,
    walkFrom: Int?,
    onWalkFinished: () -> Unit,
    height: Dp,
    onSelectBlock: (PathBlock) -> Unit,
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
                    onClick = { onSelectBlock(block) },
                    modifier = Modifier.offset(x = leftPadding + BLOCK_STEP * index, y = top),
                )
            }
            val kkugiX: (Int) -> Dp = { index -> leftPadding + BLOCK_STEP * index + (BLOCK_WIDTH - kkugiWidth) / 2 }
            val kkugiY: (Int) -> Dp = { index -> gBlockTop(path[index].date, base) + KKUGI_FOOT_INSET - kkugiHeight }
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
    onBack: () -> Unit = {},
) {
    var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        modifier.fillMaxSize().background(GTheme.colors.background).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar("성장 길", onBack = onBack)
        val content = uiState.content
        if (content == null) {
            if (uiState.hasError) GText("성장 기록을 불러오지 못했어요") else GText("성장 기록을 불러오는 중이에요")
        } else {
            if (uiState.hasError) GCallout("최신 기록을 불러오지 못해 이전 값을 보여 드려요.")
            GBlockPath(content, uiState.walkFrom, onWalkFinished, 300.dp, { selectedDate = it.date.toString() })
            Column(
                Modifier.padding(horizontal = GTheme.spacing.gutter),
                verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
            ) {
                content.path.firstOrNull { it.date.toString() == selectedDate }?.let { GCallout(GrowthHomeTexts.blockDescription(it)) }
                GCard(Modifier.fillMaxWidth(), onClick = onOpenDietStreak, color = GTheme.colors.primarySoft) {
                    GText("식단 스트릭", style = GTheme.typography.label)
                    GText(GrowthHomeTexts.dietStreakValue(content.dietStreakDays), style = GTheme.typography.streak)
                    GText(GrowthHomeTexts.dietStreakCaption(content.dietStreakDays))
                    GText("자세히 보기 ›")
                }
                GCard(Modifier.fillMaxWidth(), onClick = onOpenWorkoutStreak, color = GTheme.colors.pinkSoft) {
                    GText("운동 스트릭", style = GTheme.typography.label)
                    GText(GrowthHomeTexts.workoutStreakValue(content.workoutStreakWeeks), style = GTheme.typography.streak)
                    GText(GrowthHomeTexts.workoutStreakCaption(content.workoutStreakWeeks, content.workoutAchievedThisWeek))
                    GText("자세히 보기 ›")
                }
                uiState.news?.let { news ->
                    GCard(Modifier.fillMaxWidth(), onClick = {
                        onNewsDismissed()
                        onOpenDietStreak()
                    }) {
                        GText(GrowthHomeTexts.newsTitle(news), style = GTheme.typography.section)
                        GText(GrowthHomeTexts.newsBody(news))
                    }
                }
                GButton("뱃지 모음", onOpenBadges, Modifier.fillMaxWidth())
            }
            if (uiState.celebrating && uiState.walkFrom == null) {
                DisposableEffect(Unit) { onDispose(onCelebrationDismissed) }
                GSheet(onDismiss = onCelebrationDismissed, title = GrowthHomeTexts.CELEBRATION_TITLE) {
                    CheeringKkugi(Modifier.size(180.dp))
                    GText(GrowthHomeTexts.celebrationSubtitle(content.workoutStreakWeeks))
                    GButton("좋아요", onCelebrationDismissed, Modifier.fillMaxWidth())
                }
            }
        }
        GButton(
            if (uiState.hasError) "다시 시도" else "새로고침",
            onRefresh,
            Modifier.padding(GTheme.spacing.gutter),
            enabled = !uiState.isLoading,
        )
    }
}
