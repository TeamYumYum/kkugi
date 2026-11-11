package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.meal.data.FakeMealPhotoRepository
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** M6 `다시 찍기`([MealPhotoViewModel.retake])가 앞 인식 결과를 다시 쓰지 않고 새 촬영부터 시작하는지 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GMealPhotoRetakeTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun failedRecognitionCanStartAnotherPhotoWithoutReusingOldResult() =
        runTest(dispatcher) {
            val repository = FakeMealPhotoRepository()
            val viewModel = MealPhotoViewModel(repository, SavedStateHandle())
            repository.recognizeResults += { MealPhotoRecognition(42, false, emptyList()) }
            repository.recognizeResults += { MealPhotoRecognition(43, false, emptyList()) }
            assertNotNull(viewModel.startCapture())
            viewModel.onCaptureResult(true)
            advanceUntilIdle()
            assertEquals(
                42L,
                viewModel.uiState.value.recognition
                    ?.recognitionId,
            )

            viewModel.retake()

            assertEquals(MealPhotoStatus.EMPTY, viewModel.uiState.value.status)
            assertNull(viewModel.uiState.value.preview)
            assertNull(viewModel.uiState.value.recognition)
            assertNotNull(viewModel.startCapture())
            viewModel.onCaptureResult(true)
            advanceUntilIdle()
            assertEquals(
                43L,
                viewModel.uiState.value.recognition
                    ?.recognitionId,
            )
            assertEquals(2, repository.recognized.size)
        }
}
