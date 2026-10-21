package com.nyamnyam.feature.member.data.model

import java.math.BigDecimal
import java.time.LocalDate

/**
 * 온보딩에서 서버로 보낼 값. 모두 규칙을 통과해 정리된 값이다(REQ-MEMBER-05, Q-MEMBER-04).
 * Repository 구현이 이 값을 온보딩 API의 생성 DTO로 바꾼다.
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
    /**
     * 온보딩을 마쳤다
     *
     * @property nickname 서버가 정리해 저장한 닉네임. 첫 만남 화면에 보여 준다
     */
    data class Completed(
        val nickname: String,
    ) : OnboardingResult

    /** 이미 마친 회원이다. 서버는 거절하고 프로필을 바꾸지 않는다. 폰은 홈으로 간다(REQ-MEMBER-06) */
    data object AlreadyOnboarded : OnboardingResult

    /** 서버가 입력 규칙으로 거절했다. 폰이 먼저 확인하므로 두 규칙이 어긋났을 때만 온다 */
    data class Rejected(
        val reason: OnboardingRejection,
    ) : OnboardingResult

    /** 토큰이 통하지 않거나(`UNAUTHORIZED`·`AUTH_TOKEN_EXPIRED`) 회원이 없다(`NOT_FOUND`). 다시 시도해도 풀리지 않으므로 다시 로그인한다 */
    data object LoginRequired : OnboardingResult

    /** 네트워크나 서버 문제로 저장하지 못했다. 회원은 그 화면에서 다시 시도한다 */
    data object Failure : OnboardingResult
}

/** 서버가 온보딩이나 프로필 수정을 거절한 입력 규칙. 서버 오류 코드 `MEMBER_*`(400)와 하나씩 대응한다 */
enum class OnboardingRejection {
    NICKNAME_LENGTH,
    NICKNAME_CHARACTER,
    HEIGHT_OUT_OF_RANGE,
    WEIGHT_OUT_OF_RANGE,
    BIRTH_DATE_IN_FUTURE,
    UNDER_MIN_AGE,
}
