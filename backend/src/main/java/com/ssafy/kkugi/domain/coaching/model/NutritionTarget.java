package com.ssafy.kkugi.domain.coaching.model;

import java.math.BigDecimal;

/** 기본 공식의 결과. 목표 칼로리(kcal)와 탄수화물·단백질·지방(g)은 소수 첫째 자리로 반올림한 값이다. */
public record NutritionTarget(
        BigDecimal targetKcal,
        BigDecimal carbG,
        BigDecimal proteinG,
        BigDecimal fatG,
        MacroRatio ratio) {}
