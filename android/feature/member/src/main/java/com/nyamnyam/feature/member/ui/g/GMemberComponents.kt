package com.nyamnyam.feature.member.ui.g

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.data.model.ProfileAvatar

/** G 회원 화면 공통 틀. 본문은 작은 화면과 큰 글씨에서도 스크롤한다. */
@Composable
internal fun GMemberPage(
    modifier: Modifier = Modifier,
    title: String? = null,
    onBack: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    footer: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        Column(Modifier.fillMaxSize()) {
            if (title != null) GAppBar(title, onBack = onBack)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(GTheme.spacing.gutter),
                verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                content = content,
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter, vertical = GTheme.spacing.small),
                verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                content = footer,
            )
            SnackbarHost(snackbarHostState)
        }
    }
}

/**
 * 이름과 값 한 줄.
 *
 * @param showChevron 다른 화면으로 가는 줄에만 화살표를 둔다. 확인 대화상자를 여는 동작(로그아웃)은 끈다
 */
@Composable
internal fun GMemberRow(
    label: String,
    value: String = "",
    enabled: Boolean = true,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = GTheme.spacing.touchTarget)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = GTheme.spacing.small),
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(label, Modifier.weight(1f), style = GTheme.typography.label)
        if (value.isNotEmpty()) GText(value, Modifier.weight(1f), color = GTheme.colors.muted)
        if (showChevron && onClick != null) GIcon("chev", null, tint = GTheme.colors.muted)
    }
}

/** G 입력의 비밀번호·날짜 변환과 요청 중 잠금을 지원한다. */
@Composable
internal fun GMemberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    error: String? = null,
    hint: String? = null,
    suffix: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    GTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier.fillMaxWidth(),
        suffix = suffix,
        isError = error != null,
        supportingText = error ?: hint,
        keyboardOptions = keyboardOptions,
        enabled = enabled,
        visualTransformation = visualTransformation,
    )
}

/**
 * 시안의 요약 행을 누르면 입력 시트를 열어 폼 값을 고친다.
 * 시트 안의 입력은 초안이다. "확인"이나 키보드의 완료를 눌러야 폼에 들어가고, 시트를 그냥 닫으면 버린다.
 * 전에는 글자를 칠 때마다 폼이 바뀌어, 바깥을 눌러 닫아도 치던 값이 남았다(S15P31E101-624 D9).
 * 시트를 열면 입력 칸에 초점을 주고 커서를 값 끝에 둔다. 빈 값으로는 확인할 수 없다.
 *
 * @param sanitize 폼이 받는 글자만 남기는 함수. 초안도 같은 규칙으로 거른다
 * @param limitHint 거른 글자가 있을 때 걸러지기 전 입력을 받아 칸을 빨갛게 하고 보일 이유를 돌려준다. 없으면 말없이 거른다(S15P31E101-741)
 */
@Composable
internal fun GMemberEditableRow(
    label: String,
    value: String,
    display: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true,
    error: String? = null,
    suffix: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    sanitize: (String) -> String = { it },
    validate: (String) -> String? = { null },
    limitHint: (String) -> String? = { null },
) {
    var open by rememberSaveable { mutableStateOf(false) }
    GMemberRow(label, display.ifEmpty { "입력해 주세요" }, enabled) { open = true }
    if (error != null) GText(error, color = GTheme.colors.danger)
    if (open) {
        GSheet({ open = false }, label) {
            var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
                mutableStateOf(TextFieldValue(value, TextRange(value.length)))
            }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            // 방금 친 글자가 걸러졌는지. 다음 입력이 걸러지지 않으면 지운다
            var limitMessage by remember { mutableStateOf<String?>(null) }
            val draftError = validate(draft.text)
            val canCommit = enabled && draft.text.isNotBlank() && draftError == null
            val commit = {
                if (canCommit) {
                    // 바꾼 것이 없으면 폼에 알리지 않는다. 알리면 고치지 않은 값의 오류 문구가 지워진다(리뷰 F10)
                    if (draft.text != value) onValueChange(draft.text)
                    open = false
                }
            }
            GSheetField(
                label = label,
                value = draft,
                onValueChange = { next ->
                    val clean = sanitize(next.text)
                    limitMessage = if (clean != next.text) limitHint(next.text) else null
                    // 걸러 낸 글자가 있으면 커서를 끝에 둔다. 걸러지기 전의 자리는 맞지 않는다
                    draft = if (clean == next.text) next else TextFieldValue(clean, TextRange(clean.length))
                },
                modifier = Modifier.focusRequester(focus),
                enabled = enabled,
                // 저장할 때 난 오류는 그 값을 그대로 둔 동안만 보인다
                error = limitMessage ?: draftError ?: error.takeIf { draft.text == value },
                suffix = suffix,
                keyboardOptions = keyboardOptions.copy(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commit() }),
                visualTransformation = visualTransformation,
            )
            GButton("확인", commit, Modifier.fillMaxWidth(), enabled = canCommit)
        }
    }
}

/**
 * 입력 시트의 입력 칸. 커서 자리를 정하려고 [TextFieldValue]를 받는다. 모양은 `GTextField`와 같다.
 * 시트 제목이 이미 이름을 보이므로 라벨은 그리지 않고 화면 읽기에만 알린다
 */
@Composable
private fun GSheetField(
    label: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    error: String?,
    suffix: String?,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    visualTransformation: VisualTransformation,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().heightIn(min = GTheme.spacing.inputHeight).semantics { contentDescription = label },
        enabled = enabled,
        textStyle = GTheme.typography.input,
        singleLine = true,
        isError = error != null,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        suffix = suffix?.let { { GText(it, color = GTheme.colors.muted) } },
        supportingText = error?.let { { GText(it, style = GTheme.typography.caption, color = GTheme.colors.danger) } },
        shape = RoundedCornerShape(GTheme.radius.field),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = GTheme.colors.surface,
                unfocusedContainerColor = GTheme.colors.surface,
                focusedBorderColor = GTheme.colors.primary,
                unfocusedBorderColor = GTheme.colors.line,
                cursorColor = GTheme.colors.primaryInk,
            ),
    )
}

internal fun ProfileAvatar.gPose(): String =
    when (this) {
        ProfileAvatar.FRONT -> "front"
        ProfileAvatar.IDLE -> "f-idle"
        ProfileAvatar.SMILE -> "f-smile"
        ProfileAvatar.SPARK -> "f-spark"
        ProfileAvatar.WINK -> "f-wink"
        ProfileAvatar.WOW -> "f-wow"
        ProfileAvatar.CALM -> "f-calm"
        ProfileAvatar.CURIOUS -> "f-q"
    }
