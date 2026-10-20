package com.ssafy.kkugi.domain.member.model;

/**
 * 활동량 다섯 단계({@code member_profile.activity_level}, ERD 2장). 온보딩 필수 항목이다(Q-MEMBER-04). 값 이름은
 * Coaching과 같지만 공유하지 않는다(ADR-0021).
 */
public enum ActivityLevel {
    SEDENTARY,
    LIGHT,
    MODERATE,
    ACTIVE,
    VERY_ACTIVE
}
