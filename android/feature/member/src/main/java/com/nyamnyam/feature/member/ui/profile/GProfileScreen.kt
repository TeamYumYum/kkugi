package com.nyamnyam.feature.member.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GConfirmDialog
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
import com.nyamnyam.feature.member.ui.onboarding.birthDateInput
import com.nyamnyam.feature.member.ui.onboarding.birthDateSheetError
import com.nyamnyam.feature.member.ui.onboarding.decimalInput
import com.nyamnyam.feature.member.ui.onboarding.heightSheetError
import java.math.BigDecimal

/**
 * Y2. 기존 편집값을 모두 보존하고 몸무게는 체중 기록에서만 변경한다.
 * 한 화면에 한 구역만 보인다(S15P31E101-624 D5). 저장은 구역과 상관없이 프로필 전체를 보낸다. 수정 API가 프로필을 통째로 바꾸기 때문이다.
 *
 * @param section 보일 구역. 마이의 머리 카드는 [ProfileSection.IDENTITY], 목표·신체 정보 카드는 [ProfileSection.BODY]로 연다
 */
@Composable
internal fun GProfileScreen(
    uiState: ProfileUiState,
    actions: ProfileActions,
    section: ProfileSection,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    latestWeightKg: BigDecimal? = null,
    onOpenWeightRecords: () -> Unit = {},
) {
    var avatarSheet by rememberSaveable { mutableStateOf(false) }
    val enabled = !uiState.isSaving && uiState.exit == null
    // 저장하지 않은 입력이 있으면 나가기 전에 한 번 묻는다. 입력 시트의 "확인"이 저장처럼 보여 고친 값을 잃는 일이 있었다(S15P31E101-624 D9)
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val leaveGuarded = uiState.isDirty && !uiState.isSaving && uiState.exit == null
    // 저장 응답을 기다리는 동안에는 뒤로를 받기만 한다. 이때 물으면 저장이 끝난 뒤에도 "저장하지 않고 나갈까요?"가 남는다(리뷰 F3)
    BackHandler(enabled = uiState.isSaving && uiState.exit == null) {}
    BackHandler(enabled = leaveGuarded) { confirmLeave = true }
    // 묻는 중에 저장할 것이 없어지면 물음을 거둔다
    LaunchedEffect(leaveGuarded) {
        if (!leaveGuarded) confirmLeave = false
    }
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
        // 보이는 구역의 칸만 고른다. 다른 구역의 칸은 화면에 없어 초점을 받을 수 없다
        val target =
            when (section) {
                ProfileSection.IDENTITY -> nicknameTarget.takeIf { uiState.errors.nickname != null }
                ProfileSection.BODY ->
                    when {
                        uiState.errors.height != null -> heightTarget
                        uiState.errors.birthDate != null -> birthDateTarget
                        else -> null
                    }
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
        title = ProfileTexts.title(section),
        onBack = {
            when {
                uiState.isSaving -> Unit
                leaveGuarded -> confirmLeave = true
                else -> actions.onBack()
            }
        },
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
                    // 저장할 것이 있을 때만 켠다. 버튼이 켜지는 것이 "아직 저장 전"이라는 표시다
                    enabled = enabled && uiState.isDirty,
                )
            }
        },
    ) {
        val form = uiState.form
        when {
            form != null && section == ProfileSection.IDENTITY -> {
                GCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                    ) {
                        GCharacter(uiState.avatar.gPose(), Modifier.size(112.dp), MyTexts.avatarName(uiState.avatar))
                        // 아래 "저장"이 이 화면의 주 버튼이라 그림 버튼은 한 단계 낮춘다
                        GButton(
                            "프로필 그림 바꾸기",
                            { avatarSheet = true },
                            enabled = enabled,
                            tone = GButtonTone.Neutral,
                        )
                    }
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
            }
            form != null -> {
                // 두 줄로 넘어가는 안내라 어절 단위로 끊는다. 글자 단위 기본값은 낱말 가운데서 끊긴다
                GText(
                    ProfileTexts.BODY_PURPOSE,
                    color = GTheme.colors.muted,
                    style =
                        GTheme.typography.body.copy(
                            lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase),
                            localeList = LocaleList("ko-KR"),
                        ),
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
                            sanitize = ::birthDateInput,
                            validate = { birthDateSheetError(it) },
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
                            sanitize = ::decimalInput,
                            validate = ::heightSheetError,
                            limitHint = OnboardingTexts::heightInputLimit,
                        )
                    }
                    GMemberRow(MyTexts.WEIGHT_NOW, MyTexts.weightKg(latestWeightKg), enabled, onClick = onOpenWeightRecords)
                    GText(ProfileTexts.WEIGHT_HINT, color = GTheme.colors.muted)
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
    if (avatarSheet && uiState.form != null && section == ProfileSection.IDENTITY) {
        GSheet({ avatarSheet = false }, ProfileTexts.AVATAR_SHEET_TITLE) {
            GText(ProfileTexts.AVATAR_SHEET_DESCRIPTION)
            GAvatarGrid(uiState.avatar, enabled = enabled) { avatar ->
                actions.onAvatarSelect(avatar)
                // 상태만 끄면 시트가 전환 없이 사라진다. 덮개 탭과 같은 내려가는 전환 뒤 닫는다(S15P31E101-630)
                dismiss()
            }
        }
    }
    if (confirmLeave) {
        // 팀 공통 나가기 확인. 루틴 편집과 같은 가운데 대화상자 형식이다(S15P31E101-701)
        GConfirmDialog(
            title = ProfileTexts.LEAVE_TITLE,
            message = ProfileTexts.LEAVE_BODY,
            confirmLabel = ProfileTexts.LEAVE_DISCARD,
            onConfirm = {
                confirmLeave = false
                actions.onBack()
            },
            dismissLabel = ProfileTexts.LEAVE_STAY,
            onDismiss = { confirmLeave = false },
        )
    }
}

