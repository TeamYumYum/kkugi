package com.nyamnyam.feature.coaching.ui.nutritionchat

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonSize
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gWordWrap
import com.nyamnyam.feature.coaching.data.model.ChatCitation
import java.net.URI
import java.util.Locale

private const val MAX_QUESTION_LENGTH = 1000
private const val COUNTER_VISIBLE_FROM = 900

private data class Suggestion(
    val topic: String,
    val question: String,
)

private val Suggestions =
    listOf(
        Suggestion("오늘 기록", "오늘 단백질 충분히 먹었어요?"),
        Suggestion("오늘 기록", "오늘 남은 칼로리 알려 줘요"),
        Suggestion("지난주", "지난주 식단은 어땠어요?"),
        Suggestion("영양 상식", "운동 뒤에는 뭘 먹으면 좋아요?"),
    )

private data class StageLook(
    val pose: String,
    val line: String,
)

private fun ChatTurn.stageLook(): StageLook =
    when (state) {
        ChatReplyState.Generating -> StageLook("f-q", "음, 기록을 살펴보는 중이에요")
        ChatReplyState.Completed ->
            if (answer != null) StageLook("f-smile", "다 찾아봤어요!") else StageLook("f-idle", "조금만 더 알려 주세요")
        ChatReplyState.Stopped -> StageLook("f-calm", "답변을 멈췄어요")
        ChatReplyState.Failed -> StageLook("f-calm", "답변을 끝내지 못했어요")
    }

private val ChatTurn.hasReply: Boolean
    get() = answer != null || clarification.isNotBlank() || notice.isNotBlank() || state != ChatReplyState.Generating

@Composable
fun NutritionChatScreen(
    uiState: NutritionChatUiState,
    onDraftChanged: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    onAsk: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var shownCitations by remember { mutableStateOf<List<ChatCitation>?>(null) }
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .imePadding()
            .padding(horizontal = GTheme.spacing.gutter),
    ) {
        GAppBar("꾸기에게 묻기", onBack = onBack)
        val latest = uiState.turns.lastOrNull()
        if (latest == null) {
            EmptyChat(onAsk, Modifier.weight(1f))
        } else {
            ChatStage(latest, Modifier.padding(top = GTheme.spacing.small))
            ChatTurns(
                turns = uiState.turns,
                canRetry = !uiState.isSending,
                onRetry = onDraftChanged,
                onShowCitations = { shownCitations = it },
                modifier = Modifier.weight(1f),
            )
        }
        ChatInput(uiState, onDraftChanged, onSend, onCancel)
    }
    shownCitations?.let { citations ->
        GSheet(onDismiss = { shownCitations = null }, title = "이 답변의 근거") {
            citations.forEach { Citation(it) }
        }
    }
}

@Composable
private fun EmptyChat(
    onAsk: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = GTheme.spacing.gap),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GCharacter("wave", Modifier.size(104.dp))
        GText("안녕하세요, 꾸기예요", style = GTheme.typography.heading)
        GText("식단과 운동 기록을 함께 살펴볼게요", color = GTheme.colors.muted)
        Column(
            Modifier.padding(top = GTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            Suggestions.chunked(2).forEach { pair ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                ) {
                    pair.forEach { suggestion ->
                        GCard(
                            Modifier.weight(1f).fillMaxHeight(),
                            onClick = { onAsk(suggestion.question) },
                            contentPadding = PaddingValues(GTheme.spacing.gap),
                            verticalSpacing = GTheme.spacing.tiny,
                        ) {
                            GText(suggestion.topic, style = GTheme.typography.caption, color = GTheme.colors.primaryInk)
                            GText(suggestion.question, style = GTheme.typography.chip.gWordWrap())
                        }
                    }
                }
            }
        }
        GText("이 화면을 닫으면 대화가 사라져요.", style = GTheme.typography.caption, color = GTheme.colors.muted)
    }
}

@Composable
private fun ChatStage(
    turn: ChatTurn,
    modifier: Modifier = Modifier,
) {
    val look = turn.stageLook()
    val thinking = turn.state == ChatReplyState.Generating
    Row(
        modifier
            .fillMaxWidth()
            .background(GTheme.colors.primarySoft, RoundedCornerShape(GTheme.radius.hero))
            .animateContentSize()
            .padding(horizontal = GTheme.spacing.gap, vertical = if (thinking) GTheme.spacing.gap else GTheme.spacing.small)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GCharacter(look.pose, Modifier.size(if (thinking) 64.dp else 36.dp), contentDescription = null)
        Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            GText(look.line, style = GTheme.typography.label)
            if (thinking) ThinkingDots()
        }
    }
}

@Composable
private fun ThinkingDots() {
    val transition = rememberInfiniteTransition(label = "thinking")
    Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 600, delayMillis = index * 150), RepeatMode.Reverse),
                label = "dot",
            )
            Box(Modifier.size(6.dp).graphicsLayer { this.alpha = alpha }.background(GTheme.colors.primary, CircleShape))
        }
    }
}

