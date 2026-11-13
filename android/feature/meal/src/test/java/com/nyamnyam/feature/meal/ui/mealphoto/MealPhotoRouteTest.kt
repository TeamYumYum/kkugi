package com.nyamnyam.feature.meal.ui.mealphoto

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository
import com.nyamnyam.feature.meal.data.FakeMealPhotoRepository
import com.nyamnyam.feature.meal.data.MealPhotoProblem
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.model.FoodPage
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealedit.TestClock
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/**
 * 촬영 흐름: 들어오면 곧바로 시스템 카메라를 열고, 찍으면 M2 인식 중을 거쳐 확인 화면으로 넘긴다.
 * 카메라 결과는 Robolectric이 기록한 카메라 인텐트에 결과를 돌려주어 실제 런처 경로로 확인한다.
 * 앨범([MealPhotoSource.GALLERY])은 카메라 대신 시스템 사진 선택기를 열며, 같은 방식으로 선택기 인텐트에 결과를 돌려준다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealPhotoRouteTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val photoRepository = FakeMealPhotoRepository()
    private val photoViewModel = MealPhotoViewModel(photoRepository, SavedStateHandle())
    private val confirmViewModel =
        MealPhotoConfirmViewModel(MealPhotoConfirmViewModelTest.FakeSaveRepository(), TestClock(LocalDateTime.of(2026, 10, 27, 12, 30)))
    private val searchViewModel = FoodSearchViewModel(FakeFoodSearchRepository { _, page -> FoodPage(emptyList(), page, 0) })
    private var backs = 0

    private fun show(source: MealPhotoSource = MealPhotoSource.CAMERA) {
        composeRule.setContent {
            MealPhotoRoute(
                onBack = { backs++ },
                onSaved = {},
                source = source,
                viewModel = photoViewModel,
                confirmViewModel = confirmViewModel,
                foodSearchViewModel = searchViewModel,
            )
        }
        composeRule.waitForIdle()
    }

    /** 이번에 연 카메라 인텐트. 없으면 null */
    private fun nextCamera(): Intent? =
        shadowOf(composeRule.activity).nextStartedActivityForResult?.intent?.also {
            assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, it.action)
        }

    /** 이번에 연 사진 선택기 인텐트. 없으면 null. 기기에 따라 시스템 선택기나 문서 선택기다 */
    private fun nextPicker(): Intent? =
        shadowOf(composeRule.activity).nextStartedActivityForResult?.intent?.also {
            assertTrue("카메라가 아니라 사진 선택기를 연다: ${it.action}", it.action in PICKER_ACTIONS)
        }

    /** 선택기에 결과를 돌려준다. [picked]가 null이면 취소다 */
    private fun returnFromPicker(
        picker: Intent,
        picked: String?,
    ) {
        composeRule.runOnUiThread {
            if (picked == null) {
                shadowOf(composeRule.activity).receiveResult(picker, Activity.RESULT_CANCELED, null)
            } else {
                shadowOf(composeRule.activity).receiveResult(picker, Activity.RESULT_OK, Intent().setData(Uri.parse(picked)))
            }
        }
        composeRule.waitForIdle()
    }

    private fun returnFromCamera(
        camera: Intent,
        taken: Boolean,
    ) {
        composeRule.runOnUiThread {
            shadowOf(composeRule.activity).receiveResult(camera, if (taken) Activity.RESULT_OK else Activity.RESULT_CANCELED, null)
        }
        composeRule.waitForIdle()
    }

    @Test
    fun entryOpensCameraOnceAndCancelLeaves() {
        show()

        val camera = nextCamera()!!
        assertNull("카메라가 열려 있으면 다시 열지 않는다", nextCamera())
        returnFromCamera(camera, taken = false)

        assertEquals(1, backs)
        assertEquals(listOf("content://test/meal_photo/capture-1.jpg"), photoRepository.discarded)
        assertEquals(0, photoRepository.loaded.size)
    }

    @Test
    fun captureShowsRecognizingThenHandsOverResult() {
        val gate = CompletableDeferred<Unit>().also { photoRepository.recognizeGate = it }
        photoRepository.recognizeResults += { MealPhotoRecognition(42, recognized = false, regions = emptyList()) }
        show()

        returnFromCamera(nextCamera()!!, taken = true)
        composeRule.onNodeWithText("꾸기가 음식을\n살펴보는 중이에요").assertExists()
        assertEquals("보내기 단계 없이 바로 보낸다", 1, photoRepository.recognized.size)

        gate.complete(Unit)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("꾸기가 음식을\n살펴보는 중이에요").assertCountEquals(0)
        assertEquals(MealPhotoStatus.NOT_RECOGNIZED, photoViewModel.uiState.value.status)
        assertNull("결과가 온 뒤에는 카메라를 열지 않는다", nextCamera())
        assertEquals(0, backs)
    }

    @Test
    fun closingWhileRecognizingLeaves() {
        photoRepository.recognizeGate = CompletableDeferred()
        show()
        returnFromCamera(nextCamera()!!, taken = true)

        composeRule.onNodeWithContentDescription("닫기").performClick()

        assertEquals(1, backs)
    }

    @Test
    fun sendFailureRetriesSamePhotoAndRetakeReopensCamera() {
        photoRepository.recognizeResults += { throw ApiException(status = null, code = ApiException.NETWORK) }
        photoRepository.recognizeResults += { throw ApiException(status = 500, code = "INTERNAL_ERROR") }
        show()
        returnFromCamera(nextCamera()!!, taken = true)

        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
        composeRule.onNodeWithText("다시 시도").performClick()
        composeRule.waitForIdle()
        assertEquals(2, photoRepository.recognized.size)
        assertSame("같은 사진으로 다시 보낸다", photoRepository.recognized[0], photoRepository.recognized[1])
        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()

        composeRule.onNodeWithText("다시 찍기").performClick()
        composeRule.waitForIdle()
        val again = nextCamera()!!
        returnFromCamera(again, taken = false)
        assertEquals("다시 찍기에서 카메라를 취소하면 떠난다", 1, backs)
    }

    @Test
    fun photoProblemOffersRetakeAndClose() {
        photoRepository.loadProblems["content://test/meal_photo/capture-1.jpg"] = MealPhotoProblem.TOO_LARGE
        show()
        returnFromCamera(nextCamera()!!, taken = true)

        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
        composeRule.onAllNodesWithText("다시 시도").assertCountEquals(0)
        composeRule.onNodeWithText("다시 찍기").performClick()
        composeRule.waitForIdle()
        nextCamera()!!
    }

    @Test
    fun unavailableCameraShowsCloseOnly() {
        show()
        nextCamera()!!
        composeRule.runOnUiThread { photoViewModel.onCameraUnavailable() }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("다시 찍기").assertCountEquals(0)
        composeRule.onNodeWithText("닫기").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun galleryEntryOpensPickerOnceAndCancelLeaves() {
        show(MealPhotoSource.GALLERY)

        val picker = nextPicker()!!
        assertNull("선택기가 열려 있으면 다시 열지 않는다", nextPicker())
        returnFromPicker(picker, picked = null)

        assertEquals(1, backs)
        assertEquals(0, photoRepository.loaded.size)
    }

    @Test
    fun galleryPickSendsPhotoAndRepickReopensPicker() {
        photoRepository.recognizeResults += { throw ApiException(status = 500, code = "INTERNAL_ERROR") }
        show(MealPhotoSource.GALLERY)
        returnFromPicker(nextPicker()!!, picked = PICKED)

        assertEquals(listOf(PICKED), photoRepository.loaded)
        assertEquals(1, photoRepository.recognized.size)
        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
        composeRule.onAllNodesWithText("다시 찍기").assertCountEquals(0)

        composeRule.onNodeWithText("다시 고르기").performClick()
        composeRule.waitForIdle()
        val again = nextPicker()!!
        returnFromPicker(again, picked = null)
        assertEquals("다시 고르기에서 선택기를 취소하면 떠난다", 1, backs)
    }

    private companion object {
        const val PICKED = "content://test/gallery/picked-1.jpg"

        /** PickVisualMedia가 기기에 따라 고르는 인텐트. 시스템 선택기(API 33+)가 없으면 문서 선택기다 */
        val PICKER_ACTIONS = setOf(MediaStore.ACTION_PICK_IMAGES, Intent.ACTION_OPEN_DOCUMENT)
    }
}
