package com.nyamnyam.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme
import kotlinx.coroutines.launch

/** 시트 최대 너비(규격 9). 이보다 넓은 화면에서는 가운데에 이 너비로 놓인다 */
private val SHEET_MAX_WIDTH = 480.dp

/** 손잡이 크기(규격 9). 36 x 4 */
private val SHEET_HANDLE_WIDTH = 36.dp

private val SHEET_HANDLE_HEIGHT = 4.dp

/** 시트 맨 위에서 손잡이까지 간격. SEED 기본 6dp에 화면 설계의 추가 여백 10dp를 더한 16dp다(규격 9, 확인 필요 7번) */
private val SHEET_HANDLE_TOP = 16.dp

/** 머리글 위쪽 여백(규격 9 화면 실제). SEED 기본은 24dp지만 화면 설계가 12dp로 덮어쓴다 */
private val SHEET_HEADER_TOP = 12.dp

/** 머리글과 본문 사이 여백(규격 9, SEED 기본 header 아래 16dp) */
private val SHEET_HEADER_BOTTOM = 16.dp

/** 제목과 설명 사이 간격(규격 9) */
private val SHEET_HEADER_GAP = 8.dp

/** 시트 좌우 여백. 머리글, 본문, 버튼 영역이 같이 쓴다(규격 9) */
private val SHEET_SIDE_PADDING = 16.dp

/** 본문 아래 여백(규격 9 화면 실제). 버튼 영역이 없을 때는 [SHEET_FOOTER_BOTTOM]을 쓴다 */
private val SHEET_BODY_BOTTOM = 4.dp

private val SHEET_FOOTER_TOP = 12.dp

private val SHEET_FOOTER_BOTTOM = 16.dp

private val SHEET_FOOTER_GAP = 8.dp

/** 닫기 단추 원 지름과 누르는 영역(규격 9) */
private val SHEET_CLOSE_SIZE = 28.dp

private val SHEET_CLOSE_TOUCH = 44.dp

/** 시트 맨 위에서 닫기 단추 원까지 간격(규격 9) */
private val SHEET_CLOSE_TOP = 24.dp

/** 닫기 단추 원의 오른쪽 간격(규격 9). 누르는 영역이 원보다 8dp씩 넓으므로 영역은 가장자리에서 8dp 떨어진다 */
private val SHEET_CLOSE_END = 16.dp

/** 닫기 단추가 있을 때 제목 좌우에 더하는 여백. 시트 여백 16dp와 합쳐 56dp가 되어 단추와 겹치지 않는다(규격 9) */
private val SHEET_TITLE_CLOSE_EXTRA = 40.dp

/**
 * 꾸기 바텀시트. 결과를 보여 주거나(뱃지 획득) 선택지가 많을 때 아래에서 올라오는 시트다.
 * 예: `KkugiBottomSheet(onDismissRequest = close, title = "7일 연속 뱃지를 받았어요") { Text("본문") }`
 *
 * Material 3 `ModalBottomSheet`을 바탕으로 해서 끌어내리기, 뒤로 가기, 어두운 바탕 누르기, 키보드 여백을 그대로 쓴다.
 * 모두 [onDismissRequest]로 닫기를 요청하며, 시트가 내려가는 애니메이션이 끝난 뒤에 불린다. 닫으려면 부르는 쪽에서 이 함수를 구성에서 뺀다.
 * 시트는 항상 펼친 상태와 숨긴 상태 둘만 오간다(반쯤 열린 상태는 없다).
 *
 * [title]과 [description]은 가운데 정렬 머리글이다. 둘 다 null이면 머리글을 그리지 않는다.
 * 제목 위에 그림(예: 뱃지 메달 112dp)을 두려면 [header]를 넘긴다. 머리글 맨 위에 가운데 정렬로 놓인다.
 * [content]는 좌우 16dp 안쪽의 본문이고 시트보다 길면 스크롤된다. [footer]는 아래에 붙는 버튼 영역으로,
 * 세로로 8dp 간격을 두고 쌓는다(예: `KkugiButton` 큰 크기 브랜드 + 중간 크기 Ghost).
 * [showClose]가 true면 오른쪽 위에 닫기 단추를 둔다.
 * [dismissible]이 false인 동안(예: 저장 요청 중)은 닫기 단추·끌어내리기·뒤로 가기·바깥 누르기로 닫히지 않는다.
 * 화면 상태는 열려 있는데 시트만 사라지는 어긋남을 막기 위해서다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KkugiBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    description: String? = null,
    showClose: Boolean = true,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    dismissible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = KkugiTheme.colors
    val canDismiss by rememberUpdatedState(dismissible)
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || canDismiss },
        )
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetGesturesEnabled = dismissible,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = dismissible, shouldDismissOnClickOutside = dismissible),
        sheetMaxWidth = SHEET_MAX_WIDTH,
        shape = RoundedCornerShape(topStart = KkugiRadius.r6, topEnd = KkugiRadius.r6),
        containerColor = colors.bgLayerDefault,
        contentColor = colors.fgNeutral,
        tonalElevation = 0.dp,
        scrimColor = colors.bgOverlay,
        dragHandle = { SheetHandle() },
    ) {
        KkugiBottomSheetBody(
            title = title,
            description = description,
            showClose = showClose,
            header = header,
            // 닫기 단추는 시트를 먼저 내린 뒤 닫기를 요청한다. 끌어내리기·뒤로 가기와 같은 순서다
            onClose = {
                if (canDismiss) scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) onDismissRequest() }
            },
            footer = footer,
            content = content,
        )
    }
}

/**
 * 시트 안쪽(손잡이 아래). 시트 창과 상태를 빼고 모양만 담아서 미리보기에서도 그릴 수 있다.
 * 맨 위가 손잡이 바로 아래(시트 맨 위에서 손잡이 영역만큼 내려온 곳)라는 전제로 닫기 단추의 높이를 맞췄다.
 */
