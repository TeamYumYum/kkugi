package com.nyamnyam.feature.workout.ui.g

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R

/** 보조 행동은 아래에 둬 큰 글씨에서도 제목과 행동이 너비를 다투지 않는다. */
@Composable
internal fun GWorkoutListItem(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val click = if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier
    GCard(modifier = modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter, vertical = 4.dp)) {
        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(click), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                prefix?.invoke()
                Column(Modifier.weight(1f)) {
                    GText(title, style = GTheme.typography.section, color = if (enabled) GTheme.colors.text else GTheme.colors.muted)
                    detail?.let { GText(it, color = GTheme.colors.muted) }
                }
                if (showChevron) GText("›", color = GTheme.colors.muted)
            }
            suffix?.invoke()
        }
    }
}

/** 저장 중 입력을 잠그는 기존 편집 정책을 G 입력 외형에 유지한다. */
@Composable
internal fun GWorkoutTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    unit: String? = null,
    errorMessage: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val description = label ?: unit ?: stringResource(R.string.exercise_search_label)
    GTextField(
        value = value,
        onValueChange = onValueChange,
        label = description,
        modifier = modifier,
        placeholder = placeholder.orEmpty(),
        suffix = unit,
        isError = errorMessage != null,
        supportingText = errorMessage,
        keyboardOptions = keyboardOptions,
        enabled = enabled,
        labelVisible = label != null,
    )
}

@Composable
internal fun GWorkoutQuantityPicker(
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    decreaseEnabled: Boolean,
    increaseEnabled: Boolean,
    isError: Boolean,
    decreaseLabel: String,
    increaseLabel: String,
    onValueClick: () -> Unit,
    valueClickLabel: String,
    valueContentDescription: String,
    modifier: Modifier = Modifier,
) {
    GCard(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onDecrease, enabled = decreaseEnabled) {
                GIcon("minus", decreaseLabel)
            }
            TextButton(
                onClick = onValueClick,
                modifier =
                    Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                        contentDescription = "$valueContentDescription, $valueClickLabel"
                    },
            ) {
                GText(value, style = GTheme.typography.number, color = if (isError) GTheme.colors.danger else GTheme.colors.text)
            }
            IconButton(onClick = onIncrease, enabled = increaseEnabled) {
                GIcon("plus", increaseLabel)
            }
        }
    }
}
