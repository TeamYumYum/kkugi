package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiColors
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme
import kotlinx.coroutines.delay

/** 스낵바 최대 너비(규격 7). 태블릿처럼 넓은 화면에서도 이 너비를 넘지 않는다 */
private val SNACKBAR_MAX_WIDTH = 464.dp

/** 스낵바 최소 높이(규격 7). 이 높이가 액션의 터치 높이와 같다 */
private val SNACKBAR_MIN_HEIGHT = 44.dp

/** 스낵바 바깥 안쪽 여백(규격 7 루트 padding) */
private val SNACKBAR_PADDING = 10.dp

/** 글자 묶음의 좌우 여백(규격 7 content padding). 왼쪽 가장자리에서 글자까지는 이 값과 [SNACKBAR_PADDING]이 더해진 16dp다 */
private val SNACKBAR_CONTENT_PADDING = 6.dp

/** 메시지와 액션 글자 사이 간격(규격 7) */
private val SNACKBAR_MESSAGE_ACTION_GAP = 10.dp

/** 액션의 좌우 터치 확장(규격 7). 화면에 보이는 간격은 그대로 두고 누르는 영역만 이만큼 넓힌다 */
private val SNACKBAR_ACTION_TOUCH_PADDING = 8.dp

/** 앞 아이콘 칸 크기(규격 7). 아이콘은 24dp 칸에 그리고 오른쪽에 2dp를 띄운다 */
private val SNACKBAR_ICON_SIZE = 24.dp

/** 아이콘 칸 오른쪽 간격(규격 7) */
private val SNACKBAR_ICON_GAP = 2.dp

/** 퇴장 때 줄어드는 크기이자 등장 때 시작하는 크기(규격 7) */
private const val SNACKBAR_SCALE = 0.8f

/** 메시지 어조(규격 7 prefix 아이콘). 폰 화면 설계에서 쓴 것은 아이콘 없는 [Default] 하나다. */
enum class KkugiSnackbarTone {
    /** 기본. 아이콘이 없다(오프라인 보관 안내 등) */
    Default,

    /** 저장·완료 결과. 초록 체크 아이콘 */
    Positive,

    /** 실패·오류. 빨간 느낌표 아이콘 */
    Critical,
}

/**
 * 꾸기 스낵바 한 장. 예: `KkugiSnackbar("사진을 보관했어요. 연결되면 자동으로 저장해요", actionLabel = "확인", onAction = { })`
 * 너비는 놓인 자리를 채우되 464dp를 넘지 않는다. 화면에서는 [KkugiSnackbarHost]로 띄운다.
 * [actionLabel]과 [onAction]이 둘 다 있을 때만 오른쪽 액션이 나온다. 액션 글자는 어두운 면 위에서 대비가 더 좋은 원색 주황(`bgBrandSolid`)이다.
 * 나타날 때 스크린 리더가 메시지를 읽도록 liveRegion을 정중한(polite) 모드로 둔다.
 */
@Composable
fun KkugiSnackbar(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    tone: KkugiSnackbarTone = KkugiSnackbarTone.Default,
) {
    val colors = KkugiTheme.colors
    val hasAction = actionLabel != null && onAction != null
    // 액션이 있으면 글자 오른쪽 가장자리가 16dp에 닿도록, 터치 확장 8dp만큼 바깥 여백과 메시지 간격을 줄인다
    val endPadding = if (hasAction) SNACKBAR_PADDING + SNACKBAR_CONTENT_PADDING - SNACKBAR_ACTION_TOUCH_PADDING else SNACKBAR_PADDING
    val messageEndPadding = if (hasAction) SNACKBAR_MESSAGE_ACTION_GAP - SNACKBAR_ACTION_TOUCH_PADDING else SNACKBAR_CONTENT_PADDING
    Row(
        modifier =
            modifier
                .widthIn(max = SNACKBAR_MAX_WIDTH)
                .fillMaxWidth()
                .heightIn(min = SNACKBAR_MIN_HEIGHT)
                .clip(RoundedCornerShape(KkugiRadius.r2))
                .background(colors.bgNeutralSolid)
                .padding(start = SNACKBAR_PADDING, end = endPadding)
                .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tone.icon()?.let { icon ->
            KkugiIcon(icon = icon, contentDescription = null, size = SNACKBAR_ICON_SIZE, tint = tone.iconColor(colors))
            Spacer(modifier = Modifier.width(SNACKBAR_ICON_GAP))
        }
        Text(
            text = message,
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = SNACKBAR_CONTENT_PADDING, top = SNACKBAR_PADDING, end = messageEndPadding, bottom = SNACKBAR_PADDING),
            style = KkugiTheme.typography.t4,
            color = colors.staticWhite,
        )
        if (actionLabel != null && onAction != null) {
            SnackbarAction(label = actionLabel, onClick = onAction)
        }
    }
}

