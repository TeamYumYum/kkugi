package com.nyamnyam.feature.member.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeSize
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiListHeader
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiRadioMark
import com.nyamnyam.designsystem.component.KkugiSegmentedButton
import com.nyamnyam.designsystem.component.KkugiSelectBox
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal

// 아래 크기는 화면 설계(screens/start.js)의 온보딩 값이다. 규격 토큰에 없는 구성 요소 크기만 이름을 붙여 둔다.

/** 선택 상자 목록의 세로 간격. `KkugiSelectBox` 사용법이 정한 값이다 */
private val SELECT_BOX_GAP = 10.dp

/** 선택지 묶음 아래 오류 줄의 느낌표 아이콘. 입력창 오류 줄과 같은 14dp다 */
private val ERROR_ICON_SIZE = 14.dp

/** 첫 만남에서 꾸기 그림 자리(`nyam(150)`)의 지름. 캐릭터 부품이 생기기 전까지 연한 주황 원과 아이콘으로 둔다 */
private val CHARACTER_SLOT_SIZE = 150.dp

/** 꾸기 그림 자리 안의 아이콘 크기 */
private val CHARACTER_ICON_SIZE = 64.dp

/** 목록 줄 앞 아이콘 크기(ob-meet) */
private val LIST_ICON_SIZE = 20.dp

/** 화면 좌우 여백 16(규격 6.2). 스스로 안쪽 여백을 가진 목록 줄과 머리에는 붙이지 않는다 */
private val Gutter = Modifier.padding(horizontal = KkugiTheme.spacing.globalGutter)

/** 1/3 건강 목표(ob-goal). 감량·유지·증량 중 하나를 고른다. */
@Composable
internal fun GoalStep(
    uiState: OnboardingUiState,
    actions: OnboardingActions,
) {
    OnboardingTitle(
        stepLabel = OnboardingTexts.stepLabel(OnboardingStep.GOAL),
        title = "어떤 몸을 만들고 싶어요?",
        description = "목표에 맞춰 꾸기가 하루 칼로리를 정해요.",
    )
    Column(
        modifier = Gutter.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(SELECT_BOX_GAP),
    ) {
        HealthGoal.entries.forEach { goal ->
            KkugiSelectBox(
                title = OnboardingTexts.healthGoalTitle(goal),
                description = OnboardingTexts.healthGoalDescription(goal),
                icon = healthGoalIcon(goal),
                selected = uiState.healthGoal == goal,
                onClick = { actions.onHealthGoalSelect(goal) },
            )
        }
    }
    if (uiState.errors.healthGoalMissing) {
        ChoiceError(text = OnboardingTexts.HEALTH_GOAL_MISSING, modifier = Gutter)
    }
}

private fun healthGoalIcon(goal: HealthGoal): Int =
    when (goal) {
        HealthGoal.LOSE -> KkugiIcons.needleScale
        HealthGoal.MAINTAIN -> KkugiIcons.heart
        HealthGoal.GAIN -> KkugiIcons.dumbbell
    }

/**
 * 2/3 신체 정보(ob-body). 성별, 생년월일, 키, 몸무게는 모두 필수다. 목표 체중은 회원 모델에 없어 두지 않는다(플랜 7장 Q3).
 * 성별은 화면 설계대로 분할 버튼이다. 아직 고르지 않았으면 선택 없음(null)으로 둔다.
 */
