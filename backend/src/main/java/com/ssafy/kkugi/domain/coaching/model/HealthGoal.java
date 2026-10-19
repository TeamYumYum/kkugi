package com.ssafy.kkugi.domain.coaching.model;

/**
 * 건강 목표. 목표 칼로리 가감, 체중당 단백질, 남은 칼로리의 탄수화물·지방 가중치를 정한다(ai/docs/nutrition-calculation.md ③-⑤). 값 이름은
 * ERD {@code member_profile.health_goal}과 같다.
 */
public enum HealthGoal {
    LOSE(-500, 2.0, 40, 35),
    MAINTAIN(0, 1.6, 50, 25),
    GAIN(300, 2.2, 55, 20);

    final int kcalAdjust;
    final double proteinPerKg;
    final int carbWeight;
    final int fatWeight;

    HealthGoal(int kcalAdjust, double proteinPerKg, int carbWeight, int fatWeight) {
        this.kcalAdjust = kcalAdjust;
        this.proteinPerKg = proteinPerKg;
        this.carbWeight = carbWeight;
        this.fatWeight = fatWeight;
    }
}
