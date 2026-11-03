package com.nyamnyam.feature.meal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import java.math.BigDecimal
import java.math.RoundingMode

/** 식사 흐름의 스크롤과 입력 여백을 함께 유지한다. */
@Composable
internal fun GMealPage(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(title, onBack = onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(GTheme.spacing.gutter),
                verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                content = content,
            )
            if (snackbarHostState != null) SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
internal fun GMealLoading(text: String) {
    Column(
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        modifier =
            Modifier.semantics {
                liveRegion =
                    LiveRegionMode.Polite
            },
    ) {
        CircularProgressIndicator(color = GTheme.colors.primary)
        GText(text)
    }
}

@Composable
internal fun GMealButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    tone: GButtonTone = GButtonTone.Dark,
) {
    GButton(text, onClick, modifier, enabled && !loading, tone, leadingIcon = if (loading) ({ CircularProgressIndicator() }) else null)
}

@Composable
internal fun GMealBottomBar(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(GTheme.colors.surface).padding(GTheme.spacing.gutter),
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        content = content,
    )
}

@Composable
internal fun GMealField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    unit: String? = null,
    errorMessage: String? = null,
    description: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    GTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier.fillMaxWidth(),
        placeholder = placeholder,
        suffix = unit,
        isError = errorMessage != null,
        supportingText = errorMessage ?: description,
        keyboardOptions = keyboardOptions,
        enabled = enabled,
    )
}

@Composable
internal fun GMealNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    GCallout(text, modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun GMealDiscardDialog(
    title: String,
    description: String,
    onDismissRequest: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { GText(title, style = GTheme.typography.section) },
        text = { GText(description) },
        confirmButton = { GButton(confirmText, onConfirm) },
        dismissButton = { GButton(dismissText, onDismissRequest, tone = GButtonTone.Neutral) },
        containerColor = GTheme.colors.surface,
    )
}

internal fun BigDecimal.gKcal(): String = setScale(0, RoundingMode.HALF_UP).toPlainString()

internal fun BigDecimal.gGrams(): String = setScale(1, RoundingMode.HALF_UP).toPlainString()
