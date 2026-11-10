package com.nyamnyam.feature.coaching.data.model

data class ChatCitation(
    val title: String,
    val quote: String,
    val sourceUrl: String,
)

data class ChatClaim(
    val text: String,
    val citations: List<ChatCitation>,
)

enum class ChatFailure { Network, Timeout, NotReady, Login, Onboarding, Other }

sealed interface ChatUpdate {
    data class Claim(
        val claim: ChatClaim,
    ) : ChatUpdate

    data class Done(
        val clarification: String,
    ) : ChatUpdate

    data class Failed(
        val reason: ChatFailure,
    ) : ChatUpdate
}
