package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GSectionHeading
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.ui.common.CoachingHint
import com.nyamnyam.feature.coaching.ui.common.CoachingTag
import com.nyamnyam.feature.coaching.ui.common.wordWrap

/** 고치는 중인 숫자 아래에 긋는 밑줄 굵기 */
private val EDIT_UNDERLINE = 2.dp

/** 숫자를 다 지웠을 때도 누를 자리가 남도록 두는 입력칸 최소 폭 */
private val EDIT_MIN_WIDTH = 40.dp

/**
 * C2 체중 화면. 저장과 입력 검증은 기존 Actions가 처리한다.
 * 오늘 기록 카드(조절기와 기록 버튼)와 체중 변화 그래프를 차례로 둔다(S15P31E101-604 D7).
 * 지난 기록의 값은 목록으로 나열하지 않고, 그래프를 눌렀을 때만 보인다.
 * 앱바는 스크롤 영역 밖에 두어 아래로 내려도 제목과 뒤로가 남는다(S15P31E101-626 D8).
 */
@Composable
fun GWeightRecordScreen(
    uiState: WeightRecordUiState,
    actions: WeightRecordActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    // 스낵바는 화면 아래(키보드 위)에 겹쳐 둔다. 목표 칼로리 화면과 같다
    Box(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .imePadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            GAppBar(WeightRecordTexts.TITLE, onBack = actions.onBack)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                when (uiState.status) {
                    WeightRecordStatus.LOADING -> GLoadingState(message = WeightRecordTexts.LOADING)
                    WeightRecordStatus.LOAD_FAILED -> GErrorState(onRetry = actions.onRetryLoad, title = WeightRecordTexts.LOAD_FAILED)
                    WeightRecordStatus.LOADED ->
                        Column(
                            Modifier.padding(
                                start = GTheme.spacing.gutter,
                                end = GTheme.spacing.gutter,
                                bottom = GTheme.spacing.bottomSpace,
                            ),
                            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                        ) {
                            TodayCard(uiState, actions)
                            GSectionHeading(WeightRecordTexts.TREND, Modifier.padding(top = GTheme.spacing.small))
                            WeightTrendCard(
                                records = uiState.chartRecords,
                                period = uiState.period,
                                today = uiState.today,
                                hasAnyRecord = uiState.records.isNotEmpty(),
                                onSelectPeriod = actions.onSelectPeriod,
                            )
                        }
                }
            }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
}

/** 오늘 기록 카드. 머리 줄에 오늘 기록 여부, 가운데에 조절기, 아래에 기록 버튼을 둔다 */
@Composable
private fun TodayCard(
    uiState: WeightRecordUiState,
    actions: WeightRecordActions,
) {
    val today = uiState.todayRecord
    val editing = uiState.editing
    GCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GText(WeightRecordTexts.TODAY_LABEL, Modifier.weight(1f), style = GTheme.typography.button)
            if (today != null) {
                CoachingTag(WeightRecordTexts.TAG_DONE, GTheme.colors.success)
            } else {
                CoachingTag(WeightRecordTexts.TAG_TODO, GTheme.colors.disabled)
            }
        }
        // 조절기 값이 오늘 기록과 같으면 바뀌는 것이 없다. 그때는 바꾼다는 안내를 보이지 않고 버튼도 끈다(S15P31E101-604)
        val unchanged = today != null && uiState.value != null && uiState.value.compareTo(today.weightKg) == 0
        // 고치는 중인 글자가 오늘 기록과 같은 값이어도 바뀌는 것이 없다. 규칙에 어긋난 글자는 눌렀을 때 이유를 보이도록 버튼을 켜 둔다
        val editingSame =
            today != null &&
                editing != null &&
                (WeightInput.parse(editing.text) as? WeightParse.Valid)?.value?.compareTo(today.weightKg) == 0
        // 바꾼다는 안내는 숫자 아래 줄에 둔다. 줄을 새로 끼워 넣으면 값을 바꿀 때마다 버튼이 밀리기 때문이다
        val notice = today?.takeIf { !unchanged && uiState.value != null }?.let { WeightRecordTexts.replaceNotice(it.weightKg) }
        Stepper(uiState, actions, notice)
        uiState.saveError?.let { CoachingHint(WeightRecordTexts.saveError(it), color = GTheme.colors.danger) }
        GButton(
            when {
                uiState.isSaving -> WeightRecordTexts.SAVING
                today != null -> WeightRecordTexts.SAVE_REPLACE
                else -> WeightRecordTexts.SAVE
            },
            actions.onSave,
            Modifier.fillMaxWidth(),
            enabled = if (editing != null) !editingSame && !uiState.isSaving && uiState.exit == null else uiState.canSave && !unchanged,
        )
        CoachingHint(WeightRecordTexts.PURPOSE)
    }
}

/**
 * −/+ 버튼을 숫자 양옆에 붙인 조절기. 숫자를 누르면 그 자리에서 같은 글씨로 바로 고친다(S15P31E101-604).
 * 고치는 동안에도 배치는 그대로다. 숫자 아래에 밑줄이 생기고, 아래 안내 줄만 바뀐다. −/+는 고치는 동안 꺼진다.
 * 오늘 기록과 다른 값이면 안내 줄이 [notice](오늘 기록을 바꾼다는 안내)로 바뀐다.
 * 화면 읽기는 가운데를 "오늘 체중, 62.4킬로그램"으로 읽고 누르는 동작 이름을 "직접 입력"으로 알린다.
 */
