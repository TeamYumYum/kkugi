package com.nyamnyam.feature.member.ui.memberhome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.MemberRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층).
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only). Retrofit·Room DAO·DataSource를
 * 직접 import하지 않는다. 여러 ViewModel이 같은 로직을 쓸 때만 domain/의 UseCase를 받는다.
 * 안드로이드 UI 타입은 참조하지 않는다(규칙 viewmodel-no-android-context).
 *
 * 마이 탭이 생기기 전까지 이 화면이 로그아웃 자리다(S15P31E101-134 4장 Q1). 로그아웃을 마치면 :app이 로그인 화면으로 보낸다.
 */
@HiltViewModel
class MemberHomeViewModel
    @Inject
    constructor(
        private val repository: MemberRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(MemberHomeUiState())
        val uiState: StateFlow<MemberHomeUiState> = _uiState.asStateFlow()

        fun onRefresh() {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true) }
                // Repository 호출 자리
                _uiState.update { it.copy(isLoading = false) }
            }
        }

        /** 로그아웃. 진행 중이거나 이미 마쳤으면 다시 부르지 않는다. Repository가 실패를 던지지 않고 로컬 로그아웃까지 마친다 */
        fun onLogout() {
            val state = _uiState.value
            if (state.isLoggingOut || state.loggedOut) return
            _uiState.update { it.copy(isLoggingOut = true) }
            viewModelScope.launch {
                try {
                    repository.logout()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Repository는 실패를 던지지 않는다. 그래도 버튼이 막힌 채 남지 않게 끝낸다
                }
                _uiState.update { it.copy(isLoggingOut = false, loggedOut = true) }
            }
        }
    }
