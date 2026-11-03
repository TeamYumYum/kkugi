package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealPhoto
import com.nyamnyam.feature.meal.data.MealPhotoException
import com.nyamnyam.feature.meal.data.MealPhotoProblem
import com.nyamnyam.feature.meal.data.MealPhotoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 사진을 찍거나 골라 미리 보고 서버 인식까지 보낸다(REQ-MEAL-01·02·13, S15P31E101-252). 결과의 확인·저장은 [MealPhotoConfirmViewModel]이 맡는다.
 * 사진은 이 ViewModel의 메모리에만 있다. 화면을 떠나면 요청이 취소되고 사진도 사라지며, 다시 보내기는 이 화면에 있는 동안만 된다(ADR-0023).
 * 카메라가 열린 동안 프로세스가 종료될 수 있어 촬영 파일 URI만 [SavedStateHandle]에 둔다.
 */
@HiltViewModel
class MealPhotoViewModel
    @Inject
    constructor(
        private val repository: MealPhotoRepository,
        private val savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(MealPhotoUiState())
        val uiState: StateFlow<MealPhotoUiState> = _uiState.asStateFlow()
        private var photo: MealPhoto? = null
        private var loadJob: Job? = null

        /** 사진 선택기가 열려 결과를 기다리는 중이다. 연타로 선택기가 여러 겹 쌓이지 않게 막는다 */
        private var picking = false

        /** 인식에 실패한 사진 대신 새 사진을 고른다. 서버의 인식·사진은 삭제하지 않는다. */
        fun chooseAnotherPhoto() {
            if (_uiState.value.recognition == null) return
            photo = null
            _uiState.value = MealPhotoUiState()
        }

        init {
            // 진행 중인 촬영이 없으면 앞서 앱이 종료되며 남긴 촬영 파일을 지운다. 있으면 돌아올 결과가 그 파일을 읽어야 한다
            if (savedStateHandle.get<String>(PENDING_CAPTURE_KEY) == null) repository.clearCaptures()
        }

        /** 카메라에 넘길 파일 URI. 읽거나 보내는 중이거나 이미 촬영이 진행 중이면 null이라 카메라를 열지 않는다. */
        fun startCapture(): String? {
            if (!_uiState.value.canChoosePhoto || picking || savedStateHandle.get<String>(PENDING_CAPTURE_KEY) != null) return null
            return repository.newCaptureUri().also { savedStateHandle[PENDING_CAPTURE_KEY] = it }
        }

        /** 카메라가 돌아왔다. 취소했으면 파일만 지우고 지금 화면을 그대로 둔다. */
        fun onCaptureResult(success: Boolean) {
            val uri = savedStateHandle.remove<String>(PENDING_CAPTURE_KEY) ?: return
            if (success) load(uri, isCapture = true) else repository.discardCapture(uri)
        }

        /** 카메라 앱이 없거나 열지 못했다. */
        fun onCameraUnavailable() {
            savedStateHandle.remove<String>(PENDING_CAPTURE_KEY)?.let(repository::discardCapture)
            _uiState.update { it.copy(message = MealPhotoMessage.CAMERA_UNAVAILABLE) }
        }

        /** 사진 선택기를 열어도 되면 true. 읽거나 보내는 중이거나 선택기나 카메라가 이미 열려 있으면 false라 선택기를 열지 않는다. */
        fun startPick(): Boolean {
            if (!_uiState.value.canChoosePhoto || picking || savedStateHandle.get<String>(PENDING_CAPTURE_KEY) != null) return false
            picking = true
            return true
        }

        /** 사진 선택기 결과. 취소(null)면 지금 화면을 그대로 둔다. */
        fun onPhotoPicked(uri: String?) {
            picking = false
            if (uri == null || !_uiState.value.canChoosePhoto) return
            load(uri, isCapture = false)
        }

        /** 고른 사진을 보낸다. 보내는 중의 중복 탭은 무시하고, 실패 뒤에는 같은 사진으로 다시 보낸다. */
        fun send() {
            val current = photo ?: return
            if (_uiState.value.status != MealPhotoStatus.READY) return
            _uiState.update { it.copy(status = MealPhotoStatus.UPLOADING, message = null) }
            viewModelScope.launch {
                try {
                    val result = repository.recognize(current)
                    // 결과가 왔으면 이 사진을 다시 보낼 일이 없으므로 원본 바이트를 놓는다. 미리보기만 남긴다
                    photo = null
                    _uiState.update {
                        it.copy(
                            status = if (result.recognized) MealPhotoStatus.RECOGNIZED else MealPhotoStatus.NOT_RECOGNIZED,
                            recognition = result,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    onSendFailed(e.toMessage())
                } catch (_: Exception) {
                    onSendFailed(MealPhotoMessage.UPLOAD_FAILED)
                }
            }
        }

        private fun onSendFailed(message: MealPhotoMessage) {
            if (message.retryable || message == MealPhotoMessage.NOT_ONBOARDED) {
                _uiState.update { it.copy(status = MealPhotoStatus.READY, message = message) }
            } else {
                // 서버가 이 사진 자체를 받지 않았으므로 다시 보내도 같다. 사진을 비우고 다른 사진을 고르게 한다
                photo = null
                _uiState.value = MealPhotoUiState(message = message)
            }
        }

        private fun load(
            uri: String,
            isCapture: Boolean,
        ) {
            loadJob?.cancel()
            photo = null
            _uiState.value = MealPhotoUiState(status = MealPhotoStatus.READING)
            loadJob =
                viewModelScope
                    .launch {
                        try {
                            val loaded = repository.load(uri)
                            photo = loaded
                            _uiState.value = MealPhotoUiState(status = MealPhotoStatus.READY, preview = loaded.preview)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: MealPhotoException) {
                            _uiState.value = MealPhotoUiState(message = e.problem.toMessage())
                        } catch (_: Exception) {
                            _uiState.value = MealPhotoUiState(message = MealPhotoMessage.UNREADABLE)
                        }
                    }.also { job ->
                        // 촬영 파일은 바이트를 메모리로 읽었거나 실패했으면 더 쓸 일이 없다. 시작 전에 취소돼도 지우도록 finally 대신 완료 콜백에 둔다
                        if (isCapture) job.invokeOnCompletion { repository.discardCapture(uri) }
                    }
        }

        companion object {
            internal const val PENDING_CAPTURE_KEY = "meal_photo_pending_capture"
        }
    }

private fun MealPhotoProblem.toMessage(): MealPhotoMessage =
    when (this) {
        MealPhotoProblem.UNSUPPORTED_TYPE -> MealPhotoMessage.UNSUPPORTED_TYPE
        MealPhotoProblem.TOO_LARGE -> MealPhotoMessage.TOO_LARGE
        MealPhotoProblem.UNREADABLE -> MealPhotoMessage.UNREADABLE
    }

private fun ApiException.toMessage(): MealPhotoMessage =
    when (code) {
        ApiException.NETWORK -> MealPhotoMessage.NETWORK
        "CONTENT_TOO_LARGE" -> MealPhotoMessage.TOO_LARGE
        "UNSUPPORTED_MEDIA_TYPE", "INVALID_INPUT" -> MealPhotoMessage.PHOTO_REJECTED
        "MEMBER_NOT_ONBOARDED" -> MealPhotoMessage.NOT_ONBOARDED
        else -> MealPhotoMessage.UPLOAD_FAILED
    }
