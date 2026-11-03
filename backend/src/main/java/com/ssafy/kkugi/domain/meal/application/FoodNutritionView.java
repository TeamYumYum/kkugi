package com.ssafy.kkugi.domain.meal.application;

import java.math.BigDecimal;

/** 음식의 100그램당 영양과 제공량. 제공량이 없으면 null이다. */
public record FoodNutritionView(
        long id,
        String name,
        BigDecimal kcal,
        BigDecimal carbohydrateG,
        BigDecimal proteinG,
        BigDecimal fatG,
        Integer servingGrams) {}
