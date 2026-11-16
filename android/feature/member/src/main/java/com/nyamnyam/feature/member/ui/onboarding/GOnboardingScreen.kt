package com.nyamnyam.feature.member.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GSelectionCard
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.Nickname
import com.nyamnyam.feature.member.ui.g.GMemberEditableRow
import com.nyamnyam.feature.member.ui.g.GMemberField
import com.nyamnyam.feature.member.ui.g.GMemberHero
import com.nyamnyam.feature.member.ui.g.GMemberPage
import com.nyamnyam.feature.member.ui.g.GMemberRow

/** S2~S5. 검증과 서버 제출은 Route가 연결한 기존 ViewModel이 맡는다. */
@Composable
internal fun GOnboardingScreen(
    uiState: OnboardingUiState,
    actions: OnboardingActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val step = uiState.step
    var repairingNickname by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.errors.nickname) {
        if (uiState.errors.nickname != null && step != OnboardingStep.NICKNAME) repairingNickname = true
    }
    val busy = uiState.isSubmitting || uiState.loginRequired
    val progress =
        when (step) {
            OnboardingStep.NICKNAME -> 1
            OnboardingStep.GOAL -> 2
            OnboardingStep.BODY, OnboardingStep.ACTIVITY -> 3
            OnboardingStep.MEET -> 0
        }
    GMemberPage(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        footer = {
            GButton(
                when {
                    uiState.isSubmitting -> "저장하는 중"
                    step == OnboardingStep.MEET -> "홈으로"
                    progress == 3 -> "완료"
                    else -> "다음"
                },
                actions.onNext,
                Modifier.fillMaxWidth(),
                enabled = !busy,
            )
        },
    ) {
        if (progress > 0) {
            GAppBar(
                "",
                onBack =
                    if (progress > 1 &&
                        !busy
                    ) {
                        actions.onBack
                    } else {
                        null
                    },
                padHorizontal = false,
                action = { GText("$progress / 3") },
            )
            GProgressBar(progress / 3f)
        }
        when (step) {
            OnboardingStep.NICKNAME -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
                    GCharacter("f-idle", Modifier.size(64.dp), contentDescription = null)
                    GText("만나서 반가워요!\n뭐라고 부를까요?", Modifier.weight(1f), style = GTheme.typography.title)
                }
                GMemberField(
                    "닉네임",
                    uiState.nickname,
                    actions.onNicknameChange,
                    enabled = !busy,
                    suffix = "${Nickname.length(uiState.nickname)}/${Nickname.MAX_LENGTH}",
                    error = uiState.errors.nickname?.let { OnboardingTexts.nicknameError(it, uiState.nickname) },
                    hint = "2자 이상 12자 이하로 적어 주세요",
                )
                GText(OnboardingTexts.nicknameDescription(uiState.hasSuggestedNickname), color = GTheme.colors.muted)
            }
            OnboardingStep.GOAL -> {
                GText("어떤 목표로\n시작할까요?", style = GTheme.typography.title)
                HealthGoal.entries.forEach { goal ->
                    GSelectionCard(
                        OnboardingTexts.healthGoalTitle(goal),
                        OnboardingTexts.healthGoalDescription(goal),
                        uiState.healthGoal == goal,
                        { if (!busy) actions.onHealthGoalSelect(goal) },
                    )
                }
                if (uiState.errors.healthGoalMissing) GText(OnboardingTexts.HEALTH_GOAL_MISSING, color = GTheme.colors.danger)
                GText("주 몇 번 운동할지는 운동 탭에서 정해요", color = GTheme.colors.muted)
            }
            OnboardingStep.BODY, OnboardingStep.ACTIVITY -> {
                GText("몸 정보를 알려 주세요", style = GTheme.typography.title)
                GCard(Modifier.fillMaxWidth()) {
                    GText("성별", style = GTheme.typography.label)
                    GGenderChoices(uiState.gender, actions.onGenderSelect, !busy)
                    if (uiState.errors.genderMissing) GText(OnboardingTexts.GENDER_MISSING, color = GTheme.colors.danger)
                    GMemberEditableRow(
                        "생년월일",
                        uiState.birthDate,
                        OnboardingTexts.birthDateDisplay(uiState.birthDate),
                        actions.onBirthDateChange,
                        enabled = !busy,
                        error = uiState.errors.birthDate?.let(OnboardingTexts::birthDateError),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        visualTransformation = BirthDateVisualTransformation,
                        sanitize = ::birthDateInput,
                        validate = { birthDateSheetError(it) },
                    )
                    GMemberEditableRow(
                        "키",
                        uiState.height,
                        uiState.height
                            .takeIf { it.isNotBlank() }
                            ?.let { "${it}cm" }
                            .orEmpty(),
                        actions.onHeightChange,
                        enabled = !busy,
                        suffix = "cm",
                        error = uiState.errors.height?.let(OnboardingTexts::heightError),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        sanitize = ::decimalInput,
                        validate = ::heightSheetError,
                        limitHint = OnboardingTexts::heightInputLimit,
                    )
                    GMemberEditableRow(
                        "몸무게",
                        uiState.weight,
                        uiState.weight
                            .takeIf { it.isNotBlank() }
                            ?.let { "${it}kg" }
                            .orEmpty(),
                        actions.onWeightChange,
                        enabled = !busy,
                        suffix = "kg",
                        error = uiState.errors.weight?.let(OnboardingTexts::weightError),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        sanitize = ::weightInput,
                        validate = ::weightSheetError,
                        limitHint = OnboardingTexts::weightInputLimit,
                    )
                    GActivityRow(uiState.activityLevel, actions.onActivityLevelSelect, !busy)
                    if (uiState.errors.activityLevelMissing) GText(OnboardingTexts.ACTIVITY_LEVEL_MISSING, color = GTheme.colors.danger)
                    // 서버가 닉네임을 거절한 경우에도 수정할 입력을 함께 보인다.
                    if (uiState.errors.nickname != null || repairingNickname) {
                        GMemberField(
                            "닉네임",
                            uiState.nickname,
                            actions.onNicknameChange,
                            enabled = !busy,
                            error = uiState.errors.nickname?.let { OnboardingTexts.nicknameError(it, uiState.nickname) },
                        )
                    }
                }
                GText("목표 칼로리를 계산하는 데만 써요", color = GTheme.colors.muted)
            }
            OnboardingStep.MEET -> {
                GMemberHero("heart", height = 280.dp, characterSize = 240.dp)
                GText("${uiState.nickname}님, 꾸기를 만났어요!", style = GTheme.typography.title)
                GCard(Modifier.fillMaxWidth()) {
                    GText("하루 목표", color = GTheme.colors.muted)
                    GText(uiState.dailyTargetKcal?.let(OnboardingTexts::dailyTargetKcal) ?: "계산 중", style = GTheme.typography.number)
                    uiState.healthGoal?.let { GText(OnboardingTexts.healthGoalTitle(it), color = GTheme.colors.primaryInk) }
                }
            }
        }
    }
}

