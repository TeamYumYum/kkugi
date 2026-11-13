package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M2 인식 중과 촬영 오류 화면(E2 모양)의 구성과 버튼 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealPhotoScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun recognizingShowsPhotoTitleProgressAndClose() {
        var closes = 0
        composeRule.setContent {
            GTheme { MealPhotoRecognizingScreen(preview = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888), onClose = { closes++ }) }
        }

        composeRule.onNodeWithText("꾸기가 음식을\n살펴보는 중이에요").assertExists()
        // 기다리는 시간은 진행 막대로 드러내고 설명 문장은 두지 않는다
        composeRule.onNodeWithText("보통 몇 초면", substring = true).assertDoesNotExist()
        // 서버가 진행률을 주지 않으므로 시간이 지나면 90%에서 멈춘다
        val progress =
            composeRule
                .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
                .fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0.9f, progress.current, 0.001f)
        composeRule.onNodeWithContentDescription("닫기").performClick()
        assertEquals(1, closes)
    }

    @Test
    fun recognizingWithoutPhotoStillShowsScreen() {
        composeRule.setContent { GTheme { MealPhotoRecognizingScreen(preview = null, onClose = {}) } }

        composeRule.onNodeWithText("꾸기가 음식을\n살펴보는 중이에요").assertExists()
    }

    @Test
    fun retryableFailuresOfferRetryAndRetake() {
        listOf(MealPhotoMessage.NETWORK, MealPhotoMessage.UPLOAD_FAILED, MealPhotoMessage.NOT_ONBOARDED).forEach { message ->
            val calls = showError(message)
            composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
            composeRule.onAllNodesWithText("닫기").assertCountEquals(0)
            composeRule.onNodeWithText("다시 시도").performClick()
            composeRule.onAllNodesWithText("다시 고르기").assertCountEquals(0)
            composeRule.onNodeWithText("다시 찍기").performClick()
            assertEquals("$message", listOf("retry", "retake"), calls)
        }
    }

    @Test
    fun photoProblemsOfferRetakeAndClose() {
        listOf(
            MealPhotoMessage.UNSUPPORTED_TYPE,
            MealPhotoMessage.TOO_LARGE,
            MealPhotoMessage.UNREADABLE,
            MealPhotoMessage.PHOTO_REJECTED,
        ).forEach { message ->
            val calls = showError(message)
            composeRule.onAllNodesWithText("다시 시도").assertCountEquals(0)
            composeRule.onNodeWithText("다시 찍기").performClick()
            composeRule.onNodeWithText("닫기").performClick()
            assertEquals("$message", listOf("retake", "close"), calls)
        }
    }

    @Test
    fun galleryErrorsOfferRepickInsteadOfRetake() {
        sourceState.value = MealPhotoSource.GALLERY
        val retryable = showError(MealPhotoMessage.NETWORK)
        composeRule.onAllNodesWithText("다시 찍기").assertCountEquals(0)
        composeRule.onNodeWithText("다시 고르기").performClick()
        assertEquals(listOf("retake"), retryable)

        val problem = showError(MealPhotoMessage.PHOTO_REJECTED)
        composeRule.onAllNodesWithText("다시 찍기").assertCountEquals(0)
        composeRule.onNodeWithText("다시 고르기").performClick()
        composeRule.onNodeWithText("닫기").performClick()
        assertEquals(listOf("retake", "close"), problem)
    }

    @Test
    fun unavailableCameraOffersCloseOnly() {
        val calls = showError(MealPhotoMessage.CAMERA_UNAVAILABLE)

        composeRule.onAllNodesWithText("다시 시도").assertCountEquals(0)
        composeRule.onAllNodesWithText("다시 찍기").assertCountEquals(0)
        composeRule.onNodeWithText("닫기").performClick()
        assertEquals(listOf("close"), calls)
    }

    private val messageState = mutableStateOf(MealPhotoMessage.NETWORK)
    private val sourceState = mutableStateOf(MealPhotoSource.CAMERA)
    private val calls = mutableListOf<String>()
    private var shown = false

    /** 같은 화면에 메시지만 바꿔 보인다. setContent는 테스트마다 한 번만 부를 수 있다 */
    private fun showError(message: MealPhotoMessage): List<String> {
        calls.clear()
        messageState.value = message
        if (!shown) {
            shown = true
            composeRule.setContent {
                GTheme {
                    MealPhotoErrorScreen(
                        message = messageState.value,
                        onRetry = { calls += "retry" },
                        onRetake = { calls += "retake" },
                        onClose = { calls += "close" },
                        source = sourceState.value,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        return calls
    }
}
