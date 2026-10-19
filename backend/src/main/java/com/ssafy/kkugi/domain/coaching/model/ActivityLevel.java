package com.ssafy.kkugi.domain.coaching.model;

/**
 * 활동량. 온보딩 필수 입력이다(Q-MEMBER-04). 기초대사량에 곱하는 계수를 갖는다(ai/docs/nutrition-calculation.md ②). 값 이름은 ERD
 * {@code member_profile.activity_level}과 같다.
 */
public enum ActivityLevel {
    SEDENTARY(1.2),
    LIGHT(1.375),
    MODERATE(1.55),
    ACTIVE(1.725),
    VERY_ACTIVE(1.9);

    final double multiplier;

    ActivityLevel(double multiplier) {
        this.multiplier = multiplier;
    }
}