@Composable
internal fun KkugiBottomSheetBody(
    title: String?,
    description: String?,
    showClose: Boolean,
    onClose: () -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)?,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (title != null || description != null || header != null) {
                SheetHeader(
                    title = title,
                    description = description,
                    header = header,
                    titleSidePadding = if (showClose) SHEET_TITLE_CLOSE_EXTRA else 0.dp,
                )
            }
            // 본문이 시트보다 길면 본문만 스크롤하고 머리글과 버튼 영역은 그대로 둔다
            Column(
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        // 본문이 가로를 채워야 content 안에서 align(CenterHorizontally)이 시트 가운데에 맞는다
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = SHEET_SIDE_PADDING,
                            end = SHEET_SIDE_PADDING,
                            bottom = if (footer == null) SHEET_FOOTER_BOTTOM else SHEET_BODY_BOTTOM,
                        ),
                content = content,
            )
            if (footer != null) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = SHEET_SIDE_PADDING,
                                top = SHEET_FOOTER_TOP,
                                end = SHEET_SIDE_PADDING,
                                bottom = SHEET_FOOTER_BOTTOM,
                            ),
                    verticalArrangement = Arrangement.spacedBy(SHEET_FOOTER_GAP),
                    content = footer,
                )
            }
        }
        if (showClose) {
            SheetCloseButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

/**
 * 가운데 정렬 머리글(규격 9 화면 실제). 제목 t8 Bold, 설명 t5 흐린 글자.
 * 닫기 단추가 있으면 제목 좌우를 56dp까지 비워 단추와 겹치지 않게 한다.
 */
@Composable
private fun SheetHeader(
    title: String?,
    description: String?,
    titleSidePadding: Dp,
    header: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = SHEET_SIDE_PADDING, top = SHEET_HEADER_TOP, end = SHEET_SIDE_PADDING, bottom = SHEET_HEADER_BOTTOM),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SHEET_HEADER_GAP),
    ) {
        header?.invoke(this)
        if (title != null) {
            Text(
                text = title,
                modifier = Modifier.padding(horizontal = titleSidePadding).semantics { heading() },
                // 제목은 낱말 단위로 줄을 바꾼다(SEED word-break: keep-all)
                style = typography.t8.copy(fontWeight = FontWeight.Bold, lineBreak = LineBreak.Heading),
                color = colors.fgNeutral,
                textAlign = TextAlign.Center,
            )
        }
        if (description != null) {
            Text(
                text = description,
                style = typography.t5,
                color = colors.fgNeutralMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 시트 맨 위 손잡이. 36 x 4, 모서리는 완전한 원형이고 맨 위에서 16dp 내려온다(규격 9).
 * 시트를 끌어내리는 동작은 시트 전체가 받는다. Material 3 `ModalBottomSheet`이 손잡이 자리에 붙이는 접근성 동작(펼치기·닫기)은 그대로 따른다.
 * 높이는 위 여백 16dp와 막대 4dp를 더한 20dp이고, 눌림 색(#D1D3D8)과 44dp 터치 영역은 두지 않았다.
 */
@Composable
private fun SheetHandle() {
    Box(
        modifier =
            Modifier
                .padding(top = SHEET_HANDLE_TOP)
                .size(width = SHEET_HANDLE_WIDTH, height = SHEET_HANDLE_HEIGHT)
                .clip(CircleShape)
                .background(KkugiTheme.colors.strokeNeutralWeak)
                .semantics { contentDescription = "시트 손잡이" },
    )
}

/**
 * 오른쪽 위 닫기 단추. 보이는 원은 28dp(회색 면, 가운데 X 14dp)이고 누르는 영역은 44dp다(규격 9).
 * 원은 시트 맨 위에서 24dp, 오른쪽에서 16dp 떨어진다. 시트 안쪽은 손잡이 영역 아래에서 시작하므로
 * 그만큼을 뺀 값을 원의 위쪽 여백으로 준다.
 */
@Composable
private fun SheetCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = KkugiTheme.colors
    Box(
        modifier =
            modifier
                .padding(end = SHEET_CLOSE_END - (SHEET_CLOSE_TOUCH - SHEET_CLOSE_SIZE) / 2)
                .size(SHEET_CLOSE_TOUCH)
                .pressScale(interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier =
                Modifier
                    .padding(top = SHEET_CLOSE_TOP - (SHEET_HANDLE_TOP + SHEET_HANDLE_HEIGHT))
                    .size(SHEET_CLOSE_SIZE)
                    .sheetCloseFocusRing(interactionSource, CircleShape)
                    .clip(CircleShape)
                    .background(colors.bgNeutralWeak),
            contentAlignment = Alignment.Center,
        ) {
            KkugiIcon(icon = KkugiIcons.xmark, contentDescription = "닫기", size = 14.dp, tint = colors.fgNeutral)
        }
    }
}

/**
 * 닫기 단추의 안쪽 포커스 링. 바깥 링([focusRing])과 달리 요소 안쪽 2dp 띠에 그린다(규격 18).
 */
@Composable
private fun Modifier.sheetCloseFocusRing(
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
private fun KkugiBottomSheetPreview() {
    KkugiTheme {
        Column(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(topStart = KkugiRadius.r6, topEnd = KkugiRadius.r6))
                    .background(KkugiTheme.colors.bgLayerDefault),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SheetHandle()
            KkugiBottomSheetBody(
                title = "7일 연속 뱃지를 받았어요",
                description = "일주일 동안 매일 식사를 기록했어요.\n다음 뱃지도 함께 모아 봐요.",
                showClose = true,
                onClose = {},
                footer = {
                    KkugiButton(text = "확인", onClick = {}, modifier = Modifier.fillMaxWidth())
                    KkugiButton(
                        text = "뱃지 모음 보기",
                        onClick = {},
                        modifier = Modifier.fillMaxWidth(),
                        size = KkugiButtonSize.Medium,
                        variant = KkugiButtonVariant.Ghost,
                    )
                },
                content = {
                    Text(
                        text = "본문 자리예요. 시트 좌우 여백은 16dp예요.",
                        style = KkugiTheme.typography.t5,
                        color = KkugiTheme.colors.fgNeutral,
                    )
                },
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiBottomSheetNoFooterPreview() {
    KkugiTheme {
        Column(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(topStart = KkugiRadius.r6, topEnd = KkugiRadius.r6))
                    .background(KkugiTheme.colors.bgLayerDefault),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SheetHandle()
            KkugiBottomSheetBody(
                title = "식사 종류",
                description = null,
                showClose = false,
                onClose = {},
                footer = null,
                content = {
                    Text(
                        text = "머리글만 있고 버튼 영역과 닫기 단추가 없는 시트예요.",
                        style = KkugiTheme.typography.t5,
                        color = KkugiTheme.colors.fgNeutral,
                    )
                },
            )
        }
    }
}
