package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GSectionHeading
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme

/** C2. 저장과 입력 검증은 기존 Actions가 처리한다. */
@Composable
fun GWeightRecordScreen(
    uiState: WeightRecordUiState,
    actions: WeightRecordActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar(WeightRecordTexts.TITLE, onBack = actions.onBack)
        SnackbarHost(snackbarHostState)
        when (uiState.status) {
            WeightRecordStatus.LOADING -> {
                CircularProgressIndicator()
                GText("체중 기록을 불러오는 중이에요")
            }
            WeightRecordStatus.LOAD_FAILED -> {
                GText(WeightRecordTexts.LOAD_FAILED)
                GButton(WeightRecordTexts.RETRY, actions.onRetryLoad)
            }
            WeightRecordStatus.LOADED -> {
                GText(WeightRecordTexts.TODAY_LABEL, color = GTheme.colors.muted)
                GText(uiState.value?.let(WeightRecordTexts::weightKg) ?: "아직 체중이 없어요", style = GTheme.typography.display)
                GCard(Modifier.fillMaxWidth()) {
                    val editing = uiState.editing
                    if (editing != null) {
                        GTextField(
                            value = editing.text,
                            onValueChange = actions.onEditingChange,
                            label = WeightRecordTexts.TODAY_LABEL,
                            suffix = WeightRecordTexts.UNIT,
                            isError = editing.error != null,
                            supportingText = editing.error?.let(WeightRecordTexts::inputError),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        GButton("입력 확인", actions.onCommitEditing, enabled = !uiState.isSaving)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                            GButton(
                                "− 0.1kg",
                                actions.onDecrease,
                                Modifier.weight(1f),
                                enabled = uiState.canDecrease,
                                tone = GButtonTone.Neutral,
                            )
                            GButton(
                                "+ 0.1kg",
                                actions.onIncrease,
                                Modifier.weight(1f),
                                enabled = uiState.canIncrease,
                                tone = GButtonTone.Neutral,
                            )
                        }
                        GButton(
                            WeightRecordTexts.TYPE_DIRECTLY,
                            actions.onStartEditing,
                            enabled = !uiState.isSaving,
                            tone = GButtonTone.Outline,
                        )
                    }
                    uiState.todayRecord?.let { GText(WeightRecordTexts.replaceNotice(it.weightKg)) }
                    uiState.saveError?.let { GText(WeightRecordTexts.saveError(it), color = GTheme.colors.danger) }
                    GButton(
                        if (uiState.isSaving) WeightRecordTexts.SAVING else "오늘 체중 기록",
                        actions.onSave,
                        Modifier.fillMaxWidth(),
                        enabled = uiState.canSave || (editing != null && !uiState.isSaving && uiState.exit == null),
                    )
                }
                GSectionHeading(WeightRecordTexts.RECENT)
                if (uiState.records.isEmpty()) GText(WeightRecordTexts.EMPTY, color = GTheme.colors.muted)
                uiState.records.forEach { record ->
                    GCard(Modifier.fillMaxWidth()) {
                        GText(WeightRecordTexts.dateLabel(record.date), color = GTheme.colors.muted)
                        GText(WeightRecordTexts.weightKg(record.weightKg), style = GTheme.typography.number)
                    }
                }
            }
        }
    }
}
