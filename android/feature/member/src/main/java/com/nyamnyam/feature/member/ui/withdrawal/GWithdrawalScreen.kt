package com.nyamnyam.feature.member.ui.withdrawal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.ui.g.GMemberPage

@Composable
internal fun GWithdrawalScreen(
    uiState: WithdrawalUiState,
    actions: WithdrawalActions,
    modifier: Modifier = Modifier,
) {
    var acknowledged by rememberSaveable { mutableStateOf(false) }
    val busy = uiState.isWithdrawing || uiState.finished
    GMemberPage(
        modifier,
        title = "탈퇴하기",
        onBack = if (busy) null else actions.onBack,
        footer = {
            GButton(
                if (uiState.isWithdrawing) "탈퇴하는 중" else WithdrawalTexts.WITHDRAW,
                actions.onWithdraw,
                Modifier.fillMaxWidth(),
                enabled = acknowledged && !busy,
                tone = GButtonTone.Danger,
            )
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
            GCharacter("f-q", Modifier.size(60.dp), contentDescription = null)
            GText("정말 떠나요?\n꾸기가 기다릴게요", Modifier.weight(1f), style = GTheme.typography.title)
        }
        GText(WithdrawalTexts.HEADLINE)
        GCard(Modifier.fillMaxWidth()) {
            GText(WithdrawalTexts.DELETED_HEADER, style = GTheme.typography.section)
            WithdrawalTexts.DELETED_ITEMS.forEach { GText("· $it") }
        }
        GCard(Modifier.fillMaxWidth()) {
            GText(WithdrawalTexts.KEPT_HEADER, style = GTheme.typography.section)
            GText(WithdrawalTexts.KEPT_BODY)
        }
        GText(WithdrawalTexts.IRREVERSIBLE, color = GTheme.colors.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                acknowledged,
                { acknowledged = it },
                enabled = !busy,
                modifier = Modifier.semantics { contentDescription = "되돌릴 수 없다는 걸 확인했어요" },
            )
            GText("되돌릴 수 없다는 걸 확인했어요", Modifier.weight(1f))
        }
        if (uiState.failed) GText(WithdrawalTexts.FAILED, color = GTheme.colors.danger)
    }
    if (uiState.confirming) {
        AlertDialog(
            onDismissRequest = actions.onDismissConfirm,
            title = { GText(WithdrawalTexts.CONFIRM_TITLE, style = GTheme.typography.section) },
            text = {
                GText(
                    WithdrawalTexts.CONFIRM_DESCRIPTION + "\n" + WithdrawalTexts.CONFIRM_LOSS_KKUGI + "\n" +
                        WithdrawalTexts.CONFIRM_LOSS_RECORDS,
                )
            },
            confirmButton = { GButton(WithdrawalTexts.CONFIRM, actions.onConfirm, enabled = !busy, tone = GButtonTone.Danger) },
            dismissButton = { GButton(WithdrawalTexts.KEEP_USING, actions.onDismissConfirm, tone = GButtonTone.Outline) },
            containerColor = GTheme.colors.surface,
        )
    }
}
