package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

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
    fun failureMessagesAreDistinct() {
        setContent(MealPhotoUiState(status = MealPhotoStatus.READY, preview = preview, message = MealPhotoMessage.NETWORK))
        composeRule.onNodeWithText(text(R.string.meal_photo_network)).assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_resend)).performClick()
        assertEquals(1, sent)

        state.value = MealPhotoUiState(message = MealPhotoMessage.TOO_LARGE)
        composeRule.onNodeWithText(text(R.string.meal_photo_too_large)).assertExists()
        composeRule.onAllNodesWithText(text(R.string.meal_photo_network)).assertCountEquals(0)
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