@Composable
private fun Stepper(
    uiState: WeightRecordUiState,
    actions: WeightRecordActions,
    notice: String?,
) {
    val value = uiState.value
    val editing = uiState.editing
    Row(
        Modifier.fillMaxWidth().padding(vertical = GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        StepButton("minus", WeightRecordTexts.DECREASE, uiState.canDecrease && editing == null, actions.onDecrease)
        val center = Modifier.weight(1f).heightIn(min = GTheme.spacing.touchTarget)
        if (editing != null) {
            Column(center, horizontalAlignment = Alignment.CenterHorizontally) { EditingValue(editing, actions) }
        } else {
            Column(
                center
                    .clickable(
                        enabled = !uiState.isSaving,
                        onClickLabel = WeightRecordTexts.TYPE_DIRECTLY,
                        role = Role.Button,
                        onClick = actions.onStartEditing,
                    ).semantics(mergeDescendants = true) {
                        if (value != null) contentDescription = "${WeightRecordTexts.TODAY_LABEL}, ${WeightRecordTexts.weightSpoken(value)}"
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (value == null) {
                    GText(WeightRecordTexts.NO_VALUE, style = GTheme.typography.input.wordWrap(), textAlign = TextAlign.Center)
                } else {
                    ValueRow { GText(WeightInput.display(value), style = GTheme.typography.hero) }
                    GText(notice ?: WeightRecordTexts.TAP_TO_TYPE, style = GTheme.typography.label, color = GTheme.colors.muted)
                }
            }
        }
        StepButton("plus", WeightRecordTexts.INCREASE, uiState.canIncrease && editing == null, actions.onIncrease)
    }
}

/** 큰 숫자와 그 옆의 단위. 보는 중과 고치는 중이 같은 틀을 쓴다 */
@Composable
private fun ValueRow(number: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.Bottom) {
        number()
        GText(
            WeightRecordTexts.UNIT,
            Modifier.padding(start = GTheme.spacing.tiny, bottom = GTheme.spacing.tiny),
            style = GTheme.typography.input,
            color = GTheme.colors.muted,
        )
    }
}

/**
 * 고치는 중인 숫자. 보는 중의 숫자와 같은 글씨, 같은 자리다. 들어오면 바로 키보드를 올리고 숫자 전체를 고른다. 그대로 치면 새 값으로 바뀐다.
 * 키보드의 완료나 포커스를 잃을 때 확정한다. 규칙에 어긋나면 고치는 상태로 남고 아래 줄에 이유를 보인다.
 */
@Composable
private fun ColumnScope.EditingValue(
    editing: WeightEditing,
    actions: WeightRecordActions,
) {
    val focusRequester = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    // 화면 회전에도 커서 자리가 남게 저장한다. 처음 들어올 때만 전체를 고른다
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(editing.text, TextRange(0, editing.text.length)))
    }
    // ViewModel이 글자를 거르면(두 번째 소수점 등) 보이는 값도 거른 값으로 맞춘다
    val shown = if (field.text == editing.text) field else TextFieldValue(editing.text, TextRange(editing.text.length))
    val underline = if (editing.error != null) GTheme.colors.danger else GTheme.colors.primary
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    ValueRow {
        BasicTextField(
            value = shown,
            onValueChange = {
                field = it
                if (it.text != editing.text) actions.onEditingChange(it.text)
            },
            modifier =
                Modifier
                    .widthIn(min = EDIT_MIN_WIDTH)
                    .width(IntrinsicSize.Min)
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        if (hadFocus && !state.isFocused) actions.onCommitEditing()
                        hadFocus = state.isFocused
                    }.drawBehind {
                        val y = size.height - EDIT_UNDERLINE.toPx() / 2
                        drawLine(underline, Offset(0f, y), Offset(size.width, y), EDIT_UNDERLINE.toPx())
                    }.semantics { contentDescription = WeightRecordTexts.TODAY_LABEL },
            textStyle = GTheme.typography.hero.copy(color = GTheme.colors.text, textAlign = TextAlign.Center),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { actions.onCommitEditing() }),
            cursorBrush = SolidColor(GTheme.colors.primaryInk),
        )
    }
    val error = editing.error
    if (error != null) {
        GText(
            WeightRecordTexts.inputError(error),
            style = GTheme.typography.label.wordWrap(),
            color = GTheme.colors.danger,
            textAlign = TextAlign.Center,
        )
    } else {
        // 글자 배율이 커서 두 줄이 되어도 낱말 가운데서 끊기지 않게 한다
        GText(
            WeightRecordTexts.EDITING_HINT,
            style = GTheme.typography.label.wordWrap(),
            color = GTheme.colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StepButton(
    icon: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(GTheme.spacing.buttonHeight)
            .background(GTheme.colors.neutral, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, null, tint = if (enabled) GTheme.colors.text else GTheme.colors.disabled)
    }
}
