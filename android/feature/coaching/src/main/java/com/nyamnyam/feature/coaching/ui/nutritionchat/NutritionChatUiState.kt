package com.nyamnyam.feature.coaching.ui.nutritionchat

import com.nyamnyam.feature.coaching.data.model.ChatAnswer

enum class ChatReplyState { Generating, Completed, Stopped, Failed }

data class ChatTurn(
    val id: Long,
    val question: String,
    val answer: ChatAnswer? = null,
    val clarification: String = "",
    val state: ChatReplyState = ChatReplyState.Generating,
    val notice: String = "",
    /** 같은 질문을 그대로 다시 보내면 나아질 수 있는 실패인가(연결·자료 준비·기타). 시간 초과·로그인·프로필은 아니다(S15P31E101-726) */
    val resendable: Boolean = false,
)

data class NutritionChatUiState(
    val draft: String = "",
    val turns: List<ChatTurn> = emptyList(),
    val isSending: Boolean = false,
    val validation: String? = null,
    val loginRequired: Boolean = false,
    val onboardingRequired: Boolean = false,
)
