package com.nyamnyam.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiTheme
import kotlin.math.roundToInt

private const val MIN_OPTIONS = 2
private const val MAX_OPTIONS = 4

/**
 * 꾸기 분할 버튼. 2~4개 중 하나를 고를 때 쓴다(성별, 운동 경험, 일주일 운동 횟수). 예:
 * `KkugiSegmentedButton(listOf("2회", "3회", "4회", "5회+"), selectedIndex = index, onSelect = { index = it })`
 *
 * - 부모 너비를 채우고 칸 너비는 모두 같다. 칸 너비가 규격 최소(86dp)보다 좁아도 균등 분할을 지킨다.
 * - 선택 표시(흰 알약)가 칸 사이를 200ms 동안 미끄러진다. 누르면 칸 모양은 그대로이고 안쪽 글자만 작아진다.
 * - [selectedIndex]가 null이면 아직 고르지 않은 상태다. 표시기를 그리지 않고, 첫 선택은 미끄러지지 않고 그 칸에 바로 나타난다.
 * - 선택지는 2~4개여야 하고 [selectedIndex]는 null이거나 그 범위 안이어야 한다.
 * - [enabled]가 false이면 글자가 흐려지고 눌리지 않는다.
 */
@Composable
fun KkugiSegmentedButton(
    options: List<String>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    require(options.size in MIN_OPTIONS..MAX_OPTIONS) { "분할 버튼의 선택지는 2~4개여야 한다: ${options.size}개" }
    require(isValidSegmentIndex(selectedIndex, options.size)) { "선택 위치가 선택지 범위를 벗어났다: $selectedIndex" }
    val colors = KkugiTheme.colors
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.bgNeutralWeakAlpha, CircleShape)
                .padding(4.dp)
                .selectableGroup(),
    ) {
        // 표시기. 칸 하나 너비로 줄여 칸 번호만큼 옆으로 민다. 위치는 배치 단계에서만 읽어 움직이는 동안 다시 짜지 않는다.
        // 선택 없음이면 애니메이션 상태째 빠지므로, 첫 선택에서 새로 만들어진 상태는 목표 칸에서 시작한다
        if (selectedIndex != null) {
            val indicatorPosition =
                animateFloatAsState(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = tween(KkugiMotion.D4, easing = KkugiMotion.easing),
                    label = "segmentedIndicator",
                )
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .segmentIndicator(count = options.size, position = { indicatorPosition.value })
                        .background(if (enabled) colors.bgLayerDefault else colors.bgDisabled, CircleShape)
                        .border(1.dp, colors.strokeNeutralMuted, CircleShape),
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedItem(
                    text = option,
                    selected = index == selectedIndex,
                    enabled = enabled,
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** [index]가 null(선택 없음)이거나 칸 [count]개 범위 안이면 참이다. */
internal fun isValidSegmentIndex(
    index: Int?,
    count: Int,
): Boolean = index == null || index in 0 until count

/** 칸 하나. 눌림 배경과 테두리는 칸 모양 그대로 깔리고, 눌림 크기 변화는 안쪽 글자에만 준다(규격 10). */
@Composable
private fun SegmentedItem(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // 선택 칸은 표시기(흰색) 위에 gray-100, 미선택 칸은 트랙 위에 neutral-weak-pressed를 깐다. 안 눌렸을 땐 같은 색의 투명으로 둔다
    val pressedBackground = if (selected) colors.paletteGray100 else colors.bgNeutralWeakPressed
    val background by animateColorAsState(
        targetValue = if (pressed) pressedBackground else pressedBackground.copy(alpha = 0f),
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "segmentBackground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (pressed) colors.strokeNeutralMuted else colors.strokeNeutralMuted.copy(alpha = 0f),
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "segmentBorder",
    )
    val textColor by animateColorAsState(
        targetValue =
            when {
                !enabled -> colors.fgDisabled
                selected -> colors.fgNeutral
                else -> colors.fgNeutralSubtle
            },
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "segmentText",
    )
    Box(
        modifier =
            modifier
                .defaultMinSize(minHeight = 34.dp)
                .focusRing(interactionSource, CircleShape)
                .clip(CircleShape)
                .background(background, CircleShape)
                .border(1.dp, borderColor, CircleShape)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        // 칸이 규격 최소(86dp)보다 좁아도 글자가 말줄임되지 않도록 안쪽 여백 안으로 넘치게 둔다
        Text(
            text = text,
            modifier =
                Modifier
                    .pressScale(interactionSource, enabled)
                    .padding(horizontal = 24.dp, vertical = 6.dp)
                    .wrapContentWidth(unbounded = true),
            color = textColor,
            style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 표시기의 크기와 위치를 정한다. 부모(칸 줄 전체)를 [count]로 나눈 너비로 줄이고, [position] 번째 칸 자리에 둔다.
 * [position]은 소수일 수 있어 칸 사이를 지나는 동안에도 부드럽게 움직인다. 오른쪽에서 왼쪽으로 읽는 언어에서는 방향이 뒤집힌다.
 */
private fun Modifier.segmentIndicator(
    count: Int,
    position: () -> Float,
): Modifier =
    layout { measurable, constraints ->
        val itemWidth = constraints.maxWidth / count.toFloat()
        val placeable = measurable.measure(Constraints.fixed(itemWidth.roundToInt(), constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeRelative(x = (position() * itemWidth).roundToInt(), y = 0)
        }
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiSegmentedButtonPreview() {
    KkugiTheme {
        var gender by remember { mutableIntStateOf(0) }
        var count by remember { mutableIntStateOf(1) }
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            KkugiSegmentedButton(
                options = listOf("남성", "여성"),
                selectedIndex = gender,
                onSelect = { gender = it },
            )
            KkugiSegmentedButton(
                options = listOf("처음", "가끔", "꾸준히"),
                selectedIndex = 1,
                onSelect = {},
            )
            KkugiSegmentedButton(
                options = listOf("2회", "3회", "4회", "5회+"),
                selectedIndex = count,
                onSelect = { count = it },
            )
            KkugiSegmentedButton(
                options = listOf("30분", "45분", "60분+"),
                selectedIndex = 1,
                onSelect = {},
                enabled = false,
            )
        }
    }
}