/**
 * 오른쪽 액션 글자. 배경은 없고, 누르는 영역은 높이 44dp에 글자 좌우 8dp를 더한 크기다(규격 7).
 * 포커스 링은 SEED snackbar 액션처럼 안쪽 링이다(규격 18).
 */
@Composable
private fun SnackbarAction(
    label: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(KkugiRadius.r1)
    Box(
        modifier =
            Modifier
                .pressScale(interactionSource)
                .heightIn(min = SNACKBAR_MIN_HEIGHT)
                .snackbarActionFocusRing(interactionSource, shape)
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = SNACKBAR_ACTION_TOUCH_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Bold),
            color = KkugiTheme.colors.bgBrandSolid,
            maxLines = 1,
        )
    }
}

/**
 * 호스트가 [SnackbarHostState.showSnackbar]로 받은 스낵바를 꾸기 모양으로 그린다.
 *
 * 놓는 자리는 부르는 쪽이 정한다. 탭 화면에서는 탭 바(54dp) 위 22dp를 띄우고 좌우 8dp 여백을 준다. 앱 루트가 시스템 바 여백을 이미 빼므로 아래 여백은 76dp다.
 * ```
 * Box(Modifier.fillMaxSize()) {
 *     // 화면 내용 ...
 *     KkugiSnackbarHost(
 *         hostState = snackbarHostState,
 *         modifier = Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = 76.dp),
 *     )
 * }
 * ```
 *
 * 띄우는 쪽에서는 `hostState.showSnackbar(...)`를 부른다. 기본 표시 시간은 Compose의 [SnackbarDuration]을 따른다.
 * 메시지만 있으면 `Short`(4초)이고, 액션 글자가 있으면 `Indefinite`라서 사용자가 누르기 전까지 남는다.
 * 어조(아이콘)나 시간을 정하려면 [KkugiSnackbarVisuals]를 넘긴다.
 *
 * 등장은 0.8배에서 1배로 커지며 나타나고(150ms, enter 곡선), 퇴장은 0.8배로 줄며 사라진다(100ms, exit 곡선)(규격 7).
 */
@Composable
fun KkugiSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val currentData = hostState.currentSnackbarData
    val accessibilityManager = LocalAccessibilityManager.current
    LaunchedEffect(currentData) {
        if (currentData != null) {
            delay(currentData.visuals.duration.timeoutMillis(currentData.visuals.actionLabel != null, accessibilityManager))
            currentData.dismiss()
        }
    }
    // 퇴장 애니메이션이 도는 100ms 동안에도 내용을 그려야 하므로 마지막으로 받은 데이터를 기억한다
    val holder = remember { SnackbarDataHolder() }
    if (currentData != null) holder.data = currentData
    val displayed = holder.data
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = currentData != null,
            enter =
                fadeIn(animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.enter)) +
                    scaleIn(animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.enter), initialScale = SNACKBAR_SCALE),
            exit =
                fadeOut(animationSpec = tween(KkugiMotion.D2, easing = KkugiMotion.exit)) +
                    scaleOut(animationSpec = tween(KkugiMotion.D2, easing = KkugiMotion.exit), targetScale = SNACKBAR_SCALE),
        ) {
            if (displayed != null) {
                KkugiSnackbar(
                    message = displayed.visuals.message,
                    modifier =
                        Modifier.semantics {
                            // 스크린 리더 사용자가 스낵바를 치울 수 있게 한다
                            dismiss {
                                displayed.dismiss()
                                true
                            }
                        },
                    actionLabel = displayed.visuals.actionLabel,
                    onAction = { displayed.performAction() },
                    tone = (displayed.visuals as? KkugiSnackbarVisuals)?.tone ?: KkugiSnackbarTone.Default,
                )
            }
        }
    }
}

