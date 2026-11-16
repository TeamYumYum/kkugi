package com.nyamnyam.designsystem.g

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.nyamnyam.core.designsystem.KkugiGColorTokens as C
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D
import com.nyamnyam.core.designsystem.KkugiGTypeTokens as T

/**
 * `.fswipe`(W16 세트 지우기 · 밀기): 모서리 12로 자른 줄. 왼쪽으로 밀면 줄이 68만큼 밀려나고 뒤의 빨간 바탕(#E5484D)에서
 * 흰 휴지통(18, 오른쪽 23)이 드러난다. 드러난 휴지통을 누르면 [onDelete]를 부른다. 절반보다 덜 밀면 제자리로 돌아온다.
 * 줄 바탕은 [containerColor](기본 `.srow`의 #F5F7FA)로 칠해 빨간 바탕을 가린다.
 * 보조기술에는 줄 전체를 한 덩어리로 읽히고 그 덩어리에 [deleteLabel] 작업을 단다(TalkBack 작업 메뉴). 드러난 휴지통은 따로 초점을 받는다.
 * 목록에서 쓸 때는 항목 key로 감싸 밀린 상태가 다른 줄로 옮겨 가지 않게 한다.
 */
@Composable
fun GSwipeRow(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    deleteLabel: String = "삭제",
    containerColor: Color = GTheme.colors.background,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reduced = rememberGReducedMotion()
    val revealPx = with(LocalDensity.current) { D.SWIPE_REVEAL.dp.toPx() }
    // 끄는 값은 바로 적는다. 예전처럼 코루틴으로 미뤄 적으면 손을 뗀 뒤 늦게 온 값이 제자리 전환을 끊어
    // 줄이 반쯤 밀린 채 멈췄다(S15P31E101-740)
    var offset by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val revealed = offset <= -revealPx / 2
    val settle: (Float) -> Unit = { target ->
        settling?.cancel()
        settling =
            scope.launch {
                if (reduced) {
                    offset = target
                } else {
                    animate(
                        offset,
                        target,
                        animationSpec = tween(D.SHEET_DURATION_MS, easing = GSheetEasing),
                    ) { value, _ -> offset = value }
                }
            }
    }
    val dragState = rememberDraggableState { delta -> offset = (offset + delta).coerceIn(-revealPx, 0f) }
    Box(
        modifier
            .clip(RoundedCornerShape(D.SWIPE_RADIUS.dp))
            .semantics(mergeDescendants = true) {
                customActions =
                    listOf(
                        CustomAccessibilityAction(deleteLabel) {
                            onDelete()
                            true
                        },
                    )
            },
    ) {
        // 닫혀 있을 때는 빨간 바탕을 그리지 않는다. 둥근 모서리의 반투명 경계가 줄 둘레에 옅은 테두리로 비치기 때문이다
        val moved = offset < 0f
        Box(
            Modifier.matchParentSize().then(if (moved) Modifier.background(GTheme.colors.danger) else Modifier),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .width(D.SWIPE_REVEAL.dp)
                    .fillMaxHeight()
                    .then(
                        if (revealed) {
                            Modifier
                                .clickable(role = Role.Button, onClick = onDelete)
                                .semantics { contentDescription = deleteLabel }
                        } else {
                            Modifier.clearAndSetSemantics { }
                        },
                    ).padding(end = D.SWIPE_ICON_END.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (moved) GIcon("trash", null, tint = GTheme.colors.surface, size = D.SWIPE_ICON.dp)
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .background(containerColor)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStarted = { settling?.cancel() },
                    onDragStopped = { settle(if (offset <= -revealPx / 2) -revealPx else 0f) },
                ),
            content = content,
        )
    }
}

/** [GToastHost]가 띄울 문구. 같은 문구를 다시 보여도 새로 띄우도록 순번을 둔다 */
class GToastMessage internal constructor(
    val text: String,
    internal val id: Long,
)

/** 잠깐 보였다 사라지는 알림(`.ftoast`)의 상태. 화면은 [show]만 부르고 표시 시간은 [GToastHost]가 맡는다 */
@Stable
class GToastState {
    private var nextId = 0L

    var current: GToastMessage? by mutableStateOf(null)
        private set

    /** [text]를 띄운다. 이미 떠 있는 알림은 새 알림으로 바뀐다 */
    fun show(text: String) {
        current = GToastMessage(text, nextId++)
    }

    /** 떠 있는 알림을 바로 내린다 */
    fun dismiss() {
        current = null
    }

    internal fun dismiss(message: GToastMessage) {
        if (current?.id == message.id) current = null
    }
}

@Composable
fun rememberGToastState(): GToastState = remember { GToastState() }

