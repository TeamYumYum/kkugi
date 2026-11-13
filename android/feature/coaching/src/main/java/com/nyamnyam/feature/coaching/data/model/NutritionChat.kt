package com.nyamnyam.feature.coaching.data.model

data class ChatCitation(
    val title: String,
    val quote: String,
    val sourceUrl: String,
)

data class ChatAnswer(
    val text: String,
    val citations: List<ChatCitation>,
)

enum class ChatFailure { Network, Timeout, NotReady, Login, Onboarding, Other }

sealed interface ChatUpdate {
    data class Answer(
        val answer: ChatAnswer,
    ) : ChatUpdate

    data class Done(
        val clarification: String,
    ) : ChatUpdate

    data class Failed(
        val reason: ChatFailure,
    ) : ChatUpdate
}