/**
 * 어조까지 담은 스낵바 내용. `hostState.showSnackbar(KkugiSnackbarVisuals("저장했어요", tone = KkugiSnackbarTone.Positive))`처럼 쓴다.
 * 기본 표시 시간은 `Short`(4초)다. 액션 글자를 두면서 오래 남기려면 [duration]에 `Long`이나 `Indefinite`를 준다.
 * 규격 7에 닫기 버튼이 없어서 [withDismissAction]은 항상 false다.
 */
data class KkugiSnackbarVisuals(
    override val message: String,
    override val actionLabel: String? = null,
    val tone: KkugiSnackbarTone = KkugiSnackbarTone.Default,
    override val duration: SnackbarDuration = SnackbarDuration.Short,
) : SnackbarVisuals {
    override val withDismissAction: Boolean = false
}

/** 마지막으로 그린 스낵바 데이터. 화면 상태가 아니라서 바꿔도 다시 그리지 않는다 */
private class SnackbarDataHolder {
    var data: SnackbarData? = null
}

@DrawableRes
private fun KkugiSnackbarTone.icon(): Int? =
    when (this) {
        KkugiSnackbarTone.Default -> null
        KkugiSnackbarTone.Positive -> KkugiIcons.checkmarkCircleFill
        KkugiSnackbarTone.Critical -> KkugiIcons.exclamationmarkCircleFill
    }

private fun KkugiSnackbarTone.iconColor(c: KkugiColors): Color =
    when (this) {
        KkugiSnackbarTone.Default -> c.staticWhite
        KkugiSnackbarTone.Positive -> c.fgPositive
        KkugiSnackbarTone.Critical -> c.fgCritical
    }

/**
 * Compose의 기본 표시 시간(Short 4초, Long 10초)이다. 접근성 설정에서 더 긴 시간을 권하면 그 시간을 쓴다.
 */
private fun SnackbarDuration.timeoutMillis(
    hasAction: Boolean,
    accessibilityManager: AccessibilityManager?,
): Long {
    val original =
        when (this) {
            SnackbarDuration.Short -> 4000L
            SnackbarDuration.Long -> 10000L
            SnackbarDuration.Indefinite -> Long.MAX_VALUE
        }
    if (accessibilityManager == null) return original
    return accessibilityManager.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = original,
        containsIcons = true,
        containsText = true,
        containsControls = hasAction,
    )
}

/**
 * 스낵바 액션의 안쪽 포커스 링. 바깥 링([focusRing])과 달리 요소 안쪽 2dp 띠에 그린다(규격 18).
 * 액션이 스낵바 높이를 꽉 채워서 바깥 링은 잘리기 때문이다.
 */
@Composable
private fun Modifier.snackbarActionFocusRing(
    interactionSource: InteractionSource,
    shape: Shape,
): Modifier {
    val focused by interactionSource.collectIsFocusedAsState()
    val color = KkugiTheme.colors.strokeFocusRing
    return drawWithContent {
        drawContent()
        if (focused) {
            val stroke = 2.dp.toPx()
            // 선의 가운데 선이 안쪽 1dp에 오도록 크기를 한 줄 굵기만큼 줄여 안쪽으로 옮긴다
            val outline = shape.createOutline(Size(size.width - stroke, size.height - stroke), layoutDirection, this)
            translate(left = stroke / 2, top = stroke / 2) {
                drawOutline(outline = outline, color = color, style = Stroke(width = stroke))
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiSnackbarPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KkugiSnackbar(message = "사진을 보관했어요. 연결되면 자동으로 저장해요", actionLabel = "확인", onAction = {})
            KkugiSnackbar(message = "저장했어요")
            KkugiSnackbar(message = "식사를 저장했어요", tone = KkugiSnackbarTone.Positive)
            KkugiSnackbar(
                message = "저장하지 못했어요",
                actionLabel = "다시 시도",
                onAction = {},
                tone = KkugiSnackbarTone.Critical,
            )
            KkugiSnackbar(
                message = "메시지가 길면 두 줄 이상으로 줄바꿈되어 높이가 늘어나고, 액션은 오른쪽 가운데에 머물러요",
                actionLabel = "확인",
                onAction = {},
                tone = KkugiSnackbarTone.Positive,
            )
        }
    }
}
