package com.nyamnyam.feature.home.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 시안 G H1·H2의 끌어올리는 오늘 요약 시트(`.gsh`). 접히면 손잡이와 머리줄만 보이고, 펼치면 [content] 카드가 나온다(S15P31E101-601 D5).
 * 머리줄을 누르거나 30dp 넘게 끌면 여닫는다. 접힌 동안에는 카드를 그리지 않아 화면 낭독기가 가려진 카드를 읽지 않는다.
 *
 * @param collapsedOffset 접혔을 때 시트를 아래로 내리는 거리(px). 펼치면 0이다
 * @param onPeekHeight 접혔을 때 보일 높이(손잡이와 머리줄, px)를 알린다. 화면이 시트 높이를 정할 때 쓴다
 */
@Composable
internal fun GHomeSummarySheet(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    collapsedOffset: Float,
    onPeekHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(if (expanded) 0f else collapsedOffset) }
    var dragging by remember { mutableStateOf(false) }
    var dragStart by remember { mutableFloatStateOf(0f) }
    var settledExpanded by remember { mutableStateOf(expanded) }
    val threshold = with(LocalDensity.current) { DRAG_THRESHOLD.toPx() }
    // 열림이 바뀔 때만 움직인다. 배너가 생기거나 글자가 커져 높이만 바뀌면 바로 맞춘다(리뷰 F1)
    LaunchedEffect(expanded, collapsedOffset) {
        if (dragging) return@LaunchedEffect
        val target = if (expanded) 0f else collapsedOffset
        if (expanded != settledExpanded) {
            settledExpanded = expanded
            offset.animateTo(target, SHEET_SPEC)
        } else {
            offset.snapTo(target)
        }
    }
    // 접혀 멈춘 동안에는 카드를 그리지 않는다. 높이만 바뀌는 프레임에 카드가 잠깐 보이지 않게 위치 대신 상태로 정한다
    val showCards = expanded || dragging || offset.isRunning
    val shape = RoundedCornerShape(topStart = SHEET_RADIUS, topEnd = SHEET_RADIUS)
    Column(
        modifier
            .offset { IntOffset(0, offset.value.roundToInt()) }
            .shadow(SHEET_ELEVATION, shape)
            .background(GTheme.colors.background, shape)
            .padding(horizontal = GTheme.spacing.medium),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { onPeekHeight(it.height) }
                .draggable(
                    orientation = Orientation.Vertical,
                    state =
                        rememberDraggableState { delta ->
                            scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, collapsedOffset)) }
                        },
                    onDragStarted = {
                        dragging = true
                        dragStart = offset.value
                    },
                    onDragStopped = { velocity ->
                        val moved = offset.value - dragStart
                        val next =
                            when {
                                moved < -threshold || velocity < -FLING_VELOCITY -> true
                                moved > threshold || velocity > FLING_VELOCITY -> false
                                else -> expanded
                            }
                        dragging = false
                        settledExpanded = next
                        onExpandedChange(next)
                        offset.animateTo(if (next) 0f else collapsedOffset, SHEET_SPEC)
                    },
                ),
        ) {
            Box(
                Modifier
                    .padding(top = GTheme.spacing.small, bottom = GTheme.spacing.tiny)
                    .align(Alignment.CenterHorizontally)
                    .size(GRIP_WIDTH, GRIP_HEIGHT)
                    .background(GTheme.colors.disabled.copy(alpha = .6f), CircleShape),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    HomeTexts.SUMMARY_TITLE,
                    Modifier
                        .weight(1f)
                        .heightIn(min = GTheme.spacing.touchTarget)
                        .clickable(onClickLabel = if (expanded) HomeTexts.SUMMARY_COLLAPSE else HomeTexts.SUMMARY_EXPAND) {
                            onExpandedChange(!expanded)
                        }.semantics {
                            role = Role.Button
                            stateDescription = if (expanded) HomeTexts.SUMMARY_EXPANDED else HomeTexts.SUMMARY_COLLAPSED
                        }.padding(vertical = GTheme.spacing.gap),
                    style = GTheme.typography.section,
                )
            }
        }
        if (showCards) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = GTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(CARD_GAP),
                content = content,
            )
        }
    }
}

private val SHEET_RADIUS = 24.dp
private val SHEET_ELEVATION = 12.dp
private val GRIP_WIDTH = 40.dp
private val GRIP_HEIGHT = 5.dp
private val DRAG_THRESHOLD = 30.dp
private const val FLING_VELOCITY = 1200f
private val CARD_GAP = 9.dp
private val SHEET_SPEC = tween<Float>(350, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))

/** 펼친 시트가 덮지 않고 남겨 둘 장면 위쪽 높이의 최소값. 시트가 화면 전체를 덮지 않게 한다 */
internal val SHEET_MIN_TOP = 96.dp

/** 접힌 시트 높이를 아직 재지 못했을 때 쓰는 값 */
internal val SHEET_DEFAULT_PEEK = 72.dp