@Composable
internal fun GGenderChoices(
    selected: Gender?,
    onSelect: (Gender) -> Unit,
    enabled: Boolean = true,
) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        Gender.entries.forEach { gender ->
            GChip(OnboardingTexts.genderLabel(gender), selected == gender, { onSelect(gender) }, enabled = enabled)
        }
    }
}

@Composable
internal fun GActivityChoices(
    selected: ActivityLevel?,
    onSelect: (ActivityLevel) -> Unit,
    enabled: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        GText("평소 활동량", style = GTheme.typography.label)
        ActivityLevel.entries.forEach { level ->
            GSelectionCard(
                OnboardingTexts.activityTitle(level),
                OnboardingTexts.activityDescription(level),
                selected == level,
                { if (enabled) onSelect(level) },
            )
        }
    }
}

@Composable
internal fun GActivityRow(
    selected: ActivityLevel?,
    onSelect: (ActivityLevel) -> Unit,
    enabled: Boolean = true,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    GMemberRow("평소 활동량", selected?.let(OnboardingTexts::activityTitle) ?: "골라 주세요", enabled) { open = true }
    if (open) {
        GSheet({ open = false }, "평소 활동량") {
            GActivityChoices(selected, {
                onSelect(it)
                open = false
            }, enabled)
        }
    }
}
