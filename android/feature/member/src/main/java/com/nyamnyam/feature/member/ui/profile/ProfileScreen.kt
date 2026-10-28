package com.nyamnyam.feature.member.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.component.KkugiChipSize
import com.nyamnyam.designsystem.component.KkugiSegmentedButton
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.ui.onboarding.BirthDateVisualTransformation
import com.nyamnyam.feature.member.ui.onboarding.FieldLabel
import com.nyamnyam.feature.member.ui.onboarding.OnboardingTexts

/** 스낵바가 하단 고정 버튼 영역(높이 72) 위에 뜨도록 띄우는 간격. 온보딩과 같다 */
private val SNACKBAR_BOTTOM_OFFSET = 76.dp

/** 스낵바 좌우 여백 */
private val SNACKBAR_SIDE_PADDING = 8.dp

/** 입력 본문 위 꾸기 그림 지름(화면 설계 my-profile) */
private val AVATAR_SIZE = 88.dp

/** 프로필 화면이 받는 사용자 동작. */
class ProfileActions(
    val onNicknameChange: (String) -> Unit = {},
    val onHealthGoalSelect: (HealthGoal) -> Unit = {},
    val onGenderSelect: (Gender) -> Unit = {},
    val onBirthDateChange: (String) -> Unit = {},
    val onHeightChange: (String) -> Unit = {},
    val onActivityLevelSelect: (ActivityLevel) -> Unit = {},
    val onAvatarSelect: (ProfileAvatar) -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onBack: () -> Unit = {},
)

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집과 일회성 이벤트 처리는 [ProfileRoute]가 맡는다.
 *
 * 화면 설계 my-profile을 따른다. 앱바, 입력 본문(꾸기 그림, 닉네임, 목표, 키, 생년월일, 성별, 하루 활동량), 하단 고정 "저장하기"다.
 * 몸무게는 프로필에 두지 않고 마이의 "체중 기록"에서 보고 바꾼다(S15P31E101-334).
 * 목표는 계약의 세 가지(체중 감량, 지금 체중 유지, 근력 키우기)다. 프로필 사진 자리에는 회원이 고른 꾸기 그림과 연필 표시를 둔다. 누르면 그림 고르기 시트가 열리고, 고르면 시트를 닫고 바로 저장한다(Q-MEMBER-14, S15P31E101-337).
 */
@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    actions: ProfileActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    // 저장 결과(입력 확인 또는 서버 거절)를 기다리는 중이면 true. 결과에 오류가 있으면 첫 오류 칸으로 한 번만 옮긴다(리뷰 F2).
    // 입력하는 동안에는 켜지지 않아 초점을 빼앗지 않는다. 스낵바의 "다시 시도"도 저장 중 상태를 거치므로 함께 잡는다
    var awaitingSaveResult by remember { mutableStateOf(false) }
    // 그림 고르기 시트. 화면 회전에도 열린 채로 남는다
    var avatarSheetOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.isSaving) {
        if (uiState.isSaving) awaitingSaveResult = true
    }
    Box(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        Column(modifier = Modifier.fillMaxSize()) {
            KkugiAppBar(title = ProfileTexts.TITLE, onBack = actions.onBack)
            val form = uiState.form
            when {
                form != null -> {
                    ProfileFields(
                        form = form,
                        errors = uiState.errors,
                        avatar = uiState.avatar,
                        avatarEnabled = !uiState.isChangingAvatar,
                        onAvatarClick = { avatarSheetOpen = true },
                        actions = actions,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        focusFirstError = awaitingSaveResult && !uiState.isSaving,
                        onSaveResultHandled = { awaitingSaveResult = false },
                    )
                    KkugiBottomCta {
                        KkugiButton(
                            text = ProfileTexts.SAVE,
                            onClick = {
                                awaitingSaveResult = true
                                actions.onSave()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            loading = uiState.isSaving,
                        )
                    }
                }
                uiState.status == ProfileStatus.LOAD_FAILED ->
                    LoadFailed(onRetry = actions.onRetryLoad, modifier = Modifier.fillMaxWidth().weight(1f))
                else -> Loading(modifier = Modifier.fillMaxWidth().weight(1f))
            }
        }
        if (avatarSheetOpen && uiState.form != null) {
            KkugiBottomSheet(
                onDismissRequest = { avatarSheetOpen = false },
                title = ProfileTexts.AVATAR_SHEET_TITLE,
                description = ProfileTexts.AVATAR_SHEET_DESCRIPTION,
            ) {
                AvatarOptions(
                    selected = uiState.avatar,
                    onSelect = { avatar ->
                        avatarSheetOpen = false
                        actions.onAvatarSelect(avatar)
                    },
                )
            }
        }
        KkugiSnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = SNACKBAR_SIDE_PADDING, end = SNACKBAR_SIDE_PADDING, bottom = SNACKBAR_BOTTOM_OFFSET),
        )
    }
}

