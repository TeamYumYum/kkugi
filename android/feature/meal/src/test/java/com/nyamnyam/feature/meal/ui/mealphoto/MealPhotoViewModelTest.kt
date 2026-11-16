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
import com.nyamnyam.feature.meal.data.RecognizedRegion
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
import org.junit.Assert.assertNotEquals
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
    fun captureIsReadAndSentWithoutSendStep() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val gate = CompletableDeferred<Unit>().also { repository.recognizeGate = it }
            repository.recognizeResults +=
                { MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice, side)))) }

            val capture = viewModel.startCapture()!!
            viewModel.onCaptureResult(true)
            assertEquals(MealPhotoStatus.READING, viewModel.uiState.value.status)
            advanceUntilIdle()
            assertEquals("읽자마자 보낸다", MealPhotoStatus.UPLOADING, viewModel.uiState.value.status)
            assertNotNull("보내는 동안 사진을 보여 준다", viewModel.uiState.value.preview)
            assertFalse(viewModel.uiState.value.canChoosePhoto)
            assertEquals("읽은 뒤 촬영 파일을 지운다", listOf(capture), repository.discarded)

            viewModel.retry()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals("보내는 중의 다시 시도는 무시한다", 1, repository.recognized.size)
            val state = viewModel.uiState.value
            assertEquals(MealPhotoStatus.RECOGNIZED, state.status)
            assertEquals(
                MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice, side)))),
                state.recognition,
            )
            assertNotNull("결과와 함께 사진을 보여 준다", state.preview)
            assertNull(state.message)
            viewModel.retry()
            advanceUntilIdle()
            assertEquals("결과가 온 사진은 다시 보내지 않는다", 1, repository.recognized.size)
        }

    @Test
    fun pickedPhotoIsLoadedAndCancelLeaves() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val before = viewModel.uiState.value

            assertTrue(viewModel.startPick())
            assertFalse("선택기가 열려 있으면 다시 열지 않는다", viewModel.startPick())
            viewModel.onPickResult(null)
            advanceUntilIdle()
            assertSame("취소하면 상태가 그대로다", before, viewModel.uiState.value)
            assertTrue(repository.loaded.isEmpty())

            repository.recognizeResults +=
                { MealPhotoRecognition(7, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))) }
            assertTrue(viewModel.startPick())
            viewModel.onPickResult("content://media/picker/0/42")
            advanceUntilIdle()
            assertEquals("고른 사진을 읽는다", listOf("content://media/picker/0/42"), repository.loaded)
            assertEquals("읽자마자 보내 결과를 받는다", MealPhotoStatus.RECOGNIZED, viewModel.uiState.value.status)
        }

    @Test
    fun cancelledCameraDiscardsFileWithoutChangingState() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val before = viewModel.uiState.value
            val capture = viewModel.startCapture()!!

            viewModel.onCaptureResult(false)
            advanceUntilIdle()

            assertSame(before, viewModel.uiState.value)
            assertEquals(listOf(capture), repository.discarded)
            assertTrue(repository.loaded.isEmpty())
            assertNotNull("다음 촬영을 다시 시작할 수 있다", viewModel.startCapture())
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
                viewModel.retake()
                val uri = viewModel.startCapture()!!
                repository.loadProblems[uri] = problem
                viewModel.onCaptureResult(true)
                assertEquals(MealPhotoStatus.READING, viewModel.uiState.value.status)
                advanceUntilIdle()
                val state = viewModel.uiState.value
                assertEquals(MealPhotoStatus.EMPTY, state.status)
                assertEquals(message, state.message)
                assertNull(state.preview)
                assertFalse("오류를 보이는 동안 카메라를 저절로 열지 않는다", state.needsCamera)
                viewModel.retry()
                advanceUntilIdle()
                assertTrue("사진이 없으면 보내지 않는다", repository.recognized.isEmpty())
            }
        }

    @Test
    fun failedRecognitionIsDistinctFromUploadFailure() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            repository.recognizeResults += { MealPhotoRecognition(7, recognized = false, regions = emptyList()) }

            capture(viewModel)

            val state = viewModel.uiState.value
            assertEquals(MealPhotoStatus.NOT_RECOGNIZED, state.status)
            assertNull(state.message)
            // 실패한 인식도 ID를 남겨 같은 사진으로 검색해 저장한다(S15P31E101-262)
            assertEquals(MealPhotoRecognition(7, recognized = false, regions = emptyList()), state.recognition)
            assertTrue("다시 찍을 수 있다", state.canChoosePhoto)
        }

    @Test
    fun sendFailuresKeepPhotoAndRetrySendsSamePhoto() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            repository.recognizeResults += { throw ApiException(status = null, code = ApiException.NETWORK) }
            repository.recognizeResults += { throw ApiException(status = 500, code = "INTERNAL_ERROR") }
            repository.recognizeResults += { throw ApiException(status = 409, code = "MEMBER_NOT_ONBOARDED") }
            repository.recognizeResults +=
                { MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))) }

            capture(viewModel)
            assertEquals(MealPhotoStatus.READY, viewModel.uiState.value.status)
            assertEquals(MealPhotoMessage.NETWORK, viewModel.uiState.value.message)
            assertNotNull(viewModel.uiState.value.preview)

            viewModel.retry()
            assertNull("다시 보내는 동안 오류를 지운다", viewModel.uiState.value.message)
            advanceUntilIdle()
            assertEquals(MealPhotoMessage.UPLOAD_FAILED, viewModel.uiState.value.message)

            viewModel.retry()
            advanceUntilIdle()
            assertEquals(MealPhotoMessage.NOT_ONBOARDED, viewModel.uiState.value.message)
            assertEquals(MealPhotoStatus.READY, viewModel.uiState.value.status)

            viewModel.retry()
            advanceUntilIdle()
            assertEquals(MealPhotoStatus.RECOGNIZED, viewModel.uiState.value.status)
            assertEquals(4, repository.recognized.size)
            assertTrue("같은 사진으로 다시 보낸다", repository.recognized.all { it === repository.recognized.first() })
        }

    // S15P31E101-719 T7·T8. 다시 보내기는 같은 요청 식별 값을 쓰고, 다시 찍은 사진은 새 값을 쓴다
    @Test
    fun retrySendsSameClientUuidAndRetakeSendsNewOne() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            repository.recognizeResults += { throw ApiException(status = null, code = ApiException.NETWORK) }
            repository.recognizeResults += { throw ApiException(status = null, code = ApiException.NETWORK) }
            repository.recognizeResults += { throw ApiException(status = null, code = ApiException.NETWORK) }

            capture(viewModel)
            viewModel.retry()
            advanceUntilIdle()
            val sent = repository.recognized.map { it.clientUuid }
            assertEquals(2, sent.size)
            assertEquals("응답을 받지 못한 사진은 같은 값으로 다시 보낸다", sent.first(), sent.last())

            viewModel.retake()
            capture(viewModel)
            val retaken = repository.recognized.last().clientUuid
            assertEquals(3, repository.recognized.size)
            assertNotEquals("다시 찍은 사진은 새 값으로 보낸다", sent.first(), retaken)
        }

    @Test
    fun rejectedPhotoAsksForRetake() =
        runTest(dispatcher) {
            val cases =
                listOf(
                    "UNSUPPORTED_MEDIA_TYPE" to MealPhotoMessage.PHOTO_REJECTED,
                    "INVALID_INPUT" to MealPhotoMessage.PHOTO_REJECTED,
                    "CONTENT_TOO_LARGE" to MealPhotoMessage.TOO_LARGE,
                )
            cases.forEachIndexed { index, (code, message) ->
                val viewModel = viewModel()
                repository.recognizeResults += { throw ApiException(status = 415, code = code) }
                capture(viewModel)
                val state = viewModel.uiState.value
                assertEquals(MealPhotoStatus.EMPTY, state.status)
                assertEquals(message, state.message)
                assertNull(state.preview)
                viewModel.retry()
                advanceUntilIdle()
                assertEquals("버린 사진은 다시 보내지 않는다", index + 1, repository.recognized.size)
            }
        }

    /** M6의 다시 찍기와 오류 화면의 다시 찍기. 상태를 비워 Route가 카메라를 다시 열게 한다 */
    @Test
    fun retakeClearsPhotoAndAsksForCamera() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            assertTrue("처음 들어오면 카메라를 연다", viewModel.uiState.value.needsCamera)
            repository.recognizeResults +=
                { MealPhotoRecognition(1, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))) }
            repository.recognizeResults += { throw ApiException(status = null, code = ApiException.NETWORK) }
            repository.recognizeResults += { MealPhotoRecognition(2, recognized = false, regions = emptyList()) }

            capture(viewModel)
            assertFalse(viewModel.uiState.value.needsCamera)
            viewModel.retake()
            assertEquals(MealPhotoUiState(), viewModel.uiState.value)
            assertTrue(viewModel.uiState.value.needsCamera)

            capture(viewModel)
            assertEquals(MealPhotoMessage.NETWORK, viewModel.uiState.value.message)
            viewModel.retake()
            assertTrue("보내지 못한 사진도 버리고 다시 찍는다", viewModel.uiState.value.needsCamera)
            viewModel.retry()
            advanceUntilIdle()
            assertEquals("버린 사진은 다시 보내지 않는다", 2, repository.recognized.size)

            capture(viewModel)
            assertEquals(MealPhotoRecognition(2, recognized = false, regions = emptyList()), viewModel.uiState.value.recognition)
            assertEquals(3, repository.recognized.size)
        }

    @Test
    fun retakeIsIgnoredWhileReadingOrSending() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            repository.recognizeGate = CompletableDeferred()
            repository.recognizeResults +=
                { MealPhotoRecognition(1, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))) }
            viewModel.startCapture()!!
            viewModel.onCaptureResult(true)

            viewModel.retake()
            assertEquals(MealPhotoStatus.READING, viewModel.uiState.value.status)
            advanceUntilIdle()
            viewModel.retake()
            assertEquals(MealPhotoStatus.UPLOADING, viewModel.uiState.value.status)
            assertNull("보내는 중에는 카메라를 열지 않는다", viewModel.startCapture())
        }

    @Test
    fun captureSurvivesProcessRecreation() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val first = MealPhotoViewModel(repository, handle)
            val target = first.startCapture()!!
            assertEquals(target, handle.get<String>(MealPhotoViewModel.PENDING_CAPTURE_KEY))
            repository.recognizeResults +=
                { MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))) }

            // 카메라가 열린 동안 프로세스가 종료되고 저장된 상태로 다시 만들어진다
            val restored = MealPhotoViewModel(repository, SavedStateHandle(mapOf(MealPhotoViewModel.PENDING_CAPTURE_KEY to target)))
            assertNull("돌아올 촬영이 있으면 카메라를 다시 열지 않는다", restored.startCapture())
            restored.onCaptureResult(true)
            advanceUntilIdle()

            assertEquals(listOf(target), repository.loaded)
            assertEquals(MealPhotoStatus.RECOGNIZED, restored.uiState.value.status)
            assertEquals("읽은 뒤 촬영 파일을 지운다", listOf(target), repository.discarded)
            assertEquals("돌아올 촬영이 있으면 정리하지 않는다", 1, repository.clearCount)
        }

    @Test
    fun duplicateCaptureAndUnavailableCamera() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val target = viewModel.startCapture()
            assertNotNull(target)
            assertNull("촬영이 진행 중이면 카메라를 다시 열지 않는다", viewModel.startCapture())
            viewModel.onCameraUnavailable()
            assertEquals(MealPhotoMessage.CAMERA_UNAVAILABLE, viewModel.uiState.value.message)
            assertFalse(viewModel.uiState.value.needsCamera)
            assertEquals(listOf(target), repository.discarded)
            assertNotNull(viewModel.startCapture())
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

    /** 찍고 돌아와 읽기와 보내기가 끝날 때까지 진행한다 */
    private fun TestScope.capture(viewModel: MealPhotoViewModel) {
        viewModel.startCapture()!!
        viewModel.onCaptureResult(true)
        advanceUntilIdle()
    }
}
