package com.nyamnyam.feature.member.ui.withdrawal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiDialogLossList
import com.nyamnyam.designsystem.component.KkugiListHeader
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 안내 문단 사이 간격 */
private val SECTION_GAP = 12.dp

/** 탈퇴 화면이 받는 사용자 동작. */
class WithdrawalActions(
    val onBack: () -> Unit = {},
    val onWithdraw: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onDismissConfirm: () -> Unit = {},
)

/**
 * 탈퇴 안내 화면(REQ-MEMBER-10, S15P31E101-286 설계 결정 1·2). 상태와 콜백만 받는 무상태 화면이다(규칙 screen-no-viewmodel-param).
 * 지워지는 데이터, 남는 데이터, 되돌릴 수 없다는 사실을 먼저 보이고, 아래의 "탈퇴하기"를 누르면 확인 대화상자를 연다(화면 설계 `my-leave`).
 * 대화상자의 "탈퇴하기"만 [WithdrawalActions.onConfirm]을 부른다.
 */
@Composable
fun WithdrawalScreen(
    uiState: WithdrawalUiState,
    actions: WithdrawalActions,
    modifier: Modifier = Modifier,
) {
    val gutter = KkugiTheme.spacing.globalGutter
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(title = WithdrawalTexts.TITLE, onBack = actions.onBack)
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SECTION_GAP),
        ) {
            Text(
                text = WithdrawalTexts.HEADLINE,
                modifier = Modifier.padding(horizontal = gutter).semantics { heading() },
                color = KkugiTheme.colors.fgNeutral,
                style = KkugiTheme.typography.t6,
            )
            KkugiListHeader(text = WithdrawalTexts.DELETED_HEADER)
            WithdrawalTexts.DELETED_ITEMS.forEach { item ->
                Text(
                    text = "· $item",
                    modifier = Modifier.padding(horizontal = gutter),
                    color = KkugiTheme.colors.fgNeutral,
                    style = KkugiTheme.typography.t4,
                )
            }
            KkugiListHeader(text = WithdrawalTexts.KEPT_HEADER)
            Text(
                text = WithdrawalTexts.KEPT_BODY,
                modifier = Modifier.padding(horizontal = gutter),
                color = KkugiTheme.colors.fgNeutral,
                style = KkugiTheme.typography.t4,
            )
            KkugiCallout(
                text = WithdrawalTexts.IRREVERSIBLE,
                modifier = Modifier.padding(horizontal = gutter),
                tone = KkugiCalloutTone.Warning,
            )
            if (uiState.failed) {
                Text(
                    text = WithdrawalTexts.FAILED,
                    modifier = Modifier.padding(horizontal = gutter),
                    color = KkugiTheme.colors.fgCritical,
                    style = KkugiTheme.typography.t4,
                )
            }
        }
        KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
            KkugiButton(
                text = WithdrawalTexts.WITHDRAW,
                onClick = actions.onWithdraw,
                modifier = Modifier.weight(1f),
                variant = KkugiButtonVariant.CriticalSolid,
                enabled = !uiState.finished,
                loading = uiState.isWithdrawing,
            )
        }
    }
    if (uiState.confirming) {
        KkugiAlertDialog(
            title = WithdrawalTexts.CONFIRM_TITLE,
            description = WithdrawalTexts.CONFIRM_DESCRIPTION,
            onDismissRequest = actions.onDismissConfirm,
            confirmText = WithdrawalTexts.CONFIRM,
            onConfirm = actions.onConfirm,
            dismissText = WithdrawalTexts.KEEP_USING,
        ) {
            KkugiDialogLossList(
                listOf(
                    KkugiIcons.leaf to WithdrawalTexts.CONFIRM_LOSS_KKUGI,
                    KkugiIcons.flameFill to WithdrawalTexts.CONFIRM_LOSS_RECORDS,
                ),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun WithdrawalScreenPreview() {
    KkugiTheme {
        WithdrawalScreen(uiState = WithdrawalUiState(), actions = WithdrawalActions())
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun WithdrawalScreenFailedPreview() {
    KkugiTheme {
        WithdrawalScreen(uiState = WithdrawalUiState(failed = true), actions = WithdrawalActions())
    }
}
