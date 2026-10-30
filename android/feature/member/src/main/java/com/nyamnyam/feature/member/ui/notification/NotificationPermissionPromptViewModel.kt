package com.nyamnyam.feature.member.ui.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.NotificationPromptRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 알림 권한 안내(Q-MEMBER-16, 플랜 S15P31E101-363 D8·U3·U4). 온보딩을 마치고 홈에 처음 들어오면, Android 13 이상이고 권한이 없고 이 폰에서
 * 아직 묻지 않았을 때만 안내를 보인다. 허용·거절·"나중에" 중 무엇을 골라도 물은 것으로 기록해 다시 묻지 않는다. 기록을 읽거나 쓰지 못하면 묻지
 * 않는다. 홈 사용을 막지 않기 위해서다. 안드로이드 UI 타입은 참조하지 않고, SDK 버전과 권한 여부는 화면이 넘긴다.
 */
@HiltViewModel
class NotificationPermissionPromptViewModel
    @Inject
    constructor(
        private val repository: NotificationPromptRepository,
    ) : ViewModel() {
        private val _visible = MutableStateFlow(false)
        val visible: StateFlow<Boolean> = _visible.asStateFlow()

        private var checked = false

        /** 홈에 들어왔을 때 한 번 판단한다. 다시 불러도 처음 판단을 지킨다 */
        fun onEntered(
            sdkInt: Int,
            granted: Boolean,
        ) {
            if (checked) return
            checked = true
            if (sdkInt < PERMISSION_SDK || granted) return
            viewModelScope.launch {
                val asked =
                    try {
                        repository.asked()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        true
                    }
                _visible.value = !asked
            }
        }

        /** "알림 받기"(시스템 권한 창을 띄우기 전)나 "나중에". 안내를 닫고 물은 것으로 기록한다 */
        fun onAnswered() {
            _visible.value = false
            viewModelScope.launch {
                try {
                    repository.markAsked()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@launch
                }
            }
        }

        companion object {
            /** Android 13(API 33)부터 알림 표시에 런타임 권한이 필요하다 */
            const val PERMISSION_SDK = 33
        }
    }
