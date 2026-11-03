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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
            viewModel.onPhotoPicked("content://first")
            advanceUntilIdle()
            viewModel.send()
            advanceUntilIdle()
            assertEquals(
                42L,
                viewModel.uiState.value.recognition
                    ?.recognitionId,
            )

            viewModel.chooseAnotherPhoto()

            assertEquals(MealPhotoStatus.EMPTY, viewModel.uiState.value.status)
            assertNull(viewModel.uiState.value.preview)
            assertNull(viewModel.uiState.value.recognition)
            assertTrue(viewModel.startPick())
            viewModel.onPhotoPicked("content://second")
            advanceUntilIdle()
            assertEquals(MealPhotoStatus.READY, viewModel.uiState.value.status)
            assertEquals(1, repository.recognized.size)
        }
}
