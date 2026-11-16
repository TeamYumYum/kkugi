package com.nyamnyam.feature.coaching.ui.nutritionchat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.ChatAnswer
import com.nyamnyam.feature.coaching.data.model.ChatCitation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NutritionChatScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        state: NutritionChatUiState,
        onDraftChanged: (String) -> Unit = {},
        onSend: () -> Unit = {},
        onCancel: () -> Unit = {},
        onAsk: (String) -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        compose.setContent { GTheme { NutritionChatScreen(state, onDraftChanged, onSend, onCancel, onAsk, onBack) } }
    }

    @Test fun emptyStateOffersSuggestionsThatAskImmediately() {
        val asked = mutableListOf<String>()
        show(NutritionChatUiState(), onAsk = { asked += it })
        compose.onNodeWithText("안녕하세요, 꾸기예요").assertIsDisplayed()
        compose.onNodeWithText("이 화면을 닫으면 대화가 사라져요.").assertExists()
        compose.onNodeWithText("지난주 식단은 어땠어요?").performClick()
        assertEquals(listOf("지난주 식단은 어땠어요?"), asked)
    }

    @Test fun surroundingWhitespaceDoesNotBlockAValidThousandCharacterQuestion() {
        show(NutritionChatUiState(draft = " " + "가".repeat(1000) + " "))
        compose.onNodeWithContentDescription("질문 보내기").assertIsEnabled()
    }

    @Test fun questionInputSendAndBackAreReachable() {
        var typed = ""
        var sent = 0
        var back = 0
        show(NutritionChatUiState(draft = "질문"), onDraftChanged = { typed = it }, onSend = { sent++ }, onBack = { back++ })
        compose.onNodeWithContentDescription("코칭 질문").performTextInput("추가")
        compose.onNodeWithContentDescription("질문 보내기").performClick()
        compose.onNodeWithContentDescription("뒤로").performClick()
        assertEquals(1, sent)
        assertEquals(1, back)
        assertTrue(typed.contains("추가"))
    }

    @Test fun generatingStateOffersCancelAndDisablesInput() {
        var cancelled = 0
        show(NutritionChatUiState(isSending = true, turns = listOf(ChatTurn(1, "질문"))), onCancel = { cancelled++ })
        compose.onNodeWithContentDescription("코칭 질문").assertIsNotEnabled()
        compose.onNodeWithText("음, 기록을 살펴보는 중이에요").assertIsDisplayed()
        compose.onNodeWithContentDescription("답변 생성 멈추기").performClick()
        assertEquals(1, cancelled)
    }

    @Test fun answerShowsCitationsInSheet() {
        val turn =
            ChatTurn(
                1,
                "질문",
                answer = ChatAnswer("검증된 답변", listOf(ChatCitation("자료 제목", "실제 발췌", "https://example.org"))),
                state = ChatReplyState.Completed,
            )
        show(NutritionChatUiState(turns = listOf(turn)))
        compose.onNodeWithText("검증된 답변").assertIsDisplayed()
        compose.onNodeWithText("실제 발췌").assertDoesNotExist()
        compose.onNodeWithText("근거 1개 보기").performClick()
        compose.onNodeWithText("자료 제목").assertExists()
        compose.onNodeWithText("실제 발췌").assertExists()
        compose.onNodeWithText("출처 원문 열기").assertExists()
    }

    @Test fun failedPartialRemainsIncomplete() {
        val turn = ChatTurn(1, "질문", state = ChatReplyState.Failed, notice = "답변을 완료하지 못했어요.")
        show(NutritionChatUiState(turns = listOf(turn)))
        compose.onNodeWithText("답변을 끝내지 못했어요").assertDoesNotExist()
        compose.onNodeWithText("답변을 완료하지 못했어요.").assertIsDisplayed()
        compose.onNodeWithText("질문 다시 적기").assertExists()
    }

    /** S15P31E101-726. 다시 보낼 수 있는 실패는 같은 질문을 한 번에 다시 보낸다 */
    @Test fun resendableFailureAsksTheSameQuestionAgain() {
        val asked = mutableListOf<String>()
        val turn = ChatTurn(1, "남은 칼로리", state = ChatReplyState.Failed, notice = "잠시 뒤 다시 질문해 주세요.", resendable = true)
        show(NutritionChatUiState(turns = listOf(turn)), onAsk = { asked += it })
        compose.onNodeWithText("다시 보내기").performClick()
        assertEquals(listOf("남은 칼로리"), asked)
    }

    @Test fun nonResendableFailureOnlyOffersRewrite() {
        val turn = ChatTurn(1, "질문", state = ChatReplyState.Failed, notice = "질문을 나누어 다시 보내 주세요.")
        show(NutritionChatUiState(turns = listOf(turn)))
        compose.onNodeWithText("다시 보내기").assertDoesNotExist()
        compose.onNodeWithText("질문 다시 적기").assertExists()
    }

    @Test fun completedAnswerHidesTheStatusBand() {
        val turn = ChatTurn(1, "질문", answer = ChatAnswer("검증된 답변", emptyList()), state = ChatReplyState.Completed)
        show(NutritionChatUiState(turns = listOf(turn)))
        compose.onNodeWithText("검증된 답변").assertIsDisplayed()
        compose.onNodeWithText("다 찾아봤어요!").assertDoesNotExist()
    }

    @Test fun counterAppearsOnlyNearTheLimit() {
        show(NutritionChatUiState(draft = "가".repeat(10)))
        compose.onNodeWithText("10/1,000").assertDoesNotExist()
    }

    @Test fun counterShowsWhenTheDraftIsLong() {
        show(NutritionChatUiState(draft = "가".repeat(950)))
        compose.onNodeWithText("950/1,000").assertExists()
    }
}
