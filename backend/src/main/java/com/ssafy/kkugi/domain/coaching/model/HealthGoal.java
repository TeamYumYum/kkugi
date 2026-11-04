package com.ssafy.kkugi.domain.coaching.model;

/**
 * 건강 목표. 주당 체중 변화율, 체중당 단백질, 남은 칼로리의 탄수화물·지방 가중치를 정한다(ai/docs/nutrition-calculation.md ③-⑤). 값 이름은
 * ERD {@code member_profile.health_goal}과 같다. 변화율은 주간 재조정(ai/app/services/adjust_service.py)과 같은
 * 값이다(Q-COACH-01, 2026-11-03).
 */
public enum HealthGoal {
    LOSE(-0.5, 2.0, 40, 35),
    MAINTAIN(0, 1.6, 50, 25),
    GAIN(0.25, 2.2, 55, 20);

    /** 주당 체중 변화율(%). 하루 열량으로는 체중 × 율 ÷ 100 × 7,700 ÷ 7이다. */
    final double weeklyRatePercent;

    final double proteinPerKg;
    final int carbWeight;
    final int fatWeight;

    HealthGoal(double weeklyRatePercent, double proteinPerKg, int carbWeight, int fatWeight) {
        this.weeklyRatePercent = weeklyRatePercent;
        this.proteinPerKg = proteinPerKg;
        this.carbWeight = carbWeight;
        this.fatWeight = fatWeight;
    }
}