@Composable
internal fun BodyStep(
    uiState: OnboardingUiState,
    actions: OnboardingActions,
) {
    val spacing = KkugiTheme.spacing
    val errors = uiState.errors
    OnboardingTitle(
        stepLabel = OnboardingTexts.stepLabel(OnboardingStep.BODY),
        title = "몸 정보를 알려 주세요",
        description = "하루 필요한 칼로리를 계산할 때만 써요.",
    )
    Column(modifier = Gutter) {
        FieldLabel(text = "성별")
        KkugiSegmentedButton(
            options = Gender.entries.map(OnboardingTexts::genderLabel),
            selectedIndex = uiState.gender?.ordinal,
            onSelect = { actions.onGenderSelect(Gender.entries[it]) },
        )
        if (errors.genderMissing) {
            ChoiceError(text = OnboardingTexts.GENDER_MISSING, modifier = Modifier)
        }
        Spacer(modifier = Modifier.height(spacing.x6))
        KkugiTextField(
            value = uiState.birthDate,
            onValueChange = actions.onBirthDateChange,
            label = "생년월일",
            placeholder = "예: 1998.03.14",
            description = "숫자만 입력하면 점을 자동으로 넣어요",
            errorMessage = errors.birthDate?.let(OnboardingTexts::birthDateError),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            visualTransformation = BirthDateVisualTransformation,
        )
        Spacer(modifier = Modifier.height(spacing.x6))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.x2)) {
            KkugiTextField(
                value = uiState.height,
                onValueChange = actions.onHeightChange,
                modifier = Modifier.weight(1f),
                label = "키",
                unit = "cm",
                errorMessage = errors.height?.let(OnboardingTexts::heightError),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            )
            KkugiTextField(
                value = uiState.weight,
                onValueChange = actions.onWeightChange,
                modifier = Modifier.weight(1f),
                label = "몸무게",
                unit = "kg",
                errorMessage = errors.weight?.let(OnboardingTexts::weightError),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            )
        }
    }
}

/**
 * 3/3 활동량(ob-activity). 다섯 단계 중 하나는 필수다. 아래의 운동 습관과 워치 보유는 회원 모델에 없어 두지 않는다(플랜 7장 Q3).
 */
@Composable
internal fun ActivityStep(
    uiState: OnboardingUiState,
    actions: OnboardingActions,
) {
    OnboardingTitle(
        stepLabel = OnboardingTexts.stepLabel(OnboardingStep.ACTIVITY),
        title = "평소 얼마나 움직이세요?",
        description = "하루 목표 칼로리를 정할 때 써요.",
    )
    // 목록 줄과 머리는 좌우 16 안쪽 여백을 스스로 가지므로 화면 여백을 붙이지 않는다
    Column(modifier = Modifier.selectableGroup()) {
        KkugiListHeader(text = "하루 활동량")
        ActivityLevel.entries.forEach { level ->
            val selected = uiState.activityLevel == level
            KkugiListItem(
                title = OnboardingTexts.activityTitle(level),
                detail = OnboardingTexts.activityDescription(level),
                suffix = { KkugiRadioMark(selected = selected) },
                onClick = { actions.onActivityLevelSelect(level) },
                role = Role.RadioButton,
                checked = selected,
            )
        }
    }
    if (uiState.errors.activityLevelMissing) {
        ChoiceError(text = OnboardingTexts.ACTIVITY_LEVEL_MISSING, modifier = Gutter)
    }
}

