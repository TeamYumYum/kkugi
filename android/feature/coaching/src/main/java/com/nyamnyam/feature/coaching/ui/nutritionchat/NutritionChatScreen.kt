package com.nyamnyam.feature.coaching.ui.nutritionchat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.ChatCitation
import java.net.URI

@Composable
fun NutritionChatScreen(
    uiState: NutritionChatUiState,
    onDraftChanged: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    LaunchedEffect(uiState.turns.lastOrNull()?.id) {
        if (uiState.turns.isNotEmpty()) list.animateScrollToItem(uiState.turns.size)
    }
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .imePadding()
            .padding(horizontal = GTheme.spacing.gutter),
    ) {
        GAppBar("꾸기에게 묻기", onBack = onBack)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                    GCharacter("f-smile", Modifier.size(44.dp), contentDescription = null)
                    Column {
                        GText("식단과 운동에 대해 물어보세요", style = GTheme.typography.section)
                        GText("오늘의 기록이나 지난주 기록을 함께 살펴볼 수 있어요.", color = GTheme.colors.muted)
                    }
                }
                GText("이 화면을 닫으면 대화가 사라져요.", style = GTheme.typography.caption, color = GTheme.colors.muted)
            }
            items(uiState.turns, key = { it.id }) { turn ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                    GText(
                        turn.question,
                        Modifier
                            .align(Alignment.End)
                            .widthIn(max = 300.dp)
                            .background(GTheme.colors.ink, RoundedCornerShape(GTheme.radius.card))
                            .padding(GTheme.spacing.gap),
                        color = GTheme.colors.surface,
                    )
                    GCard(Modifier.fillMaxWidth()) {
                        GText("꾸기", style = GTheme.typography.label, color = GTheme.colors.primaryInk)
                        turn.answer?.let { answer ->
                            GText(answer.text)
                            if (answer.citations.isNotEmpty()) Citations(answer.citations)
                        }
                        if (turn.clarification.isNotBlank()) GText(turn.clarification)
                        if (turn.state == ChatReplyState.Generating) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(Modifier.size(18.dp), color = GTheme.colors.primaryInk)
                                GText("답변을 준비하고 있어요", color = GTheme.colors.muted)
                            }
                        }
                        if (turn.notice.isNotBlank()) GText(turn.notice, color = GTheme.colors.danger)
                        if (turn.state == ChatReplyState.Failed || turn.state == ChatReplyState.Stopped) {
                            GButton("질문 다시 적기", { onDraftChanged(turn.question) }, enabled = !uiState.isSending, tone = GButtonTone.Outline)
                        }
                    }
                }
            }
        }
        val normalizedQuestion = uiState.draft.trim()
        val length = normalizedQuestion.codePointCount(0, normalizedQuestion.length)
        Column(
            Modifier.fillMaxWidth().padding(vertical = GTheme.spacing.small),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            GTextField(
                uiState.draft,
                onDraftChanged,
                "코칭 질문",
                placeholder = "식단과 운동에 대해 물어보세요",
                labelVisible = false,
                enabled = !uiState.isSending,
                suffix = "$length/1,000",
                isError = length > 1000 || uiState.validation != null,
                supportingText = uiState.validation ?: if (length > 1000) "질문은 1,000자까지 적을 수 있어요." else null,
            )
            if (uiState.isSending) {
                GButton("답변 생성 멈추기", onCancel, Modifier.fillMaxWidth(), tone = GButtonTone.Outline)
            } else {
                GButton("질문 보내기", onSend, Modifier.fillMaxWidth(), enabled = uiState.draft.isNotBlank() && length <= 1000)
            }
        }
    }
}

@Composable
private fun Citations(citations: List<ChatCitation>) {
    var expanded by remember(citations) { mutableStateOf(false) }
    val label = if (expanded) "출처 접기" else "출처 보기"
    TextButton({ expanded = !expanded }) {
        GText("$label · ${citations.size}개", color = GTheme.colors.primaryInk, style = GTheme.typography.caption)
    }
    if (expanded) citations.forEach { Citation(it) }
}

@Composable
private fun Citation(citation: ChatCitation) {
    val uriHandler = LocalUriHandler.current
    var failedToOpen by remember(citation) { mutableStateOf(false) }
    GText(citation.title, style = GTheme.typography.label)
    GText(citation.quote, style = GTheme.typography.caption)
    val safeUrl =
        runCatching { URI(citation.sourceUrl) }.getOrNull()?.let { it.scheme in setOf("https", "http") && it.host != null } == true
    if (safeUrl) {
        TextButton({
            failedToOpen = runCatching { uriHandler.openUri(citation.sourceUrl) }.isFailure
        }) { GText("출처 원문 열기", color = GTheme.colors.primaryInk) }
    }
    if (failedToOpen) GText("출처를 열지 못했어요.", color = GTheme.colors.muted)
}
