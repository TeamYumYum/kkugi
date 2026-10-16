package com.nyamnyam.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 대화상자 본체 최대 너비(규격 8) */
private val DIALOG_MAX_WIDTH = 272.dp

/** 화면 좌우 가장자리에서 본체까지의 바깥 여백(규격 8) */
private val DIALOG_OUTER_MARGIN = 32.dp

/** 머리글(제목·설명)과 아래 버튼 영역의 좌우 안쪽 여백(규격 8). 머리글 위쪽과 버튼 영역 아래쪽 여백도 같은 값이다 */
private val DIALOG_PADDING = 20.dp

/** 제목과 설명 사이 간격(규격 8) */
private val DIALOG_TITLE_DESCRIPTION_GAP = 6.dp

/** 설명과 [KkugiAlertDialog]의 `content` 자리 사이 간격. 잃는 항목 상자(규격 8)의 위쪽 12dp다 */
private val DIALOG_CONTENT_TOP = 12.dp

/** 머리글과 버튼 영역 사이 간격(규격 8 footer 위쪽 padding) */
private val DIALOG_FOOTER_TOP = 16.dp

/** 쌓인 버튼 사이 간격(프로젝트 덮어쓰기, 규격 8) */
private val DIALOG_BUTTON_GAP = 8.dp

/** 등장할 때 시작하는 크기. 1.3배에서 1배로 줄어들며 나타난다(규격 8) */
private const val DIALOG_ENTER_SCALE = 1.3f

/**
 * 꾸기 확인 대화상자. 되돌릴 수 없는 행동(삭제, 탈퇴)을 한 번 더 물을 때 쓴다.
 * 예: `KkugiAlertDialog("점심 기록을 지울까요?", onDismissRequest = close, confirmText = "삭제하기", onConfirm = delete)`
 *
 * 버튼은 세로로 쌓는다. 위에 확정 버튼(기본은 빨간 [destructive], 아니면 주황), 아래에 회색 취소 버튼이며
 * 둘 다 큰 크기로 너비를 꽉 채운다. [dismissText]가 null이면 확정 버튼만 둔다.
 * [content]는 설명 아래 자리다. 탈퇴 때 잃는 항목처럼 보여 줄 것이 있으면 [KkugiDialogLossList]를 넣는다.
 * 뒤로 가기와 어두운 바탕을 누르면 [onDismissRequest]를 부른다. 확정이나 취소 뒤에 닫는 일은 부르는 쪽이 한다.
 *
 * 등장은 1.3배에서 1배로 줄며 나타나고(200ms, enterExpressive 곡선) 바탕은 100ms 동안 어두워진다. 퇴장 애니메이션은 없다.
 * 호출한 쪽이 조건문으로 이 함수를 구성에서 빼면 창이 바로 닫히기 때문이다.
 */
@Composable
fun KkugiAlertDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    dismissText: String? = "취소",
    onDismiss: () -> Unit = onDismissRequest,
    destructive: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scrimColor = KkugiTheme.colors.bgOverlay
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                windowTitle = title,
            ),
    ) {
        DisableWindowDim()
        // 처음 구성될 때 거짓에서 참으로 바뀌어 등장 애니메이션이 한 번 돈다. 같은 상태를 두 요소가 나눠 쓰면 안 되므로 따로 만든다
        val scrimState = remember { MutableTransitionState(false).apply { targetState = true } }
        val bodyState = remember { MutableTransitionState(false).apply { targetState = true } }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            // 바탕은 100ms 동안 어두워진다. 눌러도 본체 밖이므로 닫기를 요청한다
            AnimatedVisibility(
                visibleState = scrimState,
                enter = fadeIn(animationSpec = tween(KkugiMotion.D2, easing = KkugiMotion.easing)),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(scrimColor)
                            .pointerInput(onDismissRequest) { detectTapGestures { onDismissRequest() } },
                )
            }
            AnimatedVisibility(
                visibleState = bodyState,
                modifier = Modifier.safeDrawingPadding().padding(horizontal = DIALOG_OUTER_MARGIN),
                enter =
                    fadeIn(animationSpec = tween(KkugiMotion.D4, easing = KkugiMotion.enterExpressive)) +
                        scaleIn(
                            animationSpec = tween(KkugiMotion.D4, easing = KkugiMotion.enterExpressive),
                            initialScale = DIALOG_ENTER_SCALE,
                        ),
            ) {
                KkugiAlertDialogBody(
                    title = title,
                    description = description,
                    confirmText = confirmText,
                    onConfirm = onConfirm,
                    dismissText = dismissText,
                    onDismiss = onDismiss,
                    destructive = destructive,
                    content = content,
                    modifier = modifier,
                )
            }
        }
    }
}

/**
 * 대화상자 본체. 창과 애니메이션을 빼고 모양만 담아서 미리보기에서도 그릴 수 있다.
 * 너비는 놓인 자리를 채우되 272dp를 넘지 않는다. 바깥 여백 32dp는 부르는 쪽이 준다.
 */