/** 닉네임(ob-nick). 필수 입력이라 건너뛰기가 없다. 소셜 계정 이름이 있으면 미리 채워져 있다(Q-MEMBER-07). */
@Composable
internal fun NicknameStep(
    uiState: OnboardingUiState,
    actions: OnboardingActions,
) {
    OnboardingTitle(
        title = "꾸기가 뭐라고 부르면 될까요?",
        description = OnboardingTexts.nicknameDescription(uiState.hasSuggestedNickname),
    )
    KkugiTextField(
        value = uiState.nickname,
        onValueChange = actions.onNicknameChange,
        modifier = Gutter,
        label = "닉네임",
        description = "2~12자. 다른 사람과 같은 이름도 괜찮아요",
        errorMessage = uiState.errors.nickname?.let { OnboardingTexts.nicknameError(it, uiState.nickname) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    )
}

/**
 * 꾸기 첫 만남(ob-meet)의 간단 판(플랜 7장 Q4). 꾸기 그림 자리는 연한 주황 원과 아이콘으로, 하루 목표는 Coaching이
 * 계산하기 전이라 "계산 중"으로 둔다(규격 4장). 스트릭은 온보딩 직후라 언제나 0이다.
 * 하루 목표를 읽으면 값을 보이고 계산 중 안내를 감춘다(S15P31E101-333).
 */
@Composable
internal fun MeetStep(
    nickname: String,
    dailyTargetKcal: Int? = null,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    Column(modifier = Gutter.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(modifier = Modifier.height(spacing.x10))
        KkugiBadge(text = "준비 완료", tone = KkugiBadgeTone.Brand)
        Spacer(modifier = Modifier.height(spacing.x3))
        Text(
            text = OnboardingTexts.meetTitle(nickname),
            color = colors.fgNeutral,
            style = typography.t9.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.betweenText))
        Text(
            text = "오늘부터 같이 먹고 같이 움직여요",
            color = colors.fgNeutralMuted,
            style = typography.t5,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.x6))
        Box(
            modifier = Modifier.size(CHARACTER_SLOT_SIZE).background(colors.bgBrandWeak, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            KkugiIcon(
                icon = KkugiIcons.sparkle2Fill,
                contentDescription = "꾸기",
                size = CHARACTER_ICON_SIZE,
                tint = colors.fgBrand,
            )
        }
        Spacer(modifier = Modifier.height(spacing.x6))
        KkugiBadge(text = "오늘부터 식단 스트릭 0일 · 운동 스트릭 0주", size = KkugiBadgeSize.Large)
    }
    Spacer(modifier = Modifier.height(spacing.x6))
    KkugiListItem(
        title = "하루 목표",
        prefix = {
            KkugiIcon(icon = KkugiIcons.flameFill, contentDescription = null, size = LIST_ICON_SIZE, tint = colors.fgBrand)
        },
        suffix = {
            if (dailyTargetKcal == null) {
                Text(text = "계산 중", color = colors.fgNeutralSubtle, style = typography.t5)
            } else {
                Text(
                    text = OnboardingTexts.dailyTargetKcal(dailyTargetKcal),
                    modifier =
                        Modifier.semantics {
                            contentDescription =
                                OnboardingTexts.dailyTargetKcal(dailyTargetKcal).replace("kcal", "킬로칼로리")
                        },
                    color = colors.fgNeutral,
                    style = typography.t5.copy(fontWeight = FontWeight.Bold),
                )
            }
        },
    )
    if (dailyTargetKcal == null) {
        Spacer(modifier = Modifier.height(spacing.x3))
        KkugiCallout(
            text = "하루 목표를 계산하고 있어요. 홈에서 볼 수 있어요.",
            modifier = Gutter,
            tone = KkugiCalloutTone.Informative,
        )
    }
}

/** 선택지 묶음의 이름. 입력창 라벨과 같은 모양이다. 프로필 화면도 쓴다. */
@Composable
internal fun FieldLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = KkugiTheme.spacing.x2),
        color = KkugiTheme.colors.fgNeutral,
        style = KkugiTheme.typography.t5,
    )
}

/**
 * 선택지 묶음 아래 오류 한 줄. 입력창 오류 줄과 같은 모양이고, 나타나면 스크린 리더가 읽는다.
 */
@Composable
private fun ChoiceError(
    text: String,
    modifier: Modifier,
) {
    val colors = KkugiTheme.colors
    Row(
        modifier =
            modifier
                .padding(start = 2.dp, top = KkugiTheme.spacing.x2, end = 2.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x1),
    ) {
        KkugiIcon(
            icon = KkugiIcons.exclamationmarkCircleFill,
            contentDescription = null,
            modifier = Modifier.padding(top = 2.dp),
            size = ERROR_ICON_SIZE,
            tint = colors.fgCritical,
        )
        Text(text = text, color = colors.fgCritical, style = KkugiTheme.typography.t4)
    }
}
