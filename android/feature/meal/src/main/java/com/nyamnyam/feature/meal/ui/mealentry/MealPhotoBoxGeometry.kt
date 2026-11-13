package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** 상자를 누르는 손가락이 빗나가도 받아 주는 거리(dp). 작은 상자를 정확히 누르기 어렵기 때문이다 */
internal const val BOX_TAP_SLACK_DP = 24f

/** 0~1 비율 상자를 사진 틀 좌표(px)로 옮긴다. 틀과 사진의 비율이 같아 `정규화 좌표 × 틀 크기`이다. 틀 밖으로 나간 부분은 자른다 */
internal fun normalizedBoxToFrame(
    bounds: Rect,
    frameWidth: Float,
    frameHeight: Float,
): Rect {
    val left = bounds.left.coerceIn(0f, 1f)
    val top = bounds.top.coerceIn(0f, 1f)
    val right = bounds.right.coerceIn(0f, 1f)
    val bottom = bounds.bottom.coerceIn(0f, 1f)
    return Rect(left * frameWidth, top * frameHeight, right * frameWidth, bottom * frameHeight)
}

/**
 * 누른 점 [point]에 해당하는 상자의 위치를 고른다. 점을 포함하는 상자가 있으면 그중 가장 작은 것(겹친 상자 속 작은 음식)이다.
 * 없으면 [slackPx] 안에서 가장 가까운 상자이고, 그것도 없으면 null이다. 넓이나 거리가 같으면 앞의 상자다.
 */
internal fun hitTestBox(
    boxes: List<Rect>,
    point: Offset,
    slackPx: Float,
): Int? {
    val containing = boxes.indices.filter { boxes[it].contains(point) }
    if (containing.isNotEmpty()) return containing.minBy { boxes[it].width * boxes[it].height }
    val nearest = boxes.indices.minByOrNull { distanceToBox(boxes[it], point) } ?: return null
    return nearest.takeIf { distanceToBox(boxes[it], point) <= slackPx }
}

private fun distanceToBox(
    box: Rect,
    point: Offset,
): Float {
    val dx = maxOf(box.left - point.x, 0f, point.x - box.right)
    val dy = maxOf(box.top - point.y, 0f, point.y - box.bottom)
    return kotlin.math.hypot(dx, dy)
}