/**
 * 입력 본문. 목표와 활동량은 하나만 고르는 칩 묶음이라 라디오로 읽힌다.
 *
 * @param focusFirstError 저장 결과가 막 나왔다. 오류가 있으면 화면 위쪽부터 첫 오류 칸을 보이게 하고 초점을 옮겨
 * TalkBack이 그 칸과 오류를 읽게 한다. 처리한 뒤 [onSaveResultHandled]를 부른다
 */
@Composable
private fun ProfileFields(
    form: ProfileForm,
    errors: ProfileErrors,
    avatar: ProfileAvatar,
    avatarEnabled: Boolean,
    onAvatarClick: () -> Unit,
    actions: ProfileActions,
    modifier: Modifier,
    focusFirstError: Boolean = false,
    onSaveResultHandled: () -> Unit = {},
) {
    val spacing = KkugiTheme.spacing
    val nickname = remember { FieldTarget() }
    val height = remember { FieldTarget() }
    val birthDate = remember { FieldTarget() }
    LaunchedEffect(focusFirstError) {
        if (!focusFirstError) return@LaunchedEffect
        val target =
            when {
                errors.nickname != null -> nickname
                errors.height != null -> height
                errors.birthDate != null -> birthDate
                else -> null
            }
        // 처리 완료를 먼저 알리면 키가 바뀌어 스크롤이 취소되므로 옮긴 뒤에 알린다
        try {
            if (target != null) {
                target.bringIntoView.bringIntoView()
                target.focus.requestFocus()
            }
        } finally {
            onSaveResultHandled()
        }
    }
    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.globalGutter, top = spacing.navToTitle, end = spacing.globalGutter, bottom = spacing.x6),
    ) {
        ProfileAvatarButton(
            avatar = avatar,
            size = AVATAR_SIZE,
            enabled = avatarEnabled,
            onClick = onAvatarClick,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(modifier = Modifier.height(spacing.x6))
        KkugiTextField(
            value = form.nickname,
            onValueChange = actions.onNicknameChange,
            modifier = Modifier.errorTarget(nickname),
            label = "닉네임",
            description = ProfileTexts.NICKNAME_DESCRIPTION,
            errorMessage = errors.nickname?.let { OnboardingTexts.nicknameError(it, form.nickname) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        Spacer(modifier = Modifier.height(spacing.x6))
        FieldLabel(text = ProfileTexts.HEALTH_GOAL)
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.x2),
            verticalArrangement = Arrangement.spacedBy(spacing.x2),
        ) {
            HealthGoal.entries.forEach { goal ->
                KkugiChip(
                    text = OnboardingTexts.healthGoalTitle(goal),
                    selected = form.healthGoal == goal,
                    onClick = { actions.onHealthGoalSelect(goal) },
                    role = Role.RadioButton,
                )
            }
        }
        Spacer(modifier = Modifier.height(spacing.x6))
        KkugiTextField(
            value = form.height,
            onValueChange = actions.onHeightChange,
            modifier = Modifier.errorTarget(height),
            label = "키",
            unit = "cm",
            errorMessage = errors.height?.let(OnboardingTexts::heightError),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        )
        Spacer(modifier = Modifier.height(spacing.x6))
        KkugiTextField(
            value = form.birthDate,
            onValueChange = actions.onBirthDateChange,
            modifier = Modifier.errorTarget(birthDate),
            label = "생년월일",
            placeholder = "예: 1998.03.14",
            errorMessage = errors.birthDate?.let(OnboardingTexts::birthDateError),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            visualTransformation = BirthDateVisualTransformation,
        )
        Spacer(modifier = Modifier.height(spacing.x6))
        FieldLabel(text = ProfileTexts.GENDER)
        KkugiSegmentedButton(
            options = Gender.entries.map(OnboardingTexts::genderLabel),
            selectedIndex = form.gender.ordinal,
            onSelect = { actions.onGenderSelect(Gender.entries[it]) },
        )
        Spacer(modifier = Modifier.height(spacing.x6))
        FieldLabel(text = ProfileTexts.ACTIVITY_LEVEL)
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.x2),
            verticalArrangement = Arrangement.spacedBy(spacing.x2),
        ) {
            ActivityLevel.entries.forEach { level ->
                KkugiChip(
                    text = ProfileTexts.activityChip(level),
                    selected = form.activityLevel == level,
                    onClick = { actions.onActivityLevelSelect(level) },
                    size = KkugiChipSize.Small,
                    role = Role.RadioButton,
                )
            }
        }
    }
}