@Composable
private fun ChatTurns(
    turns: List<ChatTurn>,
    canRetry: Boolean,
    onRetry: (String) -> Unit,
    onShowCitations: (List<ChatCitation>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    val latest = turns.last()
    LaunchedEffect(latest.id, latest.state, latest.hasReply) { list.animateScrollToItem(turns.lastIndex) }
    LazyColumn(
        modifier.fillMaxWidth(),
        state = list,
        contentPadding = PaddingValues(vertical = GTheme.spacing.gap),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        items(turns, key = { it.id }) { turn ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                GText(
                    turn.question,
                    Modifier
                        .align(Alignment.End)
                        .widthIn(max = 240.dp)
                        .background(
                            GTheme.colors.pinkSoft,
                            RoundedCornerShape(
                                topStart = GTheme.radius.field,
                                topEnd = GTheme.radius.field,
                                bottomEnd = GTheme.spacing.tiny,
                                bottomStart = GTheme.radius.field,
                            ),
                        ).padding(horizontal = GTheme.spacing.gap, vertical = 10.dp),
                    style = GTheme.typography.bubble.gWordWrap(),
                )
                if (turn.hasReply) Reply(turn, canRetry, onRetry, onShowCitations)
            }
        }
    }
}

@Composable
private fun Reply(
    turn: ChatTurn,
    canRetry: Boolean,
    onRetry: (String) -> Unit,
    onShowCitations: (List<ChatCitation>) -> Unit,
) {
    val body = GTheme.typography.body.gWordWrap()
    GCard(Modifier.fillMaxWidth()) {
        turn.answer?.let { answer ->
            GText(answer.text, style = body)
            if (answer.citations.isNotEmpty()) {
                GText(
                    "근거 ${answer.citations.size}개 보기",
                    Modifier
                        .clip(CircleShape)
                        .background(GTheme.colors.primarySoft)
                        .clickable(role = Role.Button) { onShowCitations(answer.citations) }
                        .padding(horizontal = GTheme.spacing.gap, vertical = 6.dp),
                    style = GTheme.typography.chip,
                    color = GTheme.colors.primaryInk,
                )
            }
        }
        if (turn.clarification.isNotBlank()) GText(turn.clarification, style = body)
        if (turn.notice.isNotBlank()) GText(turn.notice, style = body, color = GTheme.colors.danger)
        if (turn.state == ChatReplyState.Failed || turn.state == ChatReplyState.Stopped) {
            GButton(
                "질문 다시 적기",
                { onRetry(turn.question) },
                enabled = canRetry,
                tone = GButtonTone.Outline,
                size = GButtonSize.Small,
            )
        }
    }
}

@Composable
private fun ChatInput(
    uiState: NutritionChatUiState,
    onDraftChanged: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = GTheme.colors
    val question = uiState.draft.trim()
    val length = question.codePointCount(0, question.length)
    val tooLong = length > MAX_QUESTION_LENGTH
    val error = uiState.validation ?: if (tooLong) "질문은 1,000자까지 적을 수 있어요." else null
    val shape = RoundedCornerShape(GTheme.radius.card + GTheme.spacing.small)
    val inputStyle = GTheme.typography.input.copy(color = if (uiState.isSending) colors.muted else colors.text)
    Column(
        Modifier.fillMaxWidth().padding(vertical = GTheme.spacing.small),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .background(colors.surface, shape)
                .border(1.dp, if (error != null) colors.danger else colors.outline, shape)
                .padding(start = GTheme.spacing.medium, end = 6.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = uiState.draft,
                onValueChange = onDraftChanged,
                modifier = Modifier.weight(1f).semantics { contentDescription = "코칭 질문" },
                enabled = !uiState.isSending,
                textStyle = inputStyle,
                maxLines = 4,
                cursorBrush = SolidColor(colors.primaryInk),
                decorationBox = { innerTextField ->
                    Box {
                        if (uiState.draft.isEmpty()) {
                            GText(
                                if (uiState.isSending) "답변을 기다리는 중이에요" else "무엇이든 물어보세요",
                                style = inputStyle,
                                color = colors.muted,
                                maxLines = 1,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (length > COUNTER_VISIBLE_FROM) {
                GText(
                    String.format(Locale.KOREA, "%,d/1,000", length),
                    style = GTheme.typography.caption,
                    color = if (tooLong) colors.danger else colors.muted,
                )
            }
            if (uiState.isSending) {
                RoundAction("답변 생성 멈추기", onCancel, colors.ink) {
                    Box(Modifier.size(10.dp).background(colors.surface, RoundedCornerShape(2.dp)))
                }
            } else {
                val canSend = uiState.draft.isNotBlank() && !tooLong
                RoundAction("질문 보내기", onSend, if (canSend) colors.primary else colors.neutral, enabled = canSend) {
                    GIcon("send", null, tint = if (canSend) colors.surface else colors.muted, size = 16.dp)
                }
            }
        }
        if (error != null) GText(error, style = GTheme.typography.lbl, color = colors.danger)
    }
}

@Composable
private fun RoundAction(
    label: String,
    onClick: () -> Unit,
    color: Color,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Citation(citation: ChatCitation) {
    val uriHandler = LocalUriHandler.current
    var failedToOpen by remember(citation) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
        GText(citation.title, style = GTheme.typography.label)
        GText(citation.quote, style = GTheme.typography.caption.gWordWrap(), color = GTheme.colors.subtleText)
        val safeUrl =
            runCatching { URI(citation.sourceUrl) }.getOrNull()?.let { it.scheme in setOf("https", "http") && it.host != null } == true
        if (safeUrl) {
            GText(
                "출처 원문 열기",
                Modifier
                    .clickable(role = Role.Button) {
                        failedToOpen = runCatching { uriHandler.openUri(citation.sourceUrl) }.isFailure
                    }.padding(vertical = GTheme.spacing.small),
                style = GTheme.typography.label,
                color = GTheme.colors.primaryInk,
            )
        }
        if (failedToOpen) GText("출처를 열지 못했어요.", color = GTheme.colors.muted)
    }
}
