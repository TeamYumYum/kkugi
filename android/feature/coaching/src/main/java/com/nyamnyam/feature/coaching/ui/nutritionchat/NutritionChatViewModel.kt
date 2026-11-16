package com.nyamnyam.feature.coaching.ui.nutritionchat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.coaching.data.NutritionChatRepository
import com.nyamnyam.feature.coaching.data.model.ChatFailure
import com.nyamnyam.feature.coaching.data.model.ChatUpdate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NutritionChatViewModel
    @Inject
    constructor(
        private val repository: NutritionChatRepository,
    ) : ViewModel() {
        private val state = MutableStateFlow(NutritionChatUiState())
        val uiState = state.asStateFlow()
        private var active: Job? = null
        private var currentId = 0L

        fun onDraftChanged(value: String) {
            state.update { it.copy(draft = value, validation = null) }
        }

        fun onAsk(question: String) {
            onDraftChanged(question)
            onSend()
        }

        fun onSend() {
            if (state.value.isSending) return
            val question = state.value.draft.trim()
            if (question.isEmpty() || question.codePointCount(0, question.length) > 1000) {
                state.update { it.copy(validation = "질문을 1~1,000자로 적어 주세요.") }
                return
            }
            val previousQuestion =
                state.value.turns
                    .lastOrNull()
                    ?.question
            val id = ++currentId
            state.update {
                it.copy(
                    draft = "",
                    validation = null,
                    isSending = true,
                    turns = it.turns.takeLast(19) + ChatTurn(id, question),
                )
            }
            active =
                viewModelScope.launch {
                    try {
                        repository.ask(question, previousQuestion).collect { update ->
                            when (update) {
                                is ChatUpdate.Answer -> change(id) { it.copy(answer = update.answer) }
                                is ChatUpdate.Done ->
                                    change(
                                        id,
                                    ) { it.copy(state = ChatReplyState.Completed, clarification = update.clarification) }
                                is ChatUpdate.Failed -> {
                                    change(id) {
                                        it.copy(
                                            state = ChatReplyState.Failed,
                                            notice = message(update.reason),
                                            resendable =
                                                update.reason in RESENDABLE,
                                        )
                                    }
                                    state.update {
                                        it.copy(
                                            loginRequired = update.reason == ChatFailure.Login,
                                            onboardingRequired =
                                                update.reason == ChatFailure.Onboarding,
                                        )
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        change(id) { it.copy(state = ChatReplyState.Failed, notice = message(ChatFailure.Other), resendable = true) }
                    } finally {
                        if (currentId == id) {
                            change(id) {
                                if (it.state ==
                                    ChatReplyState.Generating
                                ) {
                                    it.copy(state = ChatReplyState.Failed, notice = message(ChatFailure.Other), resendable = true)
                                } else {
                                    it
                                }
                            }
                            state.update { it.copy(isSending = false) }
                        }
                    }
                }
        }

        fun onCancel() {
            change(currentId) {
                if (it.state ==
                    ChatReplyState.Generating
                ) {
                    it.copy(state = ChatReplyState.Stopped, notice = "답변 생성을 멈췄어요. 표시된 내용은 완성된 답변이 아니에요.")
                } else {
                    it
                }
            }
            state.update { it.copy(isSending = false) }
            active?.cancel()
        }

        private fun change(
            id: Long,
            transform: (ChatTurn) -> ChatTurn,
        ) {
            state.update { it.copy(turns = it.turns.map { turn -> if (turn.id == id) transform(turn) else turn }) }
        }

        private fun message(reason: ChatFailure): String =
            when (reason) {
                ChatFailure.Network -> "연결을 확인한 뒤 다시 질문해 주세요."
                ChatFailure.Timeout -> "답변 시간이 지났어요. 질문을 나누어 다시 보내 주세요."
                ChatFailure.NotReady -> "답변 자료를 준비하고 있어요. 잠시 뒤 다시 질문해 주세요."
                ChatFailure.Login -> "로그인이 만료됐어요. 다시 로그인해 주세요."
                ChatFailure.Onboarding -> "프로필 설정을 마친 뒤 질문할 수 있어요."
                ChatFailure.Other -> "답변을 완료하지 못했어요. 다시 질문해 주세요."
            }
    }

private val RESENDABLE = setOf(ChatFailure.Network, ChatFailure.NotReady, ChatFailure.Other)
