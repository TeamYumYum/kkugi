package com.nyamnyam.feature.member.data.model

import java.math.BigDecimal
import java.time.LocalDate

/**
 * 온보딩에서 서버로 보낼 값. 모두 규칙을 통과해 정리된 값이다(REQ-MEMBER-05, Q-MEMBER-04).
 * 온보딩 API(S15P31E101-33)의 계약이 생기면 Repository 구현이 이 값을 생성 DTO로 바꾼다.
 */
data class OnboardingProfile(
    val nickname: String,
    val healthGoal: HealthGoal,
    val gender: Gender,
    val birthDate: LocalDate,
    val heightCm: BigDecimal,
    val weightKg: BigDecimal,
    val activityLevel: ActivityLevel,
)

/** 온보딩 제출 결과. */
sealed interface OnboardingResult {
    /** 온보딩을 마쳤다 */
    data object Completed : OnboardingResult

    /** 이미 마친 회원이다. 서버는 거절하고 프로필을 바꾸지 않는다. 폰은 홈으로 간다(REQ-MEMBER-06) */
    data object AlreadyOnboarded : OnboardingResult

    /** 네트워크나 서버 문제로 저장하지 못했다. 회원은 그 화면에서 다시 시도한다 */
    data object Failure : OnboardingResult
}
