package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.chat.NutritionChatSource
import com.nyamnyam.feature.coaching.data.model.ChatAnswer
import com.nyamnyam.feature.coaching.data.model.ChatCitation
import com.nyamnyam.feature.coaching.data.model.ChatFailure
import com.nyamnyam.feature.coaching.data.model.ChatUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class DefaultNutritionChatRepository
    @Inject
    constructor(
        private val source: NutritionChatSource,
    ) : NutritionChatRepository {
        override fun ask(
            question: String,
            previousQuestion: String?,
        ): Flow<ChatUpdate> =
            source
                .ask(question, previousQuestion)
                .map { frame ->
                    val data = frame.data
                    when (frame.event) {
                        "answer" ->
                            ChatUpdate.Answer(
                                ChatAnswer(
                                    requireNotNull(data.text),
                                    requireNotNull(data.citations).distinctBy { it.evidenceId }.map {
                                        ChatCitation(it.title, it.quote, it.sourceUrl)
                                    },
                                ),
                            )
                        "done" -> ChatUpdate.Done(data.clarification.orEmpty())
                        else -> ChatUpdate.Failed(reason(data.code))
                    }
                }.catch { e ->
                    if (e is ApiException) emit(ChatUpdate.Failed(reason(e.code))) else throw e
                }

        private fun reason(code: String?): ChatFailure =
            when (code) {
                "NETWORK" -> ChatFailure.Network
                "CHAT_TIMEOUT" -> ChatFailure.Timeout
                "RAG_NOT_READY" -> ChatFailure.NotReady
                "UNAUTHORIZED", "AUTH_TOKEN_EXPIRED", "AUTH_REFRESH_INVALID", "MEMBER_WITHDRAWN" -> ChatFailure.Login
                "MEMBER_NOT_ONBOARDED" -> ChatFailure.Onboarding
                else -> ChatFailure.Other
            }
    }
