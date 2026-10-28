package com.nyamnyam.feature.member.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiOnboardingProgress
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.NicknameError

/** 스낵바가 하단 고정 버튼 영역(높이 72) 위에 뜨도록 띄우는 간격 */
private val SNACKBAR_BOTTOM_OFFSET = 76.dp

/** 스낵바 좌우 여백 */
private val SNACKBAR_SIDE_PADDING = 8.dp

/** 온보딩 화면이 받는 사용자 동작. 단계 화면마다 필요한 것만 쓴다. */
class OnboardingActions(
    val onHealthGoalSelect: (HealthGoal) -> Unit = {},
    val onGenderSelect: (Gender) -> Unit = {},
    val onBirthDateChange: (String) -> Unit = {},
    val onHeightChange: (String) -> Unit = {},
    val onWeightChange: (String) -> Unit = {},
    val onActivityLevelSelect: (ActivityLevel) -> Unit = {},
    val onNicknameChange: (String) -> Unit = {},
    val onNext: () -> Unit = {},
    val onBack: () -> Unit = {},
)

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집과 일회성 이벤트 처리는 [OnboardingRoute]가 맡는다.
 *
 * 화면 구조는 규격 6.2를 따른다. 앱바, 진행 막대, 제목 영역(단계 표시, 제목, 설명), 본문, 하단 고정 버튼 하나다.
 * 필수 단계라 건너뛰기는 없다(규격 6.3). 첫 만남은 앱바와 진행 막대 없이 본문과 버튼만 둔다.
 */
@Composable
fun OnboardingScreen(
    uiState: OnboardingUiState,
    actions: OnboardingActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = KkugiTheme.spacing
    val step = uiState.step
    Box(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (step != OnboardingStep.MEET) {
                KkugiAppBar(title = null, onBack = if (uiState.handlesBack) actions.onBack else null)
            }
            step.progress?.let { progress ->
                KkugiOnboardingProgress(
                    step = progress,
                    total = OnboardingStep.PROGRESS_TOTAL,
                    modifier = Modifier.padding(horizontal = spacing.globalGutter),
                )
            }
            // 좌우 여백 16은 단계 본문이 정한다. 목록 줄은 스스로 좌우 16 안쪽 여백을 가져 화면 끝까지 닿아야 한다
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
            ) {
                when (step) {
                    OnboardingStep.GOAL -> GoalStep(uiState, actions)
                    OnboardingStep.BODY -> BodyStep(uiState, actions)
                    OnboardingStep.ACTIVITY -> ActivityStep(uiState, actions)
                    OnboardingStep.NICKNAME -> NicknameStep(uiState, actions)
                    OnboardingStep.MEET -> MeetStep(nickname = uiState.nickname, dailyTargetKcal = uiState.dailyTargetKcal)
                }
                Spacer(modifier = Modifier.height(spacing.x6))
            }
            KkugiBottomCta {
                KkugiButton(
                    text = ctaText(step),
                    onClick = actions.onNext,
                    modifier = Modifier.fillMaxWidth(),
                    loading = uiState.isSubmitting,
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

private fun ctaText(step: OnboardingStep): String =
    when (step) {
        OnboardingStep.GOAL, OnboardingStep.BODY, OnboardingStep.ACTIVITY -> "다음"
        OnboardingStep.NICKNAME -> "시작하기"
        OnboardingStep.MEET -> "홈으로 가기"
    }

/**
 * 제목 영역(규격 6.2). 단계 표시 `t4` `fg-brand`, 제목 `t9` Bold, 설명 `t5` `fg-neutral-muted`. 제목과 설명 사이 6.
 * 앱바(또는 진행 막대)와 제목 사이는 20, 제목 영역과 본문 사이는 24다.
 */
@Composable
internal fun OnboardingTitle(
    title: String,
    description: String,
    stepLabel: String? = null,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    Column(modifier = Modifier.padding(start = spacing.globalGutter, top = spacing.navToTitle, end = spacing.globalGutter)) {
        if (stepLabel != null) {
            Text(text = stepLabel, color = colors.fgBrand, style = typography.t4.copy(fontWeight = FontWeight.Bold))
            Spacer(modifier = Modifier.height(spacing.betweenText))
        }
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            color = colors.fgNeutral,
            style = typography.t9.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(modifier = Modifier.height(spacing.betweenText))
        Text(text = description, color = colors.fgNeutralMuted, style = typography.t5)
    }
    Spacer(modifier = Modifier.height(spacing.x6))
}

@Preview(name = "1/3 목표", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingGoalPreview() {
    KkugiTheme {
        OnboardingScreen(uiState = OnboardingUiState(healthGoal = HealthGoal.LOSE), actions = OnboardingActions())
    }
}

@Preview(name = "1/3 목표 · 고르지 않음", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingGoalErrorPreview() {
    KkugiTheme {
        OnboardingScreen(
            uiState = OnboardingUiState(errors = OnboardingErrors(healthGoalMissing = true)),
            actions = OnboardingActions(),
        )
    }
}

@Preview(name = "2/3 신체 정보", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingBodyPreview() {
    KkugiTheme {
        OnboardingScreen(
            uiState =
                OnboardingUiState(
                    step = OnboardingStep.BODY,
                    gender = Gender.FEMALE,
                    birthDate = "19980314",
                    height = "163",
                    weight = "61.4",
                ),
            actions = OnboardingActions(),
        )
    }
}

@Preview(name = "2/3 신체 정보 · 오류", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingBodyErrorPreview() {
    KkugiTheme {
        OnboardingScreen(
            uiState =
                OnboardingUiState(
                    step = OnboardingStep.BODY,
                    birthDate = "20270101",
                    height = "99",
                    errors =
                        OnboardingErrors(
                            genderMissing = true,
                            birthDate = BirthDateError.FUTURE,
                            height = MeasureError.OUT_OF_RANGE,
                            weight = MeasureError.REQUIRED,
                        ),
                ),
            actions = OnboardingActions(),
        )
    }
}

@Preview(name = "3/3 활동량", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingActivityPreview() {
    KkugiTheme {
        OnboardingScreen(
            uiState = OnboardingUiState(step = OnboardingStep.ACTIVITY, activityLevel = ActivityLevel.MODERATE),
            actions = OnboardingActions(),
        )
    }
}

@Preview(name = "닉네임 · 오류", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingNicknameErrorPreview() {
    KkugiTheme {
        OnboardingScreen(
            uiState =
                OnboardingUiState(
                    step = OnboardingStep.NICKNAME,
                    nickname = "꾸준히기록하는지현이에요!",
                    hasSuggestedNickname = true,
                    errors = OnboardingErrors(nickname = NicknameError.TOO_LONG),
                ),
            actions = OnboardingActions(),
        )
    }
}

@Preview(name = "꾸기 첫 만남", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingMeetPreview() {
    KkugiTheme {
        OnboardingScreen(
            uiState = OnboardingUiState(step = OnboardingStep.MEET, nickname = "지현"),
            actions = OnboardingActions(),
        )
    }
}

@Preview(name = "꾸기 첫 만남 · 하루 목표", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingMeetTargetPreview() {
    KkugiTheme {
        OnboardingScreen(
            uiState = OnboardingUiState(step = OnboardingStep.MEET, nickname = "지현", dailyTargetKcal = 1850),
            actions = OnboardingActions(),
        )
    }
}
