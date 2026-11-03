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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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

@Composable
internal fun GMemberRow(
    label: String,
    value: String = "",
    enabled: Boolean = true,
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
        if (onClick != null) GIcon("chev", null, tint = GTheme.colors.muted)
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

/** 시안의 요약 행을 누르면 입력 시트를 열어 실제 폼 값을 고친다. */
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
) {
    var open by rememberSaveable { mutableStateOf(false) }
    GMemberRow(label, display.ifEmpty { "입력해 주세요" }, enabled) { open = true }
    if (error != null) GText(error, color = GTheme.colors.danger)
    if (open) {
        GSheet({ open = false }, label) {
            GMemberField(
                label,
                value,
                onValueChange,
                enabled = enabled,
                error = error,
                suffix = suffix,
                keyboardOptions = keyboardOptions,
                visualTransformation = visualTransformation,
            )
            GButton("확인", { open = false }, Modifier.fillMaxWidth())
        }
    }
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
