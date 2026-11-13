package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/**
 * 사진 인식 탐지 하나. 음식 행과 같은 [number]로 이어진다.
 *
 * @property key 이 상자가 속한 음식 행의 키
 * @property bounds 사진 안 위치(0~1 비율)
 * @property active 음식 시트가 열려 있는 상자. 주 색으로 그린다
 */
internal data class MealPhotoDetection(
    val key: String,
    val number: Int,
    val label: String,
    val bounds: Rect,
    val active: Boolean = false,
)

internal const val PHOTO_BOX_TAG = "photo-box"
internal const val PHOTO_BOX_BADGE_TAG = "photo-box-badge"

private val BoxStroke = 2.dp
private val BadgeSize = 20.dp
private val BadgeTextSize = 12.sp

internal fun photoBoxDescription(detection: MealPhotoDetection) = "${detection.number}번 음식, ${detection.label}"

/**
 * 사진 틀 위에 겹쳐 탐지 상자와 번호 배지를 그린다. 틀과 같은 크기로 놓아 상자를 `정규화 좌표 × 틀 크기`에 그린다.
 * 누르면 겹친 상자 중 가장 작은 것, 빗나가면 [BOX_TAP_SLACK_DP] 안의 가장 가까운 것을 [onBoxClick]에 넘긴다.
 * 터치는 틀 전체에서 한 번에 받고, 상자마다 있는 의미 노드는 화면 읽기 도구가 같은 동작을 하게 한다.
 */
@Composable
internal fun MealPhotoBoxLayer(
    detections: List<MealPhotoDetection>,
    onBoxClick: (key: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val density = LocalDensity.current
    var frame by remember { mutableStateOf(IntSize.Zero) }
    val rects = detections.map { normalizedBoxToFrame(it.bounds, frame.width.toFloat(), frame.height.toFloat()) }
    val slackPx = with(density) { BOX_TAP_SLACK_DP.dp.toPx() }
    // pointerInput은 키가 바뀔 때만 다시 시작한다. 호출자가 저장 중에 막도록 바꾼 람다를 놓치지 않게 최신 것을 읽는다
    val currentOnBoxClick by rememberUpdatedState(onBoxClick)
    Box(
        modifier
            .onSizeChanged { frame = it }
            .pointerInput(detections, frame) {
                detectTapGestures { point ->
                    hitTestBox(rects, point, slackPx)?.let { currentOnBoxClick(detections[it].key) }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(BoxStroke.toPx())
            // 고른 상자가 다른 상자에 가리지 않게 마지막에 그린다
            detections.indices.sortedBy { detections[it].active }.forEach { index ->
                val rect = rects[index]
                drawRect(
                    color = if (detections[index].active) colors.primary else colors.outline,
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width, rect.height),
                    style = stroke,
                )
            }
        }
        detections.forEachIndexed { index, detection ->
            val rect = rects[index]
            Box(
                Modifier
                    .offset { IntOffset(rect.left.toInt(), rect.top.toInt()) }
                    .testTag(PHOTO_BOX_TAG)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = photoBoxDescription(detection)
                        selected = detection.active
                        onClick {
                            onBoxClick(detection.key)
                            true
                        }
                    },
            ) {
                MealBoxBadge(detection.number, detection.active, Modifier.testTag(PHOTO_BOX_BADGE_TAG))
            }
        }
    }
}

/** 상자와 음식 행을 잇는 번호. 고른 상자는 주 색, 나머지는 테두리 색 바탕이다 */
@Composable
internal fun MealBoxBadge(
    number: Int,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Box(
        modifier.size(BadgeSize).clip(CircleShape).background(if (active) colors.primary else colors.outline),
        contentAlignment = Alignment.Center,
    ) {
        GText(number.toString(), style = GTheme.typography.small.copy(fontSize = BadgeTextSize, fontWeight = FontWeight.Bold))
    }
}
