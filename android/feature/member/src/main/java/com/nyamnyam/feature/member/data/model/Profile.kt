package com.nyamnyam.feature.member.data.model

import java.math.BigDecimal
import java.time.LocalDate

/**
 * 회원 프로필(REQ-MEMBER-08). 서버에서 읽은 값이자, 프로필 화면이 규칙을 통과시킨 뒤 서버로 보내는 값이다.
 * 수정 API는 프로필을 통째로 바꾸므로 고치지 않은 항목도 함께 보낸다(계약 `updateProfile`).
 */
data class MemberProfile(
    val nickname: String,
    val healthGoal: HealthGoal,
    val gender: Gender,
    val birthDate: LocalDate,
    val heightCm: BigDecimal,
    val weightKg: BigDecimal,
    val activityLevel: ActivityLevel,
)

/** 프로필 조회 결과. */
sealed interface ProfileLoadResult {
    data class Loaded(
        val profile: MemberProfile,
    ) : ProfileLoadResult

    /** 토큰이 통하지 않는다(`UNAUTHORIZED`·`AUTH_TOKEN_EXPIRED`). 다시 로그인한다 */
    data object LoginRequired : ProfileLoadResult

    /** 서버가 온보딩 전 회원으로 본다(403 `MEMBER_NOT_ONBOARDED`). 온보딩으로 간다 */
    data object OnboardingRequired : ProfileLoadResult

    /** 네트워크나 서버 문제로 읽지 못했다. 회원은 그 화면에서 다시 시도한다 */
    data object Failure : ProfileLoadResult
}

/** 프로필 저장 결과. */
sealed interface ProfileUpdateResult {
    /**
     * 저장했다
     *
     * @property profile 서버가 정리해 저장한 값. 닉네임 공백 정리와 키·몸무게 반올림이 반영되어 있다
     */
    data class Updated(
        val profile: MemberProfile,
    ) : ProfileUpdateResult

    /** 서버가 입력 규칙으로 거절했다. 폰이 먼저 확인하므로 두 규칙이 어긋났을 때만 온다 */
    data class Rejected(
        val reason: OnboardingRejection,
    ) : ProfileUpdateResult

    /** 토큰이 통하지 않는다. 다시 로그인한다 */
    data object LoginRequired : ProfileUpdateResult

    /** 서버가 온보딩 전 회원으로 본다. 온보딩으로 간다 */
    data object OnboardingRequired : ProfileUpdateResult

    /** 네트워크나 서버 문제로 저장하지 못했다. 입력은 그대로 두고 다시 시도한다 */
    data object Failure : ProfileUpdateResult
}
