package com.nyamnyam.feature.member.ui.my

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.MemberRepository
import com.nyamnyam.feature.member.data.model.LatestWeightResult
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.ui.profile.ProfileExit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
 * 마이 화면(REQ-MEMBER-04·08). 서버에서 프로필과 현재 몸무게를 읽어 요약을 보여 주고, 이 폰에서 로그아웃한다.
 * 현재 몸무게는 Coaching 체중 기록에서, 하루 목표는 Coaching 계획에서 따로 읽는다(S15P31E101-333). 프로필의 몸무게는 시작 체중이라 현재 몸무게 자리에 쓰지 않는다(S15P31E101-237). 화면은 시작 체중을 변화의 기준으로만 보인다(S15P31E101-624).
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only). 안드로이드 UI 타입은 참조하지 않는다.
 *
 * 프로필은 서버 값이라 [androidx.lifecycle.SavedStateHandle]에 남기지 않는다. 화면 회전에는 이 ViewModel이 살아 있어 다시 읽지 않고,
 * 프로세스가 다시 만들어지면 새 ViewModel이 다시 읽는다. 프로필 수정에 다녀오면 한 번 다시 읽어 고친 값을 보여 준다.
 * 로그아웃을 마치면 화면을 옮기지 않는다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다(S15P31E101-134 설계 결정 7).
 */
