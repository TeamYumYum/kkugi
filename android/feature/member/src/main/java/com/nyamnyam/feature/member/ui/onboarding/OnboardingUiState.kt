package com.nyamnyam.feature.member.ui.onboarding

import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.NicknameError

/**
 * 온보딩 단계. 앞의 세 단계에는 진행 막대가 붙고, 닉네임을 내면 꾸기 첫 만남으로 간다.
 * 식습관 단계는 회원 모델에 저장할 자리가 없어 두지 않는다(플랜 7장 Q3).
 */
enum class OnboardingStep(
    /** 진행 막대의 칸 번호. 막대가 없는 단계는 null */
    val progress: Int?,
) {
    GOAL(1),
    BODY(2),
    ACTIVITY(3),
    NICKNAME(null),
    MEET(null),
    ;

    companion object {
        /** 진행 막대의 칸 수 */
        const val PROGRESS_TOTAL = 3
    }
}

/**
 * [OnboardingScreen]이 그리는 불변 상태. 입력은 화면에 보이는 글자 그대로 들고, 규칙 확인은 "다음"을 누를 때 한다.
 *
 * @property birthDate 생년월일 숫자(최대 8자리). 화면에서는 점을 넣어 보여 준다
 * @property errors "다음"을 눌렀을 때 틀린 항목. 그 항목을 고치면 지운다
 * @property isSubmitting 온보딩을 서버에 내는 중
 * @property loginRequired 토큰이 통하지 않아 다시 로그인해야 한다. 화면이 안내한 뒤 로그인으로 간다.
 * 화면 회전에도 남도록 이벤트가 아니라 상태로 든다
 * @property dailyTargetKcal 마지막 단계에서 읽은 하루 목표 칼로리(S15P31E101-333). 서버 값이라 저장하지 않는다. null이면 "계산 중"이다
 */
data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.GOAL,
    val healthGoal: HealthGoal? = null,
    val gender: Gender? = null,
    val birthDate: String = "",
    val height: String = "",
    val weight: String = "",
    val activityLevel: ActivityLevel? = null,
    val nickname: String = "",
    val hasSuggestedNickname: Boolean = false,
    val errors: OnboardingErrors = OnboardingErrors(),
    val isSubmitting: Boolean = false,
    val loginRequired: Boolean = false,
    val dailyTargetKcal: Int? = null,
) {
    /** 시스템 뒤로 가기를 이 화면이 받을지. 첫 단계에서는 받지 않는다 */
    val handlesBack: Boolean get() = step != OnboardingStep.GOAL
}

/** 단계별로 틀린 항목. null이나 false면 문제없다. */
data class OnboardingErrors(
    val healthGoalMissing: Boolean = false,
    val genderMissing: Boolean = false,
    val birthDate: BirthDateError? = null,
    val height: MeasureError? = null,
    val weight: MeasureError? = null,
    val activityLevelMissing: Boolean = false,
    val nickname: NicknameError? = null,
)

/** 화면이 한 번만 처리하는 일. */
sealed interface OnboardingEvent {
    /** 온보딩을 마쳤거나 이미 마친 회원이다. 홈으로 간다 */
    data object Finished : OnboardingEvent

    /** 저장하지 못했다. 다시 시도할 수 있게 안내한다 */
    data object SubmitFailed : OnboardingEvent
}
