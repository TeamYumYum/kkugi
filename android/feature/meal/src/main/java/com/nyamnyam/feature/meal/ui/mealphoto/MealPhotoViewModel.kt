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
 * 시스템 카메라로 찍은 사진을 읽어 곧바로 서버 인식에 보낸다(REQ-MEAL-01·02·13, S15P31E101-252). 결과의 확인·저장은 [MealPhotoConfirmViewModel]이 맡는다.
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

        init {
            // 진행 중인 촬영이 없으면 앞서 앱이 종료되며 남긴 촬영 파일을 지운다. 있으면 돌아올 결과가 그 파일을 읽어야 한다
            if (savedStateHandle.get<String>(PENDING_CAPTURE_KEY) == null) repository.clearCaptures()
        }

        /** 카메라에 넘길 파일 URI. 읽거나 보내는 중이거나 이미 촬영이 진행 중이면 null이라 카메라를 열지 않는다. */
        fun startCapture(): String? {
            if (!_uiState.value.canChoosePhoto || savedStateHandle.get<String>(PENDING_CAPTURE_KEY) != null) return null
            return repository.newCaptureUri().also { savedStateHandle[PENDING_CAPTURE_KEY] = it }
        }

        /** 카메라가 돌아왔다. 찍었으면 읽어서 바로 보내고, 취소했으면 파일만 지운다(화면은 Route가 닫는다). */
        fun onCaptureResult(success: Boolean) {
            val uri = savedStateHandle.remove<String>(PENDING_CAPTURE_KEY) ?: return
            if (success) load(uri) else repository.discardCapture(uri)
        }

        /** 사진 선택기를 열어도 되는지. 읽거나 보내는 중이거나 이미 선택기가 열려 있으면 false다. */
        fun startPick(): Boolean {
            if (!_uiState.value.canChoosePhoto || savedStateHandle.get<Boolean>(PENDING_PICK_KEY) == true) return false
            savedStateHandle[PENDING_PICK_KEY] = true
            return true
        }

        /** 사진 선택기가 돌아왔다. 골랐으면 읽어서 바로 보내고, 취소했으면 아무것도 하지 않는다(화면은 Route가 닫는다). */
        fun onPickResult(uri: String?) {
            savedStateHandle.remove<Boolean>(PENDING_PICK_KEY)
            if (uri != null) load(uri)
        }

        /** 카메라 앱이 없거나 열지 못했다. */
        fun onCameraUnavailable() {
            savedStateHandle.remove<String>(PENDING_CAPTURE_KEY)?.let(repository::discardCapture)
            _uiState.update { it.copy(message = MealPhotoMessage.CAMERA_UNAVAILABLE) }
        }

        /** 보내지 못한 같은 사진을 다시 보낸다. 사진이 없거나 보내는 중이면 무시한다. */
        fun retry() {
            if (_uiState.value.status != MealPhotoStatus.READY) return
            recognize()
        }

        /**
         * 지금 사진과 결과를 버리고 다시 찍는다. 상태가 비면 Route가 카메라를 연다([MealPhotoUiState.needsCamera]).
         * 읽거나 보내는 중이면 무시한다. 서버의 인식·사진은 삭제하지 않는다.
         */
        fun retake() {
            if (!_uiState.value.canChoosePhoto) return
            photo = null
            _uiState.value = MealPhotoUiState()
        }

        private fun recognize() {
            val current = photo ?: return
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
            if (message.retryable) {
                _uiState.update { it.copy(status = MealPhotoStatus.READY, message = message) }
            } else {
                // 서버가 이 사진 자체를 받지 않았으므로 다시 보내도 같다. 사진을 비우고 다시 찍게 한다
                photo = null
                _uiState.value = MealPhotoUiState(message = message)
            }
        }

        private fun load(uri: String) {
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
                            // 미리보기 뒤의 "보내기" 단계 없이 바로 보낸다
                            recognize()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: MealPhotoException) {
                            _uiState.value = MealPhotoUiState(message = e.problem.toMessage())
                        } catch (_: Exception) {
                            _uiState.value = MealPhotoUiState(message = MealPhotoMessage.UNREADABLE)
                        }
                    }.also { job ->
                        // 촬영 파일은 바이트를 메모리로 읽었거나 실패했으면 더 쓸 일이 없다. 시작 전에 취소돼도 지우도록 finally 대신 완료 콜백에 둔다
                        job.invokeOnCompletion { repository.discardCapture(uri) }
                    }
        }

        companion object {
            internal const val PENDING_CAPTURE_KEY = "meal_photo_pending_capture"
            internal const val PENDING_PICK_KEY = "meal_photo_pending_pick"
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
