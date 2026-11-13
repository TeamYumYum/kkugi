package com.nyamnyam.feature.meal.ui.mealphoto

import android.app.Activity
import android.content.Intent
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

    private fun show() {
        composeRule.setContent {
            MealPhotoRoute(
                onBack = { backs++ },
                onSaved = {},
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
}
