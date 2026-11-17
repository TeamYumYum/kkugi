package com.nyamnyam.designsystem.g

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D
import com.nyamnyam.core.designsystem.KkugiGTypeTokens as T

/** 가운데 줄에 가장 가까운 항목. 위아래 여백을 (높이 − 항목) / 2로 두므로 항목 위치가 0이면 가운데다 */
private fun LazyListState.centerItemIndex(): Int? = layoutInfo.visibleItemsInfo.minByOrNull { abs(it.offset) }?.index

/**
 * `swheel()` + `.r2 .inbox`: 세로로 굴려 고르는 숫자 휠. 높이 104, 항목 46, 가운데 28sp 700, 위아래 이웃은 400·0.76배·0.53 투명도이고
 * 휠 위아래는 `mask-image`처럼 0.3까지 흐려진다. 숫자는 오른쪽 맞춤이다(`justify-content:flex-end`). 폭은 호출자가 정한다(`cw()`, 예: 72).
 * 다만 가장 긴 값이 잘리지 않도록 그 값의 폭보다 좁아지지 않는다. 글자 크기 설정으로 숫자 줄이 46보다 높아지면 항목과 휠 높이도
 * 같은 비율로 커진다. 손을 떼면 가장 가까운 값에 맞춰 멈추고, 멈춘 뒤 [onSelectedIndexChange]를 부른다. [values]는 위에서 아래로 커지는 순서다.
 * 바깥에서 [selectedIndex]가 바뀌면 그 값으로 굴러간다. [values] 목록 자체가 바뀌면(단위 변경 등) 굴리지 않고 바로 옮긴다.
 *
 * [onDirectInput]을 주면 가운데 숫자를 눌러 숫자 키보드로 직접 적는다(W5 "숫자를 눌러 입력"). 키보드의 완료를 누르거나 초점이 빠지면
 * 적은 문자열을 넘긴다. 키보드를 닫은 뒤 뒤로 가기를 누르면 입력을 취소하고 휠로 돌아간다. 입력 중인 값은 화면 회전에도 남는다.
 * 값 해석과 범위 판단은 호출자가 하고, 결과를 [selectedIndex]나 [values]로 돌려준다.
 * [directInputFilter]는 직접 입력에서 치는 글자마다 받을 글자만 남긴다. 기본은 거르지 않는다.
 *
 * [viewportHeight]는 글자 크기 1배일 때 휠 창의 높이다. 기본은 `.r2 .inbox`의 104이고, 위아래 이웃 값을 온전히 보이려면 세 줄인 138(`.whl`)을 준다.
 * [minWidthFromNeighbors]가 참이면 최소 폭을 목록 전체의 가장 긴 값 대신 가운데 값과 위아래 이웃 값으로 잰다(시안 `cw()`). 굴리는 중에도 가운데에 온 값으로 다시 잰다. 짧은 값이 넓은 칸 오른쪽에 붙어 보이지 않게 한다.
 *
 * 보조기술은 휠을 한 덩어리로 읽는다. [contentDescription]과 현재 값(`값+단위`)을 읽고, 범위 조절(위·아래 쓸기)과
 * "올리기"·"내리기" 작업으로 한 칸씩 바꾼다.
 */
