package com.nyamnyam.feature.member.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.ui.g.GMemberEditableRow
import com.nyamnyam.feature.member.ui.g.GMemberField
import com.nyamnyam.feature.member.ui.g.GMemberPage
import com.nyamnyam.feature.member.ui.g.GMemberRow
import com.nyamnyam.feature.member.ui.g.gPose
import com.nyamnyam.feature.member.ui.my.MyTexts
import com.nyamnyam.feature.member.ui.onboarding.BirthDateVisualTransformation
import com.nyamnyam.feature.member.ui.onboarding.GActivityRow
import com.nyamnyam.feature.member.ui.onboarding.GGenderChoices
import com.nyamnyam.feature.member.ui.onboarding.OnboardingTexts
import java.math.BigDecimal

/** Y2. 기존 편집값을 모두 보존하고 몸무게는 체중 기록에서만 변경한다. */
@Composable
internal fun GProfileScreen(
    uiState: ProfileUiState,
    actions: ProfileActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    latestWeightKg: BigDecimal? = null,
    onOpenWeightRecords: () -> Unit = {},
) {
    var avatarSheet by rememberSaveable { mutableStateOf(false) }
    val enabled = !uiState.isSaving && uiState.exit == null
    // 저장 결과(입력 확인 또는 서버 거절)를 기다리는 중이면 true. 결과에 오류가 있으면 첫 오류 칸을 보이게 하고 초점을 한 번 옮긴다.
    // 기존 ProfileScreen의 동작을 옮긴 것이다(리뷰 F2). 입력하는 동안에는 켜지지 않아 초점을 빼앗지 않는다
    var awaitingSaveResult by remember { mutableStateOf(false) }
    val nicknameTarget = remember { GFieldTarget() }
    val birthDateTarget = remember { GFieldTarget() }
    val heightTarget = remember { GFieldTarget() }
    LaunchedEffect(uiState.isSaving) {
        if (uiState.isSaving) awaitingSaveResult = true
    }
    LaunchedEffect(awaitingSaveResult && !uiState.isSaving) {
        if (!awaitingSaveResult || uiState.isSaving) return@LaunchedEffect
        val target =
            when {
                uiState.errors.nickname != null -> nicknameTarget
                uiState.errors.height != null -> heightTarget
                uiState.errors.birthDate != null -> birthDateTarget
                else -> null
            }
        // 처리 완료를 먼저 알리면 키가 바뀌어 스크롤이 취소되므로 옮긴 뒤에 알린다
        try {
            if (target != null) {
                target.bringIntoView.bringIntoView()
                target.focus.requestFocus()
            }
        } finally {
            awaitingSaveResult = false
        }
    }
    GMemberPage(
        modifier,
        title = "프로필 고치기",
        onBack = actions.onBack,
        snackbarHostState = snackbarHostState,
        footer = {
            if (uiState.form != null) {
                GButton(
                    if (uiState.isSaving) "저장하는 중" else "저장",
                    {
                        awaitingSaveResult = true
                        actions.onSave()
                    },
                    Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
            }
        },
    ) {
        val form = uiState.form
        when {
            form != null -> {
                GCard(Modifier.fillMaxWidth()) {
                    GCharacter(uiState.avatar.gPose(), Modifier.size(88.dp), MyTexts.avatarName(uiState.avatar))
                    GButton("프로필 그림 바꾸기", { avatarSheet = true }, enabled = enabled && !uiState.isChangingAvatar)
                }
                GMemberField(
                    "닉네임",
                    form.nickname,
                    actions.onNicknameChange,
                    modifier = Modifier.gErrorTarget(nicknameTarget),
                    enabled = enabled,
                    error = uiState.errors.nickname?.let { OnboardingTexts.nicknameError(it, form.nickname) },
                    hint = ProfileTexts.NICKNAME_DESCRIPTION,
                )
                GText("건강 목표", style = GTheme.typography.label)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                    HealthGoal.entries.forEach { goal ->
                        GChip(
                            OnboardingTexts.healthGoalTitle(goal),
                            form.healthGoal == goal,
                            { actions.onHealthGoalSelect(goal) },
                            enabled = enabled,
                        )
                    }
                }
                GText("신체 정보", style = GTheme.typography.label)
                GCard(Modifier.fillMaxWidth()) {
                    GText("성별", style = GTheme.typography.label)
                    GGenderChoices(form.gender, actions.onGenderSelect, enabled)
                    Column(Modifier.gErrorTarget(birthDateTarget)) {
                        GMemberEditableRow(
                            "생년월일",
                            form.birthDate,
                            OnboardingTexts.birthDateDisplay(form.birthDate),
                            actions.onBirthDateChange,
                            enabled = enabled,
                            error = uiState.errors.birthDate?.let(OnboardingTexts::birthDateError),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            visualTransformation = BirthDateVisualTransformation,
                        )
                    }
                    Column(Modifier.gErrorTarget(heightTarget)) {
                        GMemberEditableRow(
                            "키",
                            form.height,
                            "${form.height}cm",
                            actions.onHeightChange,
                            enabled = enabled,
                            suffix = "cm",
                            error = uiState.errors.height?.let(OnboardingTexts::heightError),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                    GMemberRow("몸무게", MyTexts.weightKg(latestWeightKg), enabled, onOpenWeightRecords)
                    GText("몸무게는 체중 기록에서 바꿀 수 있어요", color = GTheme.colors.muted)
                    GActivityRow(form.activityLevel, actions.onActivityLevelSelect, enabled)
                }
            }
            uiState.status == ProfileStatus.LOAD_FAILED -> {
                GText(ProfileTexts.LOAD_FAILED)
                GButton(ProfileTexts.RETRY, actions.onRetryLoad, enabled = enabled)
            }
            else -> CircularProgressIndicator()
        }
    }
    if (avatarSheet && uiState.form != null) {
        GSheet({ avatarSheet = false }, ProfileTexts.AVATAR_SHEET_TITLE) {
            GText(ProfileTexts.AVATAR_SHEET_DESCRIPTION)
            ProfileAvatar.entries.forEach { avatar ->
                GCard(Modifier.fillMaxWidth()) {
                    GCharacter(avatar.gPose(), Modifier.size(64.dp), contentDescription = null)
                    GChip(MyTexts.avatarName(avatar), uiState.avatar == avatar, {
                        avatarSheet = false
                        actions.onAvatarSelect(avatar)
                    }, enabled = enabled && !uiState.isChangingAvatar)
                }
            }
        }
    }
}

/** 저장 오류가 난 칸으로 스크롤하고 초점을 옮기는 대상. 기존 ProfileScreen의 FieldTarget과 같은 구조다 */
private class GFieldTarget {
    val focus = FocusRequester()
    val bringIntoView = BringIntoViewRequester()
}

private fun Modifier.gErrorTarget(target: GFieldTarget): Modifier =
    bringIntoViewRequester(target.bringIntoView).focusRequester(target.focus)
