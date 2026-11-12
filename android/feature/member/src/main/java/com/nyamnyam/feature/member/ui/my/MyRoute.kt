package com.nyamnyam.feature.member.ui.my

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.component.KkugiSnackbarTone
import com.nyamnyam.designsystem.component.KkugiSnackbarVisuals
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.ui.onboarding.OnboardingTexts
import com.nyamnyam.feature.member.ui.profile.ProfileExit
import com.nyamnyam.feature.member.ui.profile.ProfileTexts
import kotlinx.coroutines.launch

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [MyScreen]에 넘기고, 일회성 이벤트(새로고침 실패 안내)를 처리한다.
 * 화면이 다시 보일 때(RESUMED) ViewModel에 알려, 프로필 수정에서 돌아왔으면 다시 읽게 한다.
 * 다시 로그인해야 하면 안내한 뒤 로그인으로, 온보딩 전 회원이면 온보딩으로 간다. 이동을 기다리는 동안에는 시스템 뒤로를 막는다(프로필 화면과 같다).
 * 로그아웃을 마치면 화면을 옮기지 않는다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다(S15P31E101-134 설계 결정 7).
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 등록한다(ADR-05).
 *
 * @param versionName 화면 아래에 보여 줄 앱 버전. :app이 자기 버전을 넘긴다
 * @param onEditProfile 머리 카드를 눌렀을 때. :app이 그림·닉네임 수정 화면으로 간다
 * @param onOpenWeightRecords "체중 기록" 줄을 눌렀을 때. :app이 Coaching의 체중 화면으로 간다(S15P31E101-71)
 * @param onWithdraw "탈퇴하기"를 눌렀을 때. :app이 탈퇴 안내 화면으로 간다(S15P31E101-286)
 * @param onLoginRequired 토큰이 통하지 않을 때. :app이 백스택을 지우고 로그인으로 간다
 * @param onOnboardingRequired 서버가 온보딩 전 회원으로 볼 때. :app이 백스택을 지우고 온보딩으로 간다
 * @param onOpenTargetCalorie "목표 칼로리" 줄을 눌렀을 때. :app이 Coaching의 목표 칼로리 화면으로 간다. 없으면 그 줄은 눌리지 않는다(S15P31E101-604)
 * @param onEditBody "목표·신체 정보" 카드를 눌렀을 때. :app이 건강 목표·신체 정보 수정 화면으로 간다. 없으면 그 카드는 눌리지 않는다(S15P31E101-624)
 * @param badgeShelf 받은 뱃지 미리보기 자리. Growth 것이라 :app이 꽂는다. 없으면 "뱃지 모음" 줄을 둔다(S15P31E101-624 D6).
 *   둘째 인자가 거짓이면 화면이 잠긴 것이므로 눌리지 않게 그린다
 */
@Composable
fun MyRoute(
    versionName: String,
    onEditProfile: () -> Unit,
    onOpenWeightRecords: () -> Unit,
    onWithdraw: () -> Unit,
    onLoginRequired: () -> Unit,
    onOnboardingRequired: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyViewModel = hiltViewModel(),
    onOpenBadges: () -> Unit = {},
    onOpenNutritionChat: () -> Unit = {},
    onOpenTargetCalorie: (() -> Unit)? = null,
    onEditBody: (() -> Unit)? = null,
    // 마이가 탭에서 빠져 쌓이는 화면이 됐다. :app이 뒤로가기를 넘긴다(S15P31E101-654)
    onBack: (() -> Unit)? = null,
    badgeShelf: (@Composable (Modifier, Boolean) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnLoginRequired by rememberUpdatedState(onLoginRequired)
    val currentOnOnboardingRequired by rememberUpdatedState(onOnboardingRequired)
    val leaving = uiState.exit != null

    BackHandler(enabled = leaving) {}

    // 알림을 켜고 끄는 곳은 기기 설정이다. 다녀오면 바뀌었을 수 있어 화면이 다시 보일 때마다 읽는다(S15P31E101-624 D9)
    val context = LocalContext.current
    var notificationsEnabled by remember { mutableStateOf<Boolean?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onResumed()
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                MyEvent.RefreshFailed ->
                    launch {
                        val result =
                            snackbarHostState.showSnackbar(
                                KkugiSnackbarVisuals(
                                    message = MyTexts.REFRESH_FAILED,
                                    actionLabel = ProfileTexts.RETRY,
                                    tone = KkugiSnackbarTone.Critical,
                                    duration = SnackbarDuration.Long,
                                ),
                            )
                        if (result == SnackbarResult.ActionPerformed) viewModel.onRetryRefresh()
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
        GMyScreen(
            onBack = onBack?.let { back -> { if (!leaving) back() } },
            onOpenBadges = { if (!leaving) onOpenBadges() },
            onOpenNutritionChat = { if (!leaving) onOpenNutritionChat() },
            badgeShelf = badgeShelf,
            notificationsEnabled = notificationsEnabled,
            uiState = uiState,
            versionName = versionName,
            actions =
                MyActions(
                    onEditProfile = {
                        if (!leaving) {
                            viewModel.onEditProfile()
                            onEditProfile()
                        }
                    },
                    onOpenWeightRecords = {
                        if (!leaving) {
                            viewModel.onOpenWeightRecords()
                            onOpenWeightRecords()
                        }
                    },
                    // 목표는 화면이 다시 보일 때(RESUMED) 다시 읽으므로 따로 표시하지 않는다
                    onOpenTargetCalorie = onOpenTargetCalorie?.let { open -> { if (!leaving) open() } },
                    // 건강 목표와 신체 정보도 프로필이다. 돌아오면 다시 읽는다
                    onEditBody =
                        onEditBody?.let { open ->
                            {
                                if (!leaving) {
                                    viewModel.onEditProfile()
                                    open()
                                }
                            }
                        },
                    onRetryLoad = viewModel::onRetryLoad,
                    onLogout = viewModel::onLogout,
                    onWithdraw = { if (!leaving) onWithdraw() },
                ),
            modifier = modifier,
            snackbarHostState = snackbarHostState,
        )
    }
}
