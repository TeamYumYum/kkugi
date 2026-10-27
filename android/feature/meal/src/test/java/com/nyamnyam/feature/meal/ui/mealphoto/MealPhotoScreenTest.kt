package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.RecognizedFood
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class MealPhotoScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val preview = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
    private var took = 0
    private var picked = 0
    private var sent = 0
    private val state = mutableStateOf(MealPhotoUiState())

    private fun setContent(initial: MealPhotoUiState) {
        state.value = initial
        composeRule.setContent {
            KkugiTheme {
                MealPhotoScreen(
                    uiState = state.value,
                    actions = MealPhotoActions(onTakePhoto = { took++ }, onPickPhoto = { picked++ }, onSend = { sent++ }),
                )
            }
        }
    }

    @Test
    fun emptyStateOffersCameraAndAlbum() {
        setContent(MealPhotoUiState())

        composeRule.onNodeWithText(text(R.string.meal_photo_empty_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_take)).performClick()
        composeRule.onNodeWithText(text(R.string.meal_photo_pick)).performClick()
        assertEquals(1, took)
        assertEquals(1, picked)
        composeRule.onAllNodesWithText(text(R.string.meal_photo_send)).assertCountEquals(0)

        state.value = MealPhotoUiState(status = MealPhotoStatus.READING)
        composeRule.onNodeWithText(text(R.string.meal_photo_reading)).assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_take)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.meal_photo_pick)).assertIsNotEnabled()
    }

    @Test
    fun readyAndUploadingStates() {
        setContent(MealPhotoUiState(status = MealPhotoStatus.READY, preview = preview))

        composeRule.onNodeWithContentDescription(text(R.string.meal_photo_preview_description)).assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_retake)).performClick()
        composeRule.onNodeWithText(text(R.string.meal_photo_repick)).performClick()
        composeRule.onNodeWithText(text(R.string.meal_photo_send)).performClick()
        assertEquals(listOf(1, 1, 1), listOf(took, picked, sent))

        state.value = MealPhotoUiState(status = MealPhotoStatus.UPLOADING, preview = preview)
        composeRule.onNodeWithText(text(R.string.meal_photo_uploading)).assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_retake)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.meal_photo_repick)).assertIsNotEnabled()
        // 보내는 중에는 버튼 글자 대신 진행 표시가 나와 다시 누를 수 없다
        composeRule.onAllNodesWithText(text(R.string.meal_photo_send)).assertCountEquals(0)
        assertEquals(1, sent)
    }

    @Test
    fun recognizedResultIsNotShownAsSaved() {
        val foods =
            listOf(
                RecognizedFood(1, "쌀밥", true, 210, BigDecimal("273"), BigDecimal("59.0"), BigDecimal("5.3"), BigDecimal("0.6")),
                RecognizedFood(2, "집 반찬", false, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
            )
        setContent(MealPhotoUiState(status = MealPhotoStatus.RECOGNIZED, preview = preview, foods = foods))

        composeRule.onNodeWithText(text(R.string.meal_photo_recognized_title, 2)).performScrollTo().assertExists()
        composeRule.onNodeWithText("쌀밥").performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_food_amount, 210, "273")).performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_food_macros, "59.0", "5.3", "0.6")).performScrollTo().assertExists()
        composeRule.onNodeWithText("집 반찬").performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_food_unlisted)).performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_not_saved)).performScrollTo().assertExists()
        // 저장·확정처럼 보이는 행동과 다시 보내기를 두지 않고, 다른 사진으로 새로 시작하게만 한다
        listOf("저장", "저장하기", "확인", text(R.string.meal_photo_send), text(R.string.meal_photo_resend)).forEach {
            composeRule.onAllNodesWithText(it).assertCountEquals(0)
        }
        composeRule.onNodeWithText(text(R.string.meal_photo_take)).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.meal_photo_pick)).assertIsEnabled()
    }

    @Test
    fun failureMessagesAreDistinct() {
        setContent(MealPhotoUiState(status = MealPhotoStatus.READY, preview = preview, message = MealPhotoMessage.NETWORK))
        composeRule.onNodeWithText(text(R.string.meal_photo_network)).assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_resend)).performClick()
        assertEquals(1, sent)

        state.value = MealPhotoUiState(status = MealPhotoStatus.NOT_RECOGNIZED, preview = preview)
        composeRule.onNodeWithText(text(R.string.meal_photo_not_recognized)).assertExists()
        composeRule.onAllNodesWithText(text(R.string.meal_photo_network)).assertCountEquals(0)

        state.value = MealPhotoUiState(message = MealPhotoMessage.TOO_LARGE)
        composeRule.onNodeWithText(text(R.string.meal_photo_too_large)).assertExists()
        composeRule.onAllNodesWithText(text(R.string.meal_photo_not_recognized)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.meal_photo_resend)).assertCountEquals(0)
    }

    @Test
    fun everyMessageHasItsOwnText() {
        setContent(MealPhotoUiState())
        val shown =
            MealPhotoMessage.entries.map { message ->
                state.value = MealPhotoUiState(message = message)
                composeRule.waitForIdle()
                MealPhotoMessageTexts.getValue(message).also { composeRule.onNodeWithText(text(it)).assertExists() }
            }
        assertEquals("메시지마다 다른 문구", shown.size, shown.toSet().size)
    }

    private companion object {
        val MealPhotoMessageTexts =
            mapOf(
                MealPhotoMessage.CAMERA_UNAVAILABLE to R.string.meal_photo_camera_unavailable,
                MealPhotoMessage.UNSUPPORTED_TYPE to R.string.meal_photo_unsupported_type,
                MealPhotoMessage.TOO_LARGE to R.string.meal_photo_too_large,
                MealPhotoMessage.UNREADABLE to R.string.meal_photo_unreadable,
                MealPhotoMessage.PHOTO_REJECTED to R.string.meal_photo_rejected,
                MealPhotoMessage.NOT_ONBOARDED to R.string.meal_photo_not_onboarded,
                MealPhotoMessage.NETWORK to R.string.meal_photo_network,
                MealPhotoMessage.UPLOAD_FAILED to R.string.meal_photo_upload_failed,
            )
    }

    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *args)
}