@HiltViewModel
class MyViewModel
    @Inject
    constructor(
        private val repository: MemberRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(MyUiState())
        val uiState: StateFlow<MyUiState> = _uiState.asStateFlow()

        private val _events = Channel<MyEvent>(Channel.BUFFERED)
        val events: Flow<MyEvent> = _events.receiveAsFlow()

        /** 진행 중인 불러오기. 끝나기 전에는 새로 부르지 않는다 */
        private var loadJob: Job? = null

        /** 프로필 수정으로 떠났다. 돌아와 화면이 다시 보이면 한 번 다시 읽는다 */
        private var refreshOnReturn = false

        init {
            load()
        }

        /** 처음 불러오기에 실패한 뒤의 "다시 시도". */
        fun onRetryLoad() {
            if (_uiState.value.status == MyStatus.LOAD_FAILED) load()
        }

        /** "프로필 수정"을 눌렀다. 이동은 :app이 하고, 여기서는 돌아왔을 때 다시 읽도록 표시만 한다 */
        fun onEditProfile() {
            refreshOnReturn = true
        }

        /** 진행 중인 가벼운 다시 읽기(하루 목표와 현재 몸무게) */
        private var dailyTargetJob: Job? = null

        /**
         * 화면이 다시 보인다(RESUMED). 프로필 수정에서 돌아왔을 때만 전체를 다시 읽는다.
         * 읽는 중이었다면 그 요청은 수정 전에 보낸 것일 수 있으므로 버리고 새로 읽는다(S15P31E101-189 리뷰 F1).
         * 그 밖에 탭 전환·앱 전환으로 다시 보일 때는 하루 목표와 현재 몸무게만 다시 읽는다. 다른 화면(홈의 다시 계산 등)에서 목표가 바뀌어도
         * 마이 탭이 최신 값을 보이게 하려는 것이다(S15P31E101-333 리뷰 F1). 몸무게도 같다. 목표 칼로리 화면과 주간 리포트에서 체중 화면으로
         * 가서 기록할 수 있기 때문이다(S15P31E101-604 리뷰 F2). 실패하면 보이던 값을 둔다
         */
        fun onResumed() {
            if (refreshOnReturn) {
                refreshOnReturn = false
                load(restart = true)
                return
            }
            if (loadJob?.isActive == true || dailyTargetJob?.isActive == true) return
            dailyTargetJob =
                viewModelScope.launch {
                    val latest = async { loadLatestWeight() }
                    val kcal = loadDailyTarget()
                    val weightKg = (latest.await() as? LatestWeightResult.Loaded)?.weightKg
                    _uiState.update {
                        it.copy(dailyTargetKcal = kcal ?: it.dailyTargetKcal, latestWeightKg = weightKg ?: it.latestWeightKg)
                    }
                }
        }

        /** "체중 기록"을 눌렀다. 기록하면 현재 몸무게가 바뀌므로, 돌아왔을 때 한 번 다시 읽도록 표시만 한다 */
        fun onOpenWeightRecords() {
            refreshOnReturn = true
        }

        /** 새로고침에 실패한 뒤 스낵바의 "다시 시도". */
        fun onRetryRefresh() {
            load()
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
                    // Repository는 실패를 던지지 않는다. 그래도 로그아웃이 막힌 채 남지 않게 끝낸다
                }
                _uiState.update { it.copy(isLoggingOut = false, loggedOut = true) }
            }
        }

        /**
         * 프로필과 현재 몸무게를 함께 읽는다. 아직 읽은 값이 없으면 불러오는 중을 보여 주고, 있으면 그 값을 둔 채 뒤에서 읽는다.
         * 프로필을 읽은 값이 있을 때 실패하면 값을 그대로 두고 [MyEvent.RefreshFailed]를 보낸다.
         * 현재 몸무게만 실패하면 프로필은 보여 주고 이전에 읽은 몸무게를 둔 채 [MyEvent.RefreshFailed]를 보낸다. 처음이면 몸무게 칸이 비어 있고,
         * 안내의 "다시 시도"로 다시 읽는다(S15P31E101-237 리뷰 2).
         *
         * @param restart 참이면 진행 중인 불러오기를 취소하고 새로 읽는다. 거짓이면 진행 중일 때 부르지 않는다
         */
        private fun load(restart: Boolean = false) {
            if (loadJob?.isActive == true) {
                if (!restart) return
                loadJob?.cancel()
            }
            if (_uiState.value.profile == null) _uiState.update { it.copy(status = MyStatus.LOADING) }
            loadJob =
                viewModelScope.launch {
                    val latest = async { loadLatestWeight() }
                    val dailyTarget = async { loadDailyTarget() }
                    val result =
                        try {
                            repository.loadProfile()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            ProfileLoadResult.Failure
                        }
                    val latestWeight = latest.await()
                    val dailyTargetKcal = dailyTarget.await()
                    if (latestWeight == LatestWeightResult.LoginRequired) {
                        _uiState.update { it.copy(exit = ProfileExit.LOGIN) }
                        return@launch
                    }
                    when (result) {
                        is ProfileLoadResult.Loaded -> {
                            _uiState.update {
                                it.copy(
                                    status = MyStatus.READY,
                                    profile = result.profile,
                                    latestWeightKg = (latestWeight as? LatestWeightResult.Loaded)?.weightKg ?: it.latestWeightKg,
                                    // 하루 목표만 실패하면 안내 없이 이전 값을 둔다. 처음이면 칸이 "—"다(플랜 D2)
                                    dailyTargetKcal = dailyTargetKcal ?: it.dailyTargetKcal,
                                )
                            }
                            if (latestWeight == LatestWeightResult.Failure) _events.send(MyEvent.RefreshFailed)
                        }
                        ProfileLoadResult.LoginRequired -> _uiState.update { it.copy(exit = ProfileExit.LOGIN) }
                        ProfileLoadResult.OnboardingRequired -> _uiState.update { it.copy(exit = ProfileExit.ONBOARDING) }
                        ProfileLoadResult.Failure ->
                            if (_uiState.value.profile == null) {
                                _uiState.update { it.copy(status = MyStatus.LOAD_FAILED) }
                            } else {
                                _events.send(MyEvent.RefreshFailed)
                            }
                    }
                }
        }

        private suspend fun loadDailyTarget(): Int? =
            try {
                repository.loadDailyTargetKcal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }

        private suspend fun loadLatestWeight(): LatestWeightResult =
            try {
                repository.loadLatestWeight()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LatestWeightResult.Failure
            }
    }
