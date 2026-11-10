package com.nyamnyam.feature.coaching.ui.nutritionchat

import com.nyamnyam.feature.coaching.data.model.ChatClaim

enum class ChatReplyState { Generating, Completed, Stopped, Failed }

data class ChatTurn(
    val id: Long,
    val question: String,
    val claims: List<ChatClaim> = emptyList(),
    val clarification: String = "",
    val state: ChatReplyState = ChatReplyState.Generating,
    val notice: String = "",
)

data class NutritionChatUiState(
    val draft: String = "",
    val turns: List<ChatTurn> = emptyList(),
    val isSending: Boolean = false,
    val validation: String? = null,
    val loginRequired: Boolean = false,
    val onboardingRequired: Boolean = false,
)