/** 기본 표시 시간. 보조기술이 켜져 있으면 [GToastHost]가 기기 권장 시간으로 늘린다 */
const val G_TOAST_DURATION_MS: Long = 3_000L

/**
 * [state]의 알림을 [durationMillis] 동안 보인 뒤 내린다. 0.25초 동안 나타나고 사라진다(움직임 줄이기 설정이면 바로).
 * 위치는 호출 화면이 화면의 Box 안에서 `Modifier.align(Alignment.BottomCenter)`로 정한다. 좌우 여백은 `GTheme.spacing.gutter`(18)이다.
 * 아래 여백은 화면 아래에 고정된 버튼이나 바가 있는지에 따라 다르게 준다.
 * - 고정 버튼이나 바가 있는 화면은 알림을 그 위에 띄운다. 시안의 아래 96(`.ftoast`)은 이 경우의 값이다.
 *   운동 중 화면(`WorkoutSessionScreen`)이 이렇게 쓴다.
 * - 고정 버튼이나 바가 없는 화면은 아래 여백을 `GTheme.spacing.gutter`로 준다.
 *   96을 그대로 쓰면 알림이 화면 중간에 뜬다.
 *
 * 시스템 내비게이션 바 여백은 `MainActivity`가 앱 루트에서 이미 준다. 그래서 아래 여백에 더하지 않는다.
 */
@Composable
fun GToastHost(
    state: GToastState,
    modifier: Modifier = Modifier,
    durationMillis: Long = G_TOAST_DURATION_MS,
) {
    val message = state.current
    val accessibility = LocalAccessibilityManager.current
    val reduced = rememberGReducedMotion()
    var shown by remember { mutableStateOf("") }
    if (message != null) shown = message.text
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        val timeout =
            accessibility?.calculateRecommendedTimeoutMillis(durationMillis, containsIcons = true, containsText = true)
                ?: durationMillis
        delay(timeout)
        state.dismiss(message)
    }
    AnimatedVisibility(
        visible = message != null,
        modifier = modifier,
        enter = if (reduced) EnterTransition.None else fadeIn(tween(D.FADE_DURATION_MS)),
        exit = if (reduced) ExitTransition.None else fadeOut(tween(D.FADE_DURATION_MS)),
    ) {
        GToast(shown)
    }
}

/**
 * `.ftoast`: 흰 바탕, 모서리 14, 최소 높이 40, 안쪽 8·14, 간격 8, 12.5px 500. 그림자는 `0 8px 20px -8px rgba(40,80,120,.35)`와
 * `0 1px 3px rgba(31,35,40,.08)` 두 겹이다. 앞의 `.fck`는 18 진한 파랑 원에 흰 체크 12다. 보조기술은 바뀔 때 읽는다(`role=status`).
 */
