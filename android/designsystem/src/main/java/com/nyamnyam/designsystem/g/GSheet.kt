package com.nyamnyam.designsystem.g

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D

/** `.gsh`의 `transition: transform .35s cubic-bezier(.2,.8,.2,1)`. 시트를 열고 닫을 때 쓴다 */
internal val GSheetEasing = CubicBezierEasing(D.SHEET_EASING_X1, D.SHEET_EASING_Y1, D.SHEET_EASING_X2, D.SHEET_EASING_Y2)

private const val DISMISS_DRAG_FRACTION = 0.3f

/** [GSheet] 내용의 receiver. [ColumnScope]를 그대로 쓰면서 시트를 닫는 [dismiss]를 더한다 */
@Stable
interface GSheetScope : ColumnScope {
    /**
     * 덮개·뒤로 가기로 닫을 때와 같은 0.35초 내려가는 전환을 마친 뒤 `onDismiss`를 부른다.
     * 시트 안의 버튼(`적용`, `삭제`)에서 쓴다. `dismissible`이 false여도 동작한다.
     */
    fun dismiss()
}

private class GSheetScopeImpl(
    column: ColumnScope,
    private val onDismiss: () -> Unit,
) : GSheetScope,
    ColumnScope by column {
    override fun dismiss() = onDismiss()
}

/**
 * `.dim` + `.sheet` + `.grip`. 덮개는 rgba(31,35,40,.45), 시트는 흰 바탕, 위 모서리 26, 안쪽 여백 10·18·26,
 * 항목 간격 12이다. 손잡이는 40×5, 모서리 3, #CED4DA, 아래 여백 2이다.
 * 열고 닫을 때 0.35초 cubic-bezier(.2,.8,.2,1)로 아래에서 올라온다. 덮개를 누르거나 뒤로 가기, 아래로 끌면 닫힌다.
 * 시트 안의 버튼으로 닫을 때는 [GSheetScope.dismiss]를 부른다. 같은 전환이 끝난 뒤 [onDismiss]가 불린다.
 * [dismissible]이 false이면 덮개 탭·뒤로 가기·아래로 끌기를 무시한다(지우는 중처럼 닫히면 안 될 때).
 * 내용은 스크롤되어 작은 화면과 큰 글씨에서도 아래 버튼에 닿는다.
 */
@Composable
fun GSheet(
    onDismiss: () -> Unit,
    title: String = "",
    dismissible: Boolean = true,
    content: @Composable GSheetScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val spec = remember { tween<Float>(D.SHEET_DURATION_MS, easing = GSheetEasing) }
    val shown = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    var sheetHeight by remember { mutableIntStateOf(0) }
    var closing by remember { mutableStateOf(false) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val close: () -> Unit =
        remember {
            {
                if (!closing) {
                    closing = true
                    scope.launch {
                        shown.animateTo(0f, spec)
                        currentOnDismiss()
                    }
                }
            }
        }
    val userClose: () -> Unit = { if (dismissible) close() }
    LaunchedEffect(Unit) { shown.animateTo(1f, spec) }
    // 끄는 도중 닫기가 막히면 끌던 시트를 제자리로 돌린다
    LaunchedEffect(dismissible) { if (!dismissible && !closing) drag.animateTo(0f, spec) }
    val dragState =
        rememberDraggableState { delta ->
            scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) }
        }

    // Dialog 창의 뷰는 LocalDensity를 새로 제공해 GTheme의 시안 배율(G_DESIGN_SCALE)이 빠진다. 바깥 값을 다시 넣는다
    val density = LocalDensity.current
    Dialog(
        onDismissRequest = userClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect {
                // 창 자체의 어둡게 하기와 등장 애니메이션을 끄고 덮개와 시트 전환을 직접 그린다
                window?.setDimAmount(0f)
                window?.setWindowAnimations(android.R.style.Animation)
            }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = shown.value }
                        .background(GTheme.colors.scrim)
                        .clickable(
                            enabled = dismissible,
                            interactionSource = null,
                            indication = null,
                            onClickLabel = "닫기",
                            onClick = close,
                        ),
                )
                Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.BottomCenter) {
                    val shape = RoundedCornerShape(topStart = GTheme.radius.sheet, topEnd = GTheme.radius.sheet)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { sheetHeight = it.height }
                            .graphicsLayer { translationY = (1f - shown.value) * size.height + drag.value }
                            .clip(shape)
                            .background(GTheme.colors.surface)
                            .draggable(
                                state = dragState,
                                orientation = Orientation.Vertical,
                                enabled = dismissible,
                                onDragStopped = {
                                    if (drag.value > sheetHeight * DISMISS_DRAG_FRACTION) close() else drag.animateTo(0f, spec)
                                },
                            ).navigationBarsPadding()
                            .imePadding()
                            .padding(
                                start = GTheme.spacing.gutter,
                                end = GTheme.spacing.gutter,
                                top = D.SHEET_PADDING_TOP.dp,
                                bottom = D.SHEET_PADDING_BOTTOM.dp,
                            ),
                    ) {
                        GSheetGrip(Modifier.align(Alignment.CenterHorizontally))
                        Spacer(Modifier.height(GTheme.spacing.gap))
                        Column(
                            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                        ) {
                            val sheetScope = remember(this) { GSheetScopeImpl(this, close) }
                            if (title.isNotBlank()) GText(title, style = GTheme.typography.section)
                            sheetScope.content()
                        }
                    }
                }
            }
        }
    }
}

/** `.grip`: 40×5, 모서리 3, #CED4DA, `margin:0 auto 2px` */
@Composable
fun GSheetGrip(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(bottom = D.GRIP_MARGIN_BOTTOM.dp)
            .size(D.GRIP_WIDTH.dp, D.GRIP_HEIGHT.dp)
            .background(GTheme.colors.controlBorder, RoundedCornerShape(D.GRIP_RADIUS.dp)),
    )
}