@Composable
fun GWheelPicker(
    values: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    unit: String = "",
    onDirectInput: ((String) -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Decimal,
    directInputFilter: (String) -> String = { it },
    increaseLabel: String = "올리기",
    decreaseLabel: String = "내리기",
    directInputLabel: String = "직접 입력",
    viewportHeight: Dp = D.WHEEL_HEIGHT.dp,
    minWidthFromNeighbors: Boolean = false,
) {
    require(values.isNotEmpty()) { "GWheelPicker requires at least one value" }
    val index = selectedIndex.coerceIn(values.indices)
    val last = values.lastIndex
    val currentIndex by rememberUpdatedState(index)
    val currentOnChange by rememberUpdatedState(onSelectedIndexChange)
    val reduced = rememberGReducedMotion()
    val state = rememberLazyListState(initialFirstVisibleItemIndex = index)
    val center by remember(state) { derivedStateOf { state.centerItemIndex() ?: currentIndex } }
    var editing by rememberSaveable { mutableStateOf(false) }
    val directInput = if (editing) onDirectInput else null

    // 손으로 굴리다 멈추면 고른 값을 알린다
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { scrolling ->
            val settled = state.centerItemIndex()
            if (!scrolling && settled != null && settled != currentIndex) currentOnChange(settled)
        }
    }
    // 바깥에서 값이 바뀌면(보조기술 작업, 직접 입력) 그 값으로 굴린다. 목록이 바뀌었으면 같은 값이라도 인덱스가 크게 달라지므로 바로 옮긴다
    var shownValues by remember { mutableStateOf(values) }
    LaunchedEffect(index, values) {
        val listChanged = shownValues != values
        shownValues = values
        if (!state.isScrollInProgress && state.centerItemIndex() != index) {
            if (reduced || listChanged) state.scrollToItem(index) else state.animateScrollToItem(index)
        }
    }

    val style = gTextStyle(T.WHEEL.toFloat(), FontWeight.Bold).gNum()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // 가장 긴 값을 재어 최소 폭과 항목 높이를 정한다. 글자 크기 설정(fontScale)이 커지면 함께 커진다.
    // 이웃 값으로 잴 때는 굴리는 중 가운데에 온 값을 기준으로 해, 한 번에 59 -> 117처럼 자릿수가 늘어도 잘리지 않는다
    val around = if (minWidthFromNeighbors) center.coerceIn(values.indices) else -1
    val (minWidth, itemHeight) =
        remember(values, style, density, around) {
            val measured =
                if (minWidthFromNeighbors) {
                    values.subList((around - 1).coerceAtLeast(0), (around + 1).coerceAtMost(last) + 1)
                } else {
                    val longest = values.maxOf { it.length }
                    values.filter { it.length == longest }.take(MEASURE_LIMIT)
                }
            val sizes = measured.map { measurer.measure(it, style, softWrap = false).size }
            with(density) {
                val width = sizes.maxOf { it.width }.toDp() + D.WHEEL_PADDING_END.dp
                val height = maxOf(D.WHEEL_ITEM_HEIGHT.dp, sizes.maxOf { it.height }.toDp())
                width to height
            }
        }
    val height = viewportHeight * (itemHeight / D.WHEEL_ITEM_HEIGHT.dp)
    val fade = Color.Black.copy(alpha = D.WHEEL_FADE_ALPHA)
    Box(
        // 최소 폭을 호출자의 폭보다 바깥에 두어, 호출자의 폭이 좁으면 최소 폭이 이긴다
        Modifier
            .widthIn(min = minWidth)
            .then(modifier)
            .height(height)
            .then(
                if (directInput != null) {
                    // 입력 중에는 입력칸이 스스로 보조기술 초점을 받는다
                    Modifier
                } else {
                    Modifier.semantics(mergeDescendants = true) {
                        this.contentDescription = contentDescription
                        stateDescription = values[index] + unit
                        progressBarRangeInfo =
                            ProgressBarRangeInfo(index.toFloat(), 0f..last.toFloat(), steps = (last - 1).coerceAtLeast(0))
                        // 보조기술의 증분은 값이 적으면 한 칸보다 작다. 방향만 보고 한 칸씩 옮긴다
                        setProgress { target ->
                            val next =
                                when {
                                    target > index -> (index + 1).coerceAtMost(last)
                                    target < index -> (index - 1).coerceAtLeast(0)
                                    else -> index
                                }
                            if (next != index) onSelectedIndexChange(next)
                            next != index
                        }
                        customActions =
                            buildList {
                                if (index < last) {
                                    add(
                                        CustomAccessibilityAction(increaseLabel) {
                                            onSelectedIndexChange(index + 1)
                                            true
                                        },
                                    )
                                }
                                if (index > 0) {
                                    add(
                                        CustomAccessibilityAction(decreaseLabel) {
                                            onSelectedIndexChange(index - 1)
                                            true
                                        },
                                    )
                                }
                            }
                        if (onDirectInput != null) {
                            onClick(directInputLabel) {
                                editing = true
                                true
                            }
                        }
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (directInput != null) {
            GWheelInput(
                initial = values[index],
                style = style,
                height = itemHeight,
                keyboardType = keyboardType,
                filter = directInputFilter,
                contentDescription = contentDescription,
                directInputLabel = directInputLabel,
                onCancel = { editing = false },
            ) { text ->
                editing = false
                directInput(text)
            }
        } else {
            LazyColumn(
                state = state,
                flingBehavior = rememberSnapFlingBehavior(state),
                contentPadding = PaddingValues(vertical = (height - itemHeight) / 2),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(height)
                        .clearAndSetSemantics { }
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.verticalGradient(
                                    0f to fade,
                                    D.WHEEL_FADE_START to Color.Black,
                                    D.WHEEL_FADE_END to Color.Black,
                                    1f to fade,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
            ) {
                items(values.size) { i ->
                    val isCenter = i == center
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .graphicsLayer {
                                val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
                                val fraction = if (info == null) 1f else (abs(info.offset).toFloat() / info.size).coerceIn(0f, 1f)
                                val scale = lerp(1f, D.WHEEL_SIDE_SCALE, fraction)
                                scaleX = scale
                                scaleY = scale
                                alpha = lerp(1f, D.WHEEL_SIDE_ALPHA, fraction)
                                transformOrigin = TransformOrigin(1f, 0.5f)
                            }.then(
                                if (isCenter && onDirectInput != null) {
                                    Modifier.clickable(onClickLabel = directInputLabel) { editing = true }
                                } else {
                                    Modifier
                                },
                            ).padding(end = D.WHEEL_PADDING_END.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Text(
                            values[i],
                            style = style.copy(fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Normal),
                            color = GTheme.colors.text,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** 최소 폭을 잴 때 가장 긴 길이의 값 중 앞에서 이만큼만 잰다. 숫자는 고정폭(`tnum`)이라 더 잴 필요가 없다 */
private const val MEASURE_LIMIT = 8

/**
 * 휠 가운데 자리에 여는 숫자 입력칸. 처음 값을 모두 골라 두어 바로 덮어 적는다. 적던 값은 구성 변경에도 남는다.
 * 뒤로 가기는 [onCancel]로 입력을 버린다. 키보드가 열려 있으면 시스템이 먼저 키보드를 닫으므로, 두 번째 뒤로 가기가 취소다.
 */
@Composable
private fun GWheelInput(
    initial: String,
    style: TextStyle,
    height: Dp,
    keyboardType: KeyboardType,
    filter: (String) -> String,
    contentDescription: String,
    directInputLabel: String,
    onCancel: () -> Unit,
    onCommit: (String) -> Unit,
) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    var finished by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val commit = {
        if (!finished) {
            finished = true
            onCommit(value.text.trim())
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        value = value,
        onValueChange = { next ->
            val clean = filter(next.text)
            // 걸러 낸 글자가 있으면 커서를 끝에 둔다. 걸러지기 전의 자리는 맞지 않는다
            value = if (clean == next.text) next else TextFieldValue(clean, TextRange(clean.length))
        },
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(D.WHEEL_INPUT_RADIUS.dp))
                .background(GTheme.colors.neutral)
                .focusRequester(focus)
                .onFocusChanged {
                    if (focused && !it.isFocused) commit()
                    focused = it.isFocused
                }.onPreviewKeyEvent { event ->
                    if (event.key != Key.Back) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyUp && !finished) {
                        finished = true
                        onCancel()
                    }
                    true
                }.semantics { this.contentDescription = "$contentDescription $directInputLabel" },
        textStyle = style.copy(color = GTheme.colors.text, textAlign = TextAlign.End),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
        cursorBrush = SolidColor(GTheme.colors.primaryInk),
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = D.WHEEL_PADDING_END.dp), contentAlignment = Alignment.CenterEnd) { inner() }
        },
    )
}

/**
 * `.r2seg`: 높이 34 나눔 단추. 칸은 좌우 8, 12px 500 회색 글자이고 고른 칸은 진한 600 글자다(색 0.2초 전환).
 * 고른 칸 뒤의 회색 칸(`.r2pill`, 위 3·높이 28·모서리 9·#F0F2F5)이 0.32초 cubic-bezier(.3,.9,.3,1.15)로 미끄러진다.
 * 기기의 애니메이션 끄기 설정이면 바로 옮긴다. 시안의 `margin:0 -8px 0 auto`처럼 붙이는 위치는 호출자가 정한다.
 */
@Composable
fun <T> GSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
) {
    val colors = GTheme.colors
    val reduced = rememberGReducedMotion()
    val bounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val target = bounds[options.indexOf(selected)]
    val x = remember { Animatable(0f) }
    val width = remember { Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (!placed || reduced) {
            x.snapTo(target.first)
            width.snapTo(target.second)
            placed = true
        } else {
            val spec =
                tween<Float>(
                    D.SEGMENT_DURATION_MS,
                    easing = CubicBezierEasing(D.SEGMENT_EASING_X1, D.SEGMENT_EASING_Y1, D.SEGMENT_EASING_X2, D.SEGMENT_EASING_Y2),
                )
            launch { x.animateTo(target.first, spec) }
            width.animateTo(target.second, spec)
        }
    }
    val pill = colors.neutral
    Row(
        modifier
            .height(D.SEGMENT_HEIGHT.dp)
            .selectableGroup()
            .drawBehind {
                if (placed) {
                    drawRoundRect(
                        pill,
                        topLeft = Offset(x.value, D.SEGMENT_PILL_TOP.dp.toPx()),
                        size = Size(width.value, D.SEGMENT_PILL_HEIGHT.dp.toPx()),
                        cornerRadius = CornerRadius(D.SEGMENT_PILL_RADIUS.dp.toPx()),
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { i, option ->
            val on = option == selected
            val color by animateColorAsState(
                if (on) colors.text else colors.muted,
                if (reduced) snap() else tween(D.SEGMENT_COLOR_DURATION_MS),
                label = "segment",
            )
            Box(
                Modifier
                    .height(D.SEGMENT_HEIGHT.dp)
                    .onPlaced { bounds[i] = it.positionInParent().x to it.size.width.toFloat() }
                    .clip(RoundedCornerShape(D.SEGMENT_PILL_RADIUS.dp))
                    .selectable(selected = on, role = Role.RadioButton, onClick = { if (!on) onSelect(option) })
                    .padding(horizontal = D.SEGMENT_PADDING_H.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = gTextStyle(T.SEGMENT.toFloat(), if (on) FontWeight.SemiBold else FontWeight.Medium),
                    color = color,
                    maxLines = 1,
                )
            }
        }
    }
}
