package com.nyamnyam.feature.member.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.MemberRepository
import com.nyamnyam.feature.member.data.model.LoginFailure
import com.nyamnyam.feature.member.data.model.LoginResult
import com.nyamnyam.feature.member.data.model.SocialProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 로그인 화면(REQ-MEMBER-01·02). 소셜 SDK 호출은 Activity가 필요해 [LoginRoute]가 하고, 이 ViewModel은 SDK 결과로 서버 로그인을 한다
 * (규칙 viewmodel-no-android-context, 플랜 설계 결정 1). 의존성은 Repository 인터페이스만 받는다.
 * 로그인이 만료돼 이 화면에 왔으면 만료 안내를 한 번 보인다. 직접 로그아웃했으면 안내하지 않는다(S15P31E101-134 설계 결정 8).
 */
@HiltViewModel
class LoginViewModel
    @Inject
    constructor(
        private val repository: MemberRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(LoginUiState())
        val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

        private val _events = Channel<LoginEvent>(Channel.BUFFERED)
        val events: Flow<LoginEvent> = _events.receiveAsFlow()

        init {
            viewModelScope.launch {
                val recent = repository.lastLoginProvider()
                _uiState.update { it.copy(recentProvider = recent) }
                if (repository.takeExpiredNotice()) _events.send(LoginEvent.ShowMessage(LoginMessage.EXPIRED))
                if (repository.takeWithdrawnNotice()) _events.send(LoginEvent.ShowMessage(LoginMessage.WITHDRAWN))
            }
        }

        /**
         * 버튼을 눌렀을 때. 다른 로그인이 진행 중이면 거짓을 돌려주고 아무것도 하지 않는다. 참이면 화면이 SDK 로그인을 시작한다.
         */
        fun onSignInStart(provider: SocialProvider): Boolean {
            if (_uiState.value.isBusy) return false
            _uiState.update { it.copy(signingIn = provider) }
            return true
        }

        /** SDK 로그인 결과. 성공하면 서버에 로그인하고, 실패하면 안내를 고른다. 취소는 안내 없이 버튼을 다시 연다. */
        fun onSignInResult(
            provider: SocialProvider,
            result: SocialSignInResult,
        ) {
            when (result) {
                is SocialSignInResult.Success -> login(provider, result)
                SocialSignInResult.Cancelled -> finish()
                SocialSignInResult.NotConfigured -> finish(LoginMessage.NOT_CONFIGURED)
                is SocialSignInResult.Failed -> finish(LoginMessage.RETRY)
            }
        }

        private fun login(
            provider: SocialProvider,
            result: SocialSignInResult.Success,
        ) {
            viewModelScope.launch {
                when (val login = repository.login(provider, result.providerToken, result.displayName)) {
                    is LoginResult.Success -> {
                        _uiState.update { it.copy(signingIn = null, recentProvider = provider) }
                        _events.send(LoginEvent.LoggedIn(onboarded = login.onboarded))
                    }
                    is LoginResult.Failure -> finish(login.reason.toMessage())
                }
            }
        }

        /**
         * 심사용 테스트 계정으로 로그인한다(S15P31E101-312). 다른 로그인이 진행 중이면 무시한다. 성공하면 소셜 로그인과 같이 다음 화면으로 간다.
         * 저장소가 마지막 제공자를 `review`로 덮어쓰므로 다음에 로그인 화면을 열면 "최근 로그인" 표시가 없다. 이전 제공자를 남기면 심사 계정을
         * 탈퇴할 때 이전 사용자의 카카오 연결을 끊게 되므로 덮어쓴다.
         */
        fun onReviewLogin(
            loginId: String,
            password: String,
        ) {
            if (_uiState.value.isBusy) return
            _uiState.update { it.copy(reviewSigningIn = true) }
            viewModelScope.launch {
                when (val login = repository.loginWithReviewAccount(loginId.trim(), password)) {
                    is LoginResult.Success -> {
                        _uiState.update { it.copy(reviewSigningIn = false) }
                        _events.send(LoginEvent.LoggedIn(onboarded = login.onboarded))
                    }
                    is LoginResult.Failure -> finish(login.reason.toMessage())
                }
            }
        }

        private fun finish(message: LoginMessage? = null) {
            _uiState.update { it.copy(signingIn = null, reviewSigningIn = false) }
            if (message != null) viewModelScope.launch { _events.send(LoginEvent.ShowMessage(message)) }
        }

        private fun LoginFailure.toMessage(): LoginMessage =
            when (this) {
                LoginFailure.NETWORK -> LoginMessage.NETWORK
                LoginFailure.INVALID_REVIEW_CREDENTIALS -> LoginMessage.REVIEW_INVALID
                LoginFailure.REVIEW_LOGIN_UNAVAILABLE -> LoginMessage.REVIEW_UNAVAILABLE
                LoginFailure.INVALID_SOCIAL_TOKEN, LoginFailure.UNKNOWN -> LoginMessage.RETRY
            }
    }
