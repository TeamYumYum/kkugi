package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** 음식의 100그램당 영양. 영양 정보와 원시 값이 같지만 뜻이 다르므로 따로 둔다. 음식 항목은 저장할 때의 값을 시점 값으로 보관한다. */
@Embeddable
public record NutritionPer100g(
        @Column(name = "kcal_per_100g", precision = 8, scale = 2) BigDecimal kcal,
        @Column(name = "carbohydrate_g_per_100g", precision = 8, scale = 2)
                BigDecimal carbohydrateG,
        @Column(name = "protein_g_per_100g", precision = 8, scale = 2) BigDecimal proteinG,
        @Column(name = "fat_g_per_100g", precision = 8, scale = 2) BigDecimal fatG) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public NutritionPer100g {
        kcal = Nutrition.normalize(kcal, "칼로리");
        carbohydrateG = Nutrition.normalize(carbohydrateG, "탄수화물");
        proteinG = Nutrition.normalize(proteinG, "단백질");
        fatG = Nutrition.normalize(fatG, "지방");
    }

    /** 100그램당 값에 그램 수를 100으로 나눈 값을 곱하고, 셋째 자리에서 반올림한다(Q-MEAL-04·19). */
    public Nutrition amountFor(FoodAmount amount) {
        return new Nutrition(
                scale(kcal, amount),
                scale(carbohydrateG, amount),
                scale(proteinG, amount),
                scale(fatG, amount));
    }

    private static BigDecimal scale(BigDecimal per100g, FoodAmount amount) {
        return per100g.multiply(BigDecimal.valueOf(amount.grams()))
                .divide(HUNDRED, Nutrition.SCALE, RoundingMode.HALF_UP);
    }
}
