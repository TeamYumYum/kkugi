package com.nyamnyam.feature.member.ui.my

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.ui.g.GMemberPage
import com.nyamnyam.feature.member.ui.g.GMemberRow
import com.nyamnyam.feature.member.ui.g.gPose
import com.nyamnyam.feature.member.ui.onboarding.OnboardingTexts
import com.nyamnyam.feature.member.ui.profile.ProfileTexts

/** Y1. 실제 조회값만 표시하며 미지원 리포트·기기 연결은 노출하지 않는다. */
@Composable
internal fun GMyScreen(
    uiState: MyUiState,
    versionName: String,
    actions: MyActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenBadges: () -> Unit = {},
    onOpenNutritionChat: () -> Unit = {},
) {
    val context = LocalContext.current
    val enabled = !uiState.isLoggingOut && !uiState.loggedOut && uiState.exit == null
    GMemberPage(modifier, title = MyTexts.TITLE, snackbarHostState = snackbarHostState) {
        val profile = uiState.profile
        when {
            profile != null -> {
                GCard(Modifier.fillMaxWidth(), onClick = if (enabled) actions.onEditProfile else null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
                        GCharacter(profile.avatar.gPose(), Modifier.size(56.dp), MyTexts.avatarName(profile.avatar))
                        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                            GText(profile.nickname, style = GTheme.typography.section)
                            GText(OnboardingTexts.healthGoalTitle(profile.healthGoal), color = GTheme.colors.muted)
                        }
                        GText("고치기", color = GTheme.colors.primaryInk)
                    }
                }
                // 줄마다 값 하나와 목적지 하나만 둔다. 목표 칼로리는 Coaching의 목표 화면, 신체 정보는 프로필 수정, 체중 기록은 체중 화면이다.
                // 전에는 목표 칼로리와 신체 정보가 모두 프로필 수정으로 갔고, 몸무게가 두 줄에 나왔다(S15P31E101-604)
                GCard(Modifier.fillMaxWidth()) {
                    GMemberRow(
                        MyTexts.TARGET_CALORIE,
                        MyTexts.dailyTargetKcal(uiState.dailyTargetKcal),
                        enabled,
                        actions.onOpenTargetCalorie,
                    )
                    GMemberRow(MyTexts.BODY_INFO, MyTexts.heightCm(profile.heightCm), enabled, actions.onEditProfile)
                    GMemberRow(MyTexts.WEIGHT_RECORDS, MyTexts.weightKg(uiState.latestWeightKg), enabled, actions.onOpenWeightRecords)
                }
            }
            uiState.status == MyStatus.LOAD_FAILED ->
                GCard(Modifier.fillMaxWidth()) {
                    GText(ProfileTexts.LOAD_FAILED)
                    GButton(ProfileTexts.RETRY, actions.onRetryLoad, enabled = enabled)
                }
            else -> CircularProgressIndicator()
        }
        GCard(Modifier.fillMaxWidth()) {
            GMemberRow("꾸기에게 묻기", enabled = enabled, onClick = onOpenNutritionChat)
            GMemberRow("뱃지 모음", enabled = enabled, onClick = onOpenBadges)
            GMemberRow("알림 설정", enabled = enabled, onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            })
        }
        GCard(Modifier.fillMaxWidth()) {
            GMemberRow(if (uiState.isLoggingOut) MyTexts.LOGGING_OUT else MyTexts.LOGOUT, enabled = enabled, onClick = actions.onLogout)
            GMemberRow(MyTexts.WITHDRAW, enabled = enabled, onClick = actions.onWithdraw)
        }
        GText(MyTexts.version(versionName), color = GTheme.colors.muted, style = GTheme.typography.caption)
    }
}
