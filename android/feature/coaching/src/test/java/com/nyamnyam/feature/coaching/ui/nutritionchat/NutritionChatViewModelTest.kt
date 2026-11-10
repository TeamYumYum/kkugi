package com.nyamnyam.feature.coaching.ui.nutritionchat

import com.nyamnyam.feature.coaching.data.NutritionChatRepository
import com.nyamnyam.feature.coaching.data.model.ChatCitation
import com.nyamnyam.feature.coaching.data.model.ChatClaim
import com.nyamnyam.feature.coaching.data.model.ChatFailure
import com.nyamnyam.feature.coaching.data.model.ChatUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NutritionChatViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After fun teardown() {
        Dispatchers.resetMain()
    }

    private class Repo(
        var response: Flow<ChatUpdate>,
    ) : NutritionChatRepository {
        val questions = mutableListOf<String>()

        override fun ask(question: String): Flow<ChatUpdate> {
            questions += question
            return response
        }
    }

    private val claim = ChatClaim("답변", listOf(ChatCitation("제목", "발췌", "https://example.org")))

    @Test fun invalidQuestionAndDuplicateSend() =
        runTest(dispatcher) {
            val repo = Repo(flow { awaitCancellation() })
            val vm = NutritionChatViewModel(repo)
            vm.onSend()
            vm.onDraftChanged("가".repeat(1001))
            vm.onSend()
            runCurrent()
            assertTrue(repo.questions.isEmpty())
            assertNotNull(vm.uiState.value.validation)
            vm.onDraftChanged("  영양 질문  ")
            vm.onSend()
            vm.onSend()
            runCurrent()
            assertEquals(listOf("영양 질문"), repo.questions)
            vm.onCancel()
            runCurrent()
        }

    @Test fun answerAndClarification() =
        runTest(dispatcher) {
            val repo = Repo(flowOf(ChatUpdate.Claim(claim), ChatUpdate.Done("")))
            val vm = NutritionChatViewModel(repo)
            vm.onDraftChanged("첫 질문")
            vm.onSend()
            advanceUntilIdle()
            assertEquals(
                claim,
                vm.uiState.value.turns
                    .single()
                    .claims
                    .single(),
            )
            assertEquals(
                ChatReplyState.Completed,
                vm.uiState.value.turns
                    .single()
                    .state,
            )
            repo.response = flowOf(ChatUpdate.Done("먹은 양을 알려 주세요"))
            vm.onDraftChanged("다음 질문")
            vm.onSend()
            advanceUntilIdle()
            assertEquals(
                "먹은 양을 알려 주세요",
                vm.uiState.value.turns
                    .last()
                    .clarification,
            )
            assertFalse(vm.uiState.value.isSending)
        }

    @Test fun cancelPreservesPartialAsIncompleteAndCancelsUpstream() =
        runTest(dispatcher) {
            var cancelled = false
            val repo =
                Repo(
                    flow {
                        try {
                            emit(ChatUpdate.Claim(claim))
                            awaitCancellation()
                        } finally {
                            cancelled = true
                        }
                    },
                )
            val vm = NutritionChatViewModel(repo)
            vm.onDraftChanged("질문")
            vm.onSend()
            runCurrent()
            vm.onCancel()
            runCurrent()
            assertTrue(cancelled)
            assertFalse(vm.uiState.value.isSending)
            assertEquals(
                ChatReplyState.Stopped,
                vm.uiState.value.turns
                    .single()
                    .state,
            )
            assertEquals(
                1,
                vm.uiState.value.turns
                    .single()
                    .claims.size,
            )
            repo.response = flowOf(ChatUpdate.Done("확인할 입력"))
            vm.onDraftChanged("새 질문")
            vm.onSend()
            advanceUntilIdle()
            assertEquals(
                ChatReplyState.Completed,
                vm.uiState.value.turns
                    .last()
                    .state,
            )
        }

    @Test fun failedPartialIsNotCompletedAndAuthFailureIsSeparate() =
        runTest(dispatcher) {
            val repo = Repo(flowOf(ChatUpdate.Claim(claim), ChatUpdate.Failed(ChatFailure.Timeout)))
            val vm = NutritionChatViewModel(repo)
            vm.onDraftChanged("질문")
            vm.onSend()
            advanceUntilIdle()
            assertEquals(
                ChatReplyState.Failed,
                vm.uiState.value.turns
                    .single()
                    .state,
            )
            assertTrue(
                vm.uiState.value.turns
                    .single()
                    .notice
                    .contains("시간"),
            )
            repo.response = flowOf(ChatUpdate.Failed(ChatFailure.Login))
            vm.onDraftChanged("질문")
            vm.onSend()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.loginRequired)
        }
}
