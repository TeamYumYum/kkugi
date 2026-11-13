package com.nyamnyam.feature.coaching.data

import com.nyamnyam.feature.coaching.data.model.ChatUpdate
import kotlinx.coroutines.flow.Flow

interface NutritionChatRepository {
    fun ask(
        question: String,
        previousQuestion: String? = null,
    ): Flow<ChatUpdate>
}