@Composable
internal fun KkugiAlertDialogBody(
    title: String,
    description: String?,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String?,
    onDismiss: () -> Unit,
    destructive: Boolean,
    content: (@Composable ColumnScope.() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    // pointerInput은 본체를 눌렀을 때 아래 바탕까지 전달되어 대화상자가 닫히지 않게 막는다.
    // verticalScroll은 글자를 크게 키운 기기에서 본체가 화면보다 길어져도 잘리지 않게 한다
    Column(
        modifier =
            modifier
                .widthIn(max = DIALOG_MAX_WIDTH)
                .fillMaxWidth()
                .clip(RoundedCornerShape(KkugiRadius.r5))
                .background(colors.bgLayerDefault)
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .semantics { paneTitle = title },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = DIALOG_PADDING, top = DIALOG_PADDING, end = DIALOG_PADDING),
        ) {
            Text(
                text = title,
                style = typography.t7.copy(fontWeight = FontWeight.Bold),
                color = colors.fgNeutral,
            )
            if (description != null) {
                // 설명의 줄바꿈 문자는 그대로 줄바꿈이 된다
                Text(
                    text = description,
                    modifier = Modifier.padding(top = DIALOG_TITLE_DESCRIPTION_GAP),
                    style = typography.t5,
                    color = colors.fgNeutral,
                )
            }
            content?.let { slot ->
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = DIALOG_CONTENT_TOP),
                    content = slot,
                )
            }
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = DIALOG_PADDING, top = DIALOG_FOOTER_TOP, end = DIALOG_PADDING, bottom = DIALOG_PADDING),
            verticalArrangement = Arrangement.spacedBy(DIALOG_BUTTON_GAP),
        ) {
            KkugiButton(
                text = confirmText,
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth(),
                size = KkugiButtonSize.Large,
                variant = if (destructive) KkugiButtonVariant.CriticalSolid else KkugiButtonVariant.BrandSolid,
            )
            if (dismissText != null) {
                KkugiButton(
                    text = dismissText,
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    size = KkugiButtonSize.Large,
                    variant = KkugiButtonVariant.NeutralWeak,
                )
            }
        }
    }
}

/**
 * 탈퇴 대화상자처럼 "잃는 것"을 보여 주는 회색 상자(규격 8). [KkugiAlertDialog]의 `content`에 넣는다.
 * [items]는 (아이콘, 글자) 쌍이다. 아이콘은 [KkugiIcons]의 값이며 16dp로 그린다.
 * 예: `KkugiDialogLossList(listOf(KkugiIcons.forkSpoon to "식단 기록 128개", KkugiIcons.trophy to "받은 뱃지 5개"))`
 * 대화상자 위쪽 간격 12dp는 `content` 자리가 주므로 이 상자는 따로 두지 않는다.
 */
@Composable
fun KkugiDialogLossList(
    items: List<Pair<Int, String>>,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(KkugiRadius.r3))
                .background(colors.bgNeutralWeak)
                .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items.forEach { (icon, text) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KkugiIcon(icon = icon, contentDescription = null, size = 16.dp, tint = colors.fgNeutralMuted)
                Text(
                    text = text,
                    style = KkugiTheme.typography.t4,
                    color = colors.fgNeutralMuted,
                )
            }
        }
    }
}

/**
 * 대화상자 창이 기본으로 까는 어두운 바탕(dim)을 끈다. 바탕은 우리가 규격 색(`bgOverlay`)으로 직접 그리므로 겹치면 너무 어두워진다.
 */
@Composable
private fun DisableWindowDim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(0f) }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiAlertDialogPreview() {
    KkugiTheme {
        Column(
            modifier =
                Modifier
                    .background(KkugiTheme.colors.bgOverlay)
                    .padding(DIALOG_OUTER_MARGIN),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            KkugiAlertDialogBody(
                title = "점심 기록을 지울까요?",
                description = "지운 기록은 되돌릴 수 없어요.",
                confirmText = "삭제하기",
                onConfirm = {},
                dismissText = "취소",
                onDismiss = {},
                destructive = true,
                content = null,
            )
            KkugiAlertDialogBody(
                title = "정말 탈퇴할까요?",
                description = "탈퇴하면 아래 기록이 모두 사라져요.\n다시 가입해도 되돌릴 수 없어요.",
                confirmText = "탈퇴하기",
                onConfirm = {},
                dismissText = "계속 쓸게요",
                onDismiss = {},
                destructive = true,
                content = {
                    KkugiDialogLossList(
                        items =
                            listOf(
                                KkugiIcons.forkSpoon to "식단 기록 128개",
                                KkugiIcons.dumbbell to "운동 기록 42개",
                                KkugiIcons.trophy to "받은 뱃지 5개",
                            ),
                    )
                },
            )
            KkugiAlertDialogBody(
                title = "목표를 바꿀까요?",
                description = null,
                confirmText = "바꾸기",
                onConfirm = {},
                dismissText = null,
                onDismiss = {},
                destructive = false,
                content = null,
            )
        }
    }
}
