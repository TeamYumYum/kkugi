package com.ssafy.kkugi.domain.meal.application;

import java.math.BigDecimal;

/** 역할 표의 원본 식품코드를 제공 중인 음식에 연결한다(S15P31E101-583). */
public record LastMealFoodView(
        long id,
        String sourceId,
        String name,
        BigDecimal kcal,
        BigDecimal carbohydrateG,
        BigDecimal proteinG,
        BigDecimal fatG,
        Integer servingGrams,
        boolean branded) {}