@Composable
fun GToast(
    message: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(D.TOAST_RADIUS.dp)
    Row(
        modifier
            .fillMaxWidth()
            .gCssShadow(
                shape,
                GCssShadow(
                    y = D.TOAST_SHADOW_Y.dp,
                    blur = D.TOAST_SHADOW_BLUR.dp,
                    spread = D.TOAST_SHADOW_SPREAD.dp,
                    color = Color(C.TOAST_SHADOW),
                ),
            ).gCssShadow(shape, GCssShadow(y = D.CARD_SHADOW_Y.dp, blur = D.CARD_SHADOW_BLUR.dp, color = Color(C.TOAST_SHADOW_NEAR)))
            .clip(shape)
            .background(GTheme.colors.surface)
            .heightIn(min = D.TOAST_MIN_HEIGHT.dp)
            .padding(horizontal = D.TOAST_PADDING_H.dp, vertical = D.TOAST_PADDING_V.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(D.TOAST_GAP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(D.TOAST_CHECK.dp).background(GTheme.colors.primaryInk, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            GIcon("check", null, tint = GTheme.colors.surface, size = D.TOAST_CHECK_ICON.dp)
        }
        GText(message, Modifier.weight(1f), style = gTextStyle(T.TOAST, FontWeight.Medium))
    }
}

/**
 * `.fdlg`(M13·M22): 화면 가운데 확인 창. 좌우 26 띄우고 흰 바탕, 모서리 22, 안쪽 22·18·16, 간격 6, 가운데 정렬이다.
 * 제목은 16px 700, 설명은 13px #495057이다. 아래 버튼 줄은 위 8 더 띄우고 간격 8, 높이 46의 [dismissLabel](`.cta2`)과
 * [confirmLabel](`.cta`)이다. 시안 M13·M22는 "지우기"도 Dark(`.cta`)로 그리므로 [confirmTone] 기본값을 그대로 쓴다. 덮개는 rgba(31,35,40,.45)이며 누르면 닫는다.
 */
@Composable
fun GConfirmDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit,
    message: String? = null,
    confirmTone: GButtonTone = GButtonTone.Dark,
) {
    // Dialog 창의 뷰는 LocalDensity를 새로 제공해 GTheme의 시안 배율이 빠진다. 바깥 값을 다시 넣는다(GSheet와 같다)
    val density = LocalDensity.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect {
                // GSheet처럼 창의 어둡게 하기를 끄고 시안 덮개를 직접 그린다
                window?.setDimAmount(0f)
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(GTheme.colors.scrim)
                        .clickable(interactionSource = null, indication = null, onClickLabel = dismissLabel, onClick = onDismiss),
                )
                val shape = RoundedCornerShape(D.DIALOG_RADIUS.dp)
                Column(
                    Modifier
                        .padding(horizontal = D.DIALOG_MARGIN_H.dp)
                        .fillMaxWidth()
                        .gCssShadow(
                            shape,
                            GCssShadow(
                                y = D.DIALOG_SHADOW_Y.dp,
                                blur = D.DIALOG_SHADOW_BLUR.dp,
                                spread = D.DIALOG_SHADOW_SPREAD.dp,
                                color = Color(C.DIALOG_SHADOW),
                            ),
                        ).clip(shape)
                        .background(GTheme.colors.surface)
                        .semantics { paneTitle = title }
                        .padding(
                            start = D.DIALOG_PADDING_H.dp,
                            end = D.DIALOG_PADDING_H.dp,
                            top = D.DIALOG_PADDING_TOP.dp,
                            bottom = D.DIALOG_PADDING_BOTTOM.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(D.DIALOG_GAP.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GText(
                        title,
                        Modifier.semantics { heading() },
                        style = gTextStyle(T.DIALOG_TITLE.toFloat(), FontWeight.Bold).gWordWrap(),
                        textAlign = TextAlign.Center,
                    )
                    if (message != null) {
                        // 가운데 정렬 문장이 "취소돼/요."처럼 낱말 가운데서 끊기지 않게 어절 단위로 줄을 바꾼다(S15P31E101-667)
                        GText(
                            message,
                            style = GTheme.typography.body.gWordWrap(),
                            color = GTheme.colors.subtleText,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Row(
                        Modifier.padding(top = D.DIALOG_ACTIONS_TOP.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(D.BUTTON_GAP.dp),
                    ) {
                        val button = Modifier.weight(1f).height(D.DIALOG_BUTTON_HEIGHT.dp)
                        // 두 단추가 창 폭을 나눠 좁으므로 안쪽 여백을 줄여 "기록 버리기" 같은 문구가 잘리지 않게 한다
                        GButton(dismissLabel, onDismiss, button, tone = GButtonTone.Neutral, horizontalPadding = PAIRED_BUTTON_PADDING)
                        GButton(confirmLabel, onConfirm, button, tone = confirmTone, horizontalPadding = PAIRED_BUTTON_PADDING)
                    }
                }
            }
        }
    }
}

/**
 * W12 "운동을 끝낼까요?": [GSheet] 안의 확인. 제목 17px 700, 설명 13px #495057, 버튼 줄은 위 4 더 띄우고
 * 간격 8로 [dismissLabel](`.cta3`, [GButtonTone.Line])과 [confirmLabel](`.cta`)을 같은 폭으로 둔다.
 * [dismissLabel]과 덮개·뒤로 가기는 시트가 내려간 뒤 [onDismiss]를 부르고, [confirmLabel]은 바로 [onConfirm]을 부른다.
 */
@Composable
fun GConfirmSheet(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit,
    message: String? = null,
    confirmTone: GButtonTone = GButtonTone.Dark,
) {
    GSheet(onDismiss = onDismiss) {
        val sheet = this
        GText(
            title,
            Modifier.semantics { heading() },
            style = gTextStyle(T.CONFIRM_SHEET_TITLE.toFloat(), FontWeight.Bold),
        )
        if (message != null) GText(message, color = GTheme.colors.subtleText)
        Row(
            Modifier.padding(top = D.CONFIRM_SHEET_ACTIONS_TOP.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(D.BUTTON_GAP.dp),
        ) {
            GButton(
                dismissLabel,
                { sheet.dismiss() },
                Modifier.weight(1f),
                tone = GButtonTone.Line,
                horizontalPadding = PAIRED_BUTTON_PADDING,
            )
            GButton(confirmLabel, onConfirm, Modifier.weight(1f), tone = confirmTone, horizontalPadding = PAIRED_BUTTON_PADDING)
        }
    }
}

/** 나란히 놓인 확인 단추의 좌우 안쪽 여백. 시안 `.cta`는 좌우 여백 없이 가운데 정렬이다 */
private val PAIRED_BUTTON_PADDING = 6.dp
