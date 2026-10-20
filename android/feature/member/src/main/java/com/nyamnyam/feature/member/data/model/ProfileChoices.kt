package com.nyamnyam.feature.member.data.model

// 온보딩과 프로필에서 고르는 값. 값 이름은 서버 회원 모델(member_profile)과 같다(모델 문서 1.1, Q-MEMBER-04).

/** 건강 목표. 감량, 유지, 증량 중 하나다(REQ-MEMBER-05). */
enum class HealthGoal {
    LOSE,
    MAINTAIN,
    GAIN,
}

/** 성별. 남성 또는 여성이다(Q-MEMBER-04). */
enum class Gender {
    MALE,
    FEMALE,
}

/** 하루 활동량 다섯 단계. 목표 칼로리 공식의 활동 계수 입력이라 기본값으로 대신하지 않는다(Q-MEMBER-04). */
enum class ActivityLevel {
    SEDENTARY,
    LIGHT,
    MODERATE,
    ACTIVE,
    VERY_ACTIVE,
}