/** 저장 오류가 났을 때 보이게 하고 초점을 옮길 입력란. */
private class FieldTarget {
    val focus = FocusRequester()
    val bringIntoView = BringIntoViewRequester()
}

private fun Modifier.errorTarget(target: FieldTarget): Modifier = bringIntoViewRequester(target.bringIntoView).focusRequester(target.focus)

/** 프로필을 읽는 중. 스크린 리더는 진행 표시를 "불러오는 중"으로 읽는다. */
@Composable
private fun Loading(modifier: Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.semantics { contentDescription = ProfileTexts.LOADING },
            color = KkugiTheme.colors.fgBrand,
        )
    }
}

/** 프로필을 읽지 못했을 때 본문 자리의 안내와 다시 시도 버튼. */
@Composable
private fun LoadFailed(
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = modifier.padding(horizontal = spacing.globalGutter),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = ProfileTexts.LOAD_FAILED,
            color = KkugiTheme.colors.fgNeutralMuted,
            style = KkugiTheme.typography.t5,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.x3))
        KkugiButton(text = ProfileTexts.RETRY, onClick = onRetry, variant = KkugiButtonVariant.NeutralWeak)
    }
}

private val PreviewForm =
    ProfileForm(
        nickname = "지현",
        healthGoal = HealthGoal.LOSE,
        gender = Gender.FEMALE,
        birthDate = "19980314",
        height = "163",
        activityLevel = ActivityLevel.MODERATE,
    )

@Preview(name = "프로필 수정", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun ProfileScreenPreview() {
    KkugiTheme {
        ProfileScreen(uiState = ProfileUiState(status = ProfileStatus.READY, form = PreviewForm), actions = ProfileActions())
    }
}

@Preview(name = "프로필 수정 · 오류", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun ProfileScreenErrorPreview() {
    KkugiTheme {
        ProfileScreen(
            uiState =
                ProfileUiState(
                    status = ProfileStatus.READY,
                    form = PreviewForm.copy(nickname = "꾸준히기록하는지현이에요!", height = "99"),
                    errors = ProfileErrors(nickname = NicknameError.TOO_LONG, height = MeasureError.OUT_OF_RANGE),
                ),
            actions = ProfileActions(),
        )
    }
}

@Preview(name = "프로필 · 불러오기 실패", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun ProfileScreenLoadFailedPreview() {
    KkugiTheme {
        ProfileScreen(uiState = ProfileUiState(status = ProfileStatus.LOAD_FAILED), actions = ProfileActions())
    }
}
