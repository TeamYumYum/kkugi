package com.ssafy.kkugi.domain.coaching.model;

import java.math.BigDecimal;

/**
 * 기본 공식의 결과. 목표 칼로리(kcal)와 탄수화물·단백질·지방(g)은 소수 첫째 자리로 반올림한 값이다. {@code estimate}는 첫 추정 상태이고, {@code
 * goalCheckNeeded}는 BMI 경계 때문에 유지 속도로 계산했는지다(Q-COACH-01, 2026-11-03).
 */
public record NutritionTarget(
        BigDecimal targetKcal,
        BigDecimal carbG,
        BigDecimal proteinG,
        BigDecimal fatG,
        MacroRatio ratio,
        EstimateState estimate,
        boolean goalCheckNeeded) {}
