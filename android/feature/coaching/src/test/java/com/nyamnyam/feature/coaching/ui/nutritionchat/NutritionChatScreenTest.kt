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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NutritionChatScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun surroundingWhitespaceDoesNotBlockAValidThousandCharacterQuestion() {
        compose.setContent { GTheme { NutritionChatScreen(NutritionChatUiState(draft = " " + "가".repeat(1000) + " "), {}, {}, {}, {}) } }
        compose.onNodeWithText("질문 보내기").assertIsEnabled()
    }

    @Test fun questionInputSendAndBackAreReachable() {
        var typed = ""
        var sent = 0
        var back = 0
        compose.setContent {
            GTheme {
                NutritionChatScreen(
                    NutritionChatUiState(draft = "질문"),
                    { typed = it },
                    { sent++ },
                    {},
                    { back++ },
                )
            }
        }
        compose.onNodeWithContentDescription("코칭 질문").performTextInput("추가")
        compose.onNodeWithText("질문 보내기").performClick()
        compose.onNodeWithContentDescription("뒤로").performClick()
        assertEquals(1, sent)
        assertEquals(1, back)
        org.junit.Assert.assertTrue(typed.contains("추가"))
    }

    @Test fun generatingStateOffersCancelAndDisablesInput() {
        var cancelled = 0
        compose.setContent {
            GTheme {
                NutritionChatScreen(
                    NutritionChatUiState(isSending = true, turns = listOf(ChatTurn(1, "질문"))),
                    {},
                    {},
                    { cancelled++ },
                    {},
                )
            }
        }
        compose.onNodeWithContentDescription("코칭 질문").assertIsNotEnabled()
        compose.onNodeWithText("답변 생성 멈추기").performClick()
        assertEquals(1, cancelled)
    }

    @Test fun answerAndCitationExpandWithoutOpeningExternalSite() {
        val turn =
            ChatTurn(
                1,
                "질문",
                answer = ChatAnswer("검증된 답변", listOf(ChatCitation("자료 제목", "실제 발췌", "https://example.org"))),
                state = ChatReplyState.Completed,
            )
        compose.setContent { GTheme { NutritionChatScreen(NutritionChatUiState(turns = listOf(turn)), {}, {}, {}, {}) } }
        compose.onNodeWithText("검증된 답변").assertIsDisplayed()
        compose.onNodeWithText("실제 발췌").assertDoesNotExist()
        compose.onNodeWithText("출처 보기 · 1개").performClick()
        compose.onNodeWithText("자료 제목").assertExists()
        compose.onNodeWithText("실제 발췌").assertExists()
        compose.onNodeWithText("출처 원문 열기").assertExists()
        compose.onNodeWithText("출처 접기 · 1개").performClick()
        compose.onNodeWithText("실제 발췌").assertDoesNotExist()
    }

    @Test fun failedPartialRemainsIncomplete() {
        val turn = ChatTurn(1, "질문", state = ChatReplyState.Failed, notice = "답변을 완료하지 못했어요.")
        compose.setContent { GTheme { NutritionChatScreen(NutritionChatUiState(turns = listOf(turn)), {}, {}, {}, {}) } }
        compose.onNodeWithText("답변을 완료하지 못했어요.").assertExists()
        compose.onNodeWithText("질문 다시 적기").assertExists()
    }
}