/**
 * 꾸기 그림 여덟 장을 네 칸씩 두 줄로 놓는다. 그림을 누르면 고른다. 전에는 그림 아래 이름 칩만 눌려 그림을 눌러도 반응이 없었다(S15P31E101-624 D9).
 * 이름은 쓰지 않고 화면 읽기에만 알린다. 지금 그림은 테두리로 표시한다
 */
@Composable
private fun GAvatarGrid(
    selected: ProfileAvatar,
    enabled: Boolean,
    onSelect: (ProfileAvatar) -> Unit,
) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
        ProfileAvatar.entries.chunked(AVATARS_PER_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                row.forEach { avatar ->
                    val isSelected = avatar == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .background(if (isSelected) GTheme.colors.primarySoft else GTheme.colors.neutral)
                            .then(if (isSelected) Modifier.border(AVATAR_SELECTED_BORDER, GTheme.colors.primary, CircleShape) else Modifier)
                            .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton) { onSelect(avatar) },
                        contentAlignment = Alignment.Center,
                    ) {
                        GCharacter(avatar.gPose(), Modifier.fillMaxSize(AVATAR_FILL), MyTexts.avatarName(avatar))
                    }
                }
                repeat(AVATARS_PER_ROW - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** 그림 고르기 한 줄의 개수와, 원 안에서 그림이 차지하는 비율, 고른 그림의 테두리 두께 */
private const val AVATARS_PER_ROW = 4
private const val AVATAR_FILL = 0.78f
private val AVATAR_SELECTED_BORDER = 3.dp

/** 저장 오류가 난 칸으로 스크롤하고 초점을 옮기는 대상. 기존 ProfileScreen의 FieldTarget과 같은 구조다 */
private class GFieldTarget {
    val focus = FocusRequester()
    val bringIntoView = BringIntoViewRequester()
}

private fun Modifier.gErrorTarget(target: GFieldTarget): Modifier =
    bringIntoViewRequester(target.bringIntoView).focusRequester(target.focus)
