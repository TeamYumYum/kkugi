package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.FakeMealPhotoRepository
import com.nyamnyam.feature.meal.data.MealPhotoProblem
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.model.Nutrition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MealPhotoViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeMealPhotoRepository()
    private val rice =
        RecognizedFood(
            1,
            1203,
            "쌀밥",
            210,
            Nutrition(BigDecimal("273"), BigDecimal("59.0"), BigDecimal("5.3"), BigDecimal("0.6")),
            Nutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
        )
    private val zero = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    private val side = RecognizedFood(2, null, "집 반찬", 0, zero, zero)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun cancelledPickerAndCameraKeepState() =
        runTest(dispatcher) {
            val viewModel = readyViewModel("content://picked/1")
            val before = viewModel.uiState.value

            viewModel.onPhotoPicked(null)
            val capture = viewModel.startCapture()!!
            viewModel.onCaptureResult(false)
            advanceUntilIdle()

            assertSame(before, viewModel.uiState.value)
            assertEquals(listOf(capture), repository.discarded)
            assertEquals(listOf("content://picked/1"), repository.loaded)
            assertNotNull("다음 촬영을 다시 시작할 수 있다", viewModel.startCapture())
        }

    /** 앨범을 연타해도 선택기를 한 번만 연다. 여러 겹 쌓여 뒤로 가도 선택기가 계속 뜨던 결함(S15P31E101-209)의 회귀를 막는다 */
    @Test
    fun repeatedPickOpensPickerOnce() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            assertTrue(viewModel.startPick())
            assertFalse("선택기가 열려 있으면 다시 열지 않는다", viewModel.startPick())
            assertNull("선택기가 열려 있으면 카메라도 열지 않는다", viewModel.startCapture())

            viewModel.onPhotoPicked(null)
            assertTrue("취소하고 돌아오면 다시 열 수 있다", viewModel.startPick())
            viewModel.onPhotoPicked(null)

            viewModel.startCapture()!!
            assertFalse("카메라가 열려 있으면 선택기를 열지 않는다", viewModel.startPick())
        }

    @Test
    fun invalidPhotosShowReasonWithoutPhoto() =
        runTest(dispatcher) {
            val cases =
                mapOf(
                    MealPhotoProblem.UNSUPPORTED_TYPE to MealPhotoMessage.UNSUPPORTED_TYPE,
                    MealPhotoProblem.TOO_LARGE to MealPhotoMessage.TOO_LARGE,
                    MealPhotoProblem.UNREADABLE to MealPhotoMessage.UNREADABLE,
                )
            val viewModel = viewModel()
            cases.forEach { (problem, message) ->
                val uri = "content://picked/${problem.name}"
                repository.loadProblems[uri] = problem
                viewModel.onPhotoPicked(uri)
                assertEquals(MealPhotoStatus.READING, viewModel.uiState.value.status)
                advanceUntilIdle()
                val state = viewModel.uiState.value
                assertEquals(MealPhotoStatus.EMPTY, state.status)
                assertEquals(message, state.message)
                assertNull(state.preview)
                viewModel.send()
                advanceUntilIdle()
                assertTrue("사진이 없으면 보내지 않는다", repository.recognized.isEmpty())
            }
        }

    @Test
    fun sendIgnoresDuplicateTapsAndShowsResult() =
        runTest(dispatcher) {
            val viewModel = readyViewModel("content://picked/1")
            val gate = CompletableDeferred<Unit>().also { repository.recognizeGate = it }
            repository.recognizeResults += { MealPhotoRecognition(42, recognized = true, foods = listOf(rice, side)) }

            viewModel.send()
            viewModel.send()
            advanceUntilIdle()
            assertEquals(MealPhotoStatus.UPLOADING, viewModel.uiState.value.status)
            assertFalse(viewModel.uiState.value.canChoosePhoto)
            viewModel.send()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repository.recognized.size)
            val state = viewModel.uiState.value
            assertEquals(MealPhotoStatus.RECOGNIZED, state.status)
            assertEquals(MealPhotoRecognition(42, recognized = true, foods = listOf(rice, side)), state.recognition)
            assertNotNull("결과와 함께 사진을 보여 준다", state.preview)
            assertNull(state.message)
            viewModel.send()
            advanceUntilIdle()
            assertEquals("결과가 온 사진은 다시 보내지 않는다", 1, repository.recognized.size)
        }

    @Test
    fun failedRecognitionIsDistinctFromUploadFailure() =
        runTest(dispatcher) {
            val viewModel = readyViewModel("content://picked/1")
            repository.recognizeResults += { MealPhotoRecognition(7, recognized = false, foods = emptyList()) }

            viewModel.send()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(MealPhotoStatus.NOT_RECOGNIZED, state.status)
            assertNull(state.message)
            // 실패한 인식도 ID를 남겨 같은 사진으로 검색·직접 입력해 저장한다(S15P31E101-262)
            assertEquals(MealPhotoRecognition(7, recognized = false, foods = emptyList()), state.recognition)
            assertTrue("다른 사진을 고를 수 있다", state.canChoosePhoto)
        }

    @Test
    fun networkFailureKeepsPhotoAndRetrySucceeds() =
        runTest(dispatcher) {
            val viewModel = readyViewModel("content://picked/1")
            repository.recognizeResults += { throw ApiException(status = null, code = ApiException.NETWORK) }
            repository.recognizeResults += { throw ApiException(status = 500, code = "INTERNAL_ERROR") }
            repository.recognizeResults += { MealPhotoRecognition(42, recognized = true, foods = listOf(rice)) }

            viewModel.send()
            advanceUntilIdle()
            assertEquals(MealPhotoStatus.READY, viewModel.uiState.value.status)
            assertEquals(MealPhotoMessage.NETWORK, viewModel.uiState.value.message)
            assertNotNull(viewModel.uiState.value.preview)

            viewModel.send()
            advanceUntilIdle()
            assertEquals(MealPhotoMessage.UPLOAD_FAILED, viewModel.uiState.value.message)

            viewModel.send()
            advanceUntilIdle()
            assertEquals(MealPhotoStatus.RECOGNIZED, viewModel.uiState.value.status)
            assertEquals(3, repository.recognized.size)
            assertTrue("같은 사진으로 다시 보낸다", repository.recognized.all { it === repository.recognized.first() })
        }

    @Test
    fun rejectedPhotoAsksForAnotherPhoto() =
        runTest(dispatcher) {
            val cases =
                mapOf(
                    "UNSUPPORTED_MEDIA_TYPE" to MealPhotoMessage.PHOTO_REJECTED,
                    "INVALID_INPUT" to MealPhotoMessage.PHOTO_REJECTED,
                    "CONTENT_TOO_LARGE" to MealPhotoMessage.TOO_LARGE,
                )
            cases.forEach { (code, message) ->
                val viewModel = readyViewModel("content://picked/$code")
                repository.recognizeResults += { throw ApiException(status = 415, code = code) }
                viewModel.send()
                advanceUntilIdle()
                val state = viewModel.uiState.value
                assertEquals(MealPhotoStatus.EMPTY, state.status)
                assertEquals(message, state.message)
                assertNull(state.preview)
            }
        }

    @Test
    fun captureSurvivesProcessRecreation() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val first = MealPhotoViewModel(repository, handle)
            val target = first.startCapture()!!
            assertEquals(target, handle.get<String>(MealPhotoViewModel.PENDING_CAPTURE_KEY))

            // 카메라가 열린 동안 프로세스가 종료되고 저장된 상태로 다시 만들어진다
            val restored = MealPhotoViewModel(repository, SavedStateHandle(mapOf(MealPhotoViewModel.PENDING_CAPTURE_KEY to target)))
            restored.onCaptureResult(true)
            advanceUntilIdle()

            assertEquals(listOf(target), repository.loaded)
            assertEquals(MealPhotoStatus.READY, restored.uiState.value.status)
            assertEquals("읽은 뒤 촬영 파일을 지운다", listOf(target), repository.discarded)
            assertEquals("돌아올 촬영이 있으면 정리하지 않는다", 1, repository.clearCount)
        }

    @Test
    fun duplicateCaptureAndBusyStateAreIgnored() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val target = viewModel.startCapture()
            assertNotNull(target)
            assertNull("촬영이 진행 중이면 카메라를 다시 열지 않는다", viewModel.startCapture())
            viewModel.onCameraUnavailable()
            assertEquals(MealPhotoMessage.CAMERA_UNAVAILABLE, viewModel.uiState.value.message)
            assertEquals(listOf(target), repository.discarded)
            assertNotNull(viewModel.startCapture())
            viewModel.onCaptureResult(false)

            viewModel.onPhotoPicked("content://picked/1")
            advanceUntilIdle()
            repository.recognizeGate = CompletableDeferred()
            repository.recognizeResults += { MealPhotoRecognition(1, recognized = true, foods = listOf(rice)) }
            viewModel.send()
            advanceUntilIdle()

            viewModel.onPhotoPicked("content://picked/2")
            assertNull("보내는 중에는 카메라를 열지 않는다", viewModel.startCapture())
            advanceUntilIdle()
            assertEquals(MealPhotoStatus.UPLOADING, viewModel.uiState.value.status)
            assertEquals(listOf("content://picked/1"), repository.loaded)
        }

    @Test
    fun pickWhileReadingIsIgnoredAndCaptureFileIsRemoved() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val capture = viewModel.startCapture()!!
            viewModel.onCaptureResult(true)
            assertEquals(MealPhotoStatus.READING, viewModel.uiState.value.status)
            viewModel.onPhotoPicked("content://picked/2")
            advanceUntilIdle()

            assertEquals(listOf(capture), repository.loaded)
            assertEquals(MealPhotoStatus.READY, viewModel.uiState.value.status)
            assertEquals("읽은 뒤 촬영 파일을 지운다", listOf(capture), repository.discarded)
        }

    @Test
    fun leavingWhileReadingStillRemovesCaptureFile() =
        runTest(dispatcher) {
            val owner = ViewModelStore()
            val factory =
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel() as T
                }
            val viewModel = ViewModelProvider(owner, factory)[MealPhotoViewModel::class.java]
            val capture = viewModel.startCapture()!!
            viewModel.onCaptureResult(true)

            // 읽기가 시작되기 전에 화면을 떠난다
            owner.clear()
            advanceUntilIdle()

            assertTrue(repository.loaded.isEmpty())
            assertEquals(listOf(capture), repository.discarded)
        }

    @Test
    fun staleCapturesClearedOnlyOnFreshEntry() {
        MealPhotoViewModel(repository, SavedStateHandle())
        assertEquals(1, repository.clearCount)
        MealPhotoViewModel(repository, SavedStateHandle(mapOf(MealPhotoViewModel.PENDING_CAPTURE_KEY to "content://test/x")))
        assertEquals(1, repository.clearCount)
    }

    private fun viewModel() = MealPhotoViewModel(repository, SavedStateHandle())

    private fun TestScope.readyViewModel(uri: String): MealPhotoViewModel =
        viewModel().also {
            it.onPhotoPicked(uri)
            advanceUntilIdle()
            assertEquals(MealPhotoStatus.READY, it.uiState.value.status)
        }
}
