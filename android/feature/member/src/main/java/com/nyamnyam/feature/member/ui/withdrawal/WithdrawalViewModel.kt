package com.nyamnyam.feature.member.ui.withdrawal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.MemberRepository
import com.nyamnyam.feature.member.data.model.WithdrawalResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 탈퇴 안내 화면(REQ-MEMBER-10, S15P31E101-286 설계 결정 1·3). 안내 화면의 "탈퇴하기"는 확인 대화상자만 열고,
 * 대화상자의 "탈퇴하기"를 눌러야 서버를 부른다. 진행 중에는 다시 부르지 않는다(설계 결정 11).
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only). 안드로이드 UI 타입은 참조하지 않는다.
 * 탈퇴를 마치면 화면을 옮기지 않는다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다(설계 결정 8).
 */
@HiltViewModel
class WithdrawalViewModel
    @Inject
    constructor(
        private val repository: MemberRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(WithdrawalUiState())
        val uiState: StateFlow<WithdrawalUiState> = _uiState.asStateFlow()

        /** 안내 화면의 "탈퇴하기". 확인 대화상자를 연다. 서버는 부르지 않는다 */
        fun onWithdrawClicked() {
            val state = _uiState.value
            if (state.isWithdrawing || state.finished) return
            _uiState.update { it.copy(confirming = true) }
        }

        /** 대화상자의 "계속 쓸게요"나 바깥·뒤로. 대화상자를 닫는다 */
        fun onDismissConfirm() {
            _uiState.update { it.copy(confirming = false) }
        }

        /** 대화상자의 "탈퇴하기". 열린 대화상자에서만, 진행 중이 아닐 때 한 번 부른다 */
        fun onConfirm() {
            val state = _uiState.value
            if (!state.confirming || state.isWithdrawing || state.finished) return
            _uiState.update { it.copy(confirming = false, isWithdrawing = true, failed = false) }
            viewModelScope.launch {
                val result =
                    try {
                        repository.withdraw()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Repository는 실패를 던지지 않는다. 그래도 진행 중에 멈춰 있지 않게 실패로 둔다
                        WithdrawalResult.Failure
                    }
                _uiState.update {
                    when (result) {
                        WithdrawalResult.Withdrawn, WithdrawalResult.LoginRequired -> it.copy(isWithdrawing = false, finished = true)
                        WithdrawalResult.Failure -> it.copy(isWithdrawing = false, failed = true)
                    }
                }
            }
        }
    }
