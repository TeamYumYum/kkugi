package com.nyamnyam.feature.member.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiSnackbarTone
import com.nyamnyam.designsystem.component.KkugiSnackbarVisuals
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.ui.onboarding.OnboardingTexts
import kotlinx.coroutines.launch

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [ProfileScreen]에 넘기고, 일회성 이벤트(저장과 그림 변경의 완료·실패 안내)를 처리한다.
 * 다시 로그인해야 하면 안내한 뒤 로그인으로, 온보딩 전 회원이면 온보딩으로 간다. 이것은 상태라서 화면이 다시 만들어져도 다시 처리한다.
 * 이동을 기다리는 동안에는 시스템 뒤로와 앱바 뒤로를 막아, 끊긴 세션으로 이전 화면에 남지 않게 한다(리뷰 F4).
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param onBack 앱바의 뒤로. :app이 이전 화면으로 돌아간다
 * @param onLoginRequired 토큰이 통하지 않을 때. :app이 백스택을 지우고 로그인으로 간다
 * @param onOnboardingRequired 서버가 온보딩 전 회원으로 볼 때. :app이 백스택을 지우고 온보딩으로 간다
 * @param section 보일 구역. 그림·닉네임 또는 건강 목표·신체 정보다(S15P31E101-624 D5)
 */
@Composable
fun ProfileRoute(
    onBack: () -> Unit,
    onLoginRequired: () -> Unit,
    onOnboardingRequired: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel(),
    onOpenWeightRecords: () -> Unit = {},
    section: ProfileSection = ProfileSection.IDENTITY,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestWeightKg by viewModel.gLatestWeight.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onGResumed() }
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnLoginRequired by rememberUpdatedState(onLoginRequired)
    val currentOnOnboardingRequired by rememberUpdatedState(onOnboardingRequired)
    val leaving = uiState.exit != null

    // 뒤로 가면 이 화면이 꺼지며 아래 이동이 취소되므로, 이동할 때까지 뒤로를 받기만 하고 무시한다
    BackHandler(enabled = leaving) {}

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ProfileEvent.Saved ->
                    launch {
                        snackbarHostState.showSnackbar(
                            KkugiSnackbarVisuals(message = ProfileTexts.SAVED, tone = KkugiSnackbarTone.Positive),
                        )
                    }
                ProfileEvent.SaveFailed ->
                    launch {
                        val result =
                            snackbarHostState.showSnackbar(
                                KkugiSnackbarVisuals(
                                    message = ProfileTexts.SAVE_FAILED,
                                    actionLabel = ProfileTexts.RETRY,
                                    tone = KkugiSnackbarTone.Critical,
                                    duration = SnackbarDuration.Long,
                                ),
                            )
                        if (result == SnackbarResult.ActionPerformed) viewModel.onRetrySave()
                    }
                ProfileEvent.AvatarChanged ->
                    launch {
                        snackbarHostState.showSnackbar(
                            KkugiSnackbarVisuals(message = ProfileTexts.AVATAR_CHANGED, tone = KkugiSnackbarTone.Positive),
                        )
                    }
                ProfileEvent.AvatarChangeFailed ->
                    launch {
                        snackbarHostState.showSnackbar(
                            KkugiSnackbarVisuals(message = ProfileTexts.AVATAR_CHANGE_FAILED, tone = KkugiSnackbarTone.Critical),
                        )
                    }
            }
        }
    }

    // 다시 로그인은 안내를 닫거나 "로그인"을 누르면 가고, 온보딩은 바로 간다
    LaunchedEffect(uiState.exit) {
        when (uiState.exit) {
            ProfileExit.LOGIN -> {
                snackbarHostState.showSnackbar(
                    KkugiSnackbarVisuals(
                        message = OnboardingTexts.LOGIN_REQUIRED,
                        actionLabel = OnboardingTexts.LOGIN,
                        tone = KkugiSnackbarTone.Critical,
                        duration = SnackbarDuration.Short,
                    ),
                )
                currentOnLoginRequired()
            }
            ProfileExit.ONBOARDING -> currentOnOnboardingRequired()
            null -> Unit
        }
    }

    GTheme {
        GProfileScreen(
            latestWeightKg = latestWeightKg,
            onOpenWeightRecords = { if (!leaving) onOpenWeightRecords() },
            uiState = uiState,
            section = section,
            actions =
                ProfileActions(
                    onNicknameChange = viewModel::onNicknameChange,
                    onHealthGoalSelect = viewModel::onHealthGoalSelect,
                    onGenderSelect = viewModel::onGenderSelect,
                    onBirthDateChange = viewModel::onBirthDateChange,
                    onHeightChange = viewModel::onHeightChange,
                    onActivityLevelSelect = viewModel::onActivityLevelSelect,
                    onAvatarSelect = viewModel::onAvatarSelect,
                    onSave = viewModel::onSave,
                    onRetryLoad = viewModel::onRetryLoad,
                    onBack = { if (!leaving) onBack() },
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}
