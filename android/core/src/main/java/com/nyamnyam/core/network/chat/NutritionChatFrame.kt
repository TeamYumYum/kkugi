package com.nyamnyam.core.network.chat

import com.nyamnyam.core.network.generated.model.NutritionChatEvent

/** SSE envelope. JSON data itself uses the generated server contract. */
data class NutritionChatFrame(
    val event: String,
    val data: NutritionChatEvent,
)
