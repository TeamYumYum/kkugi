package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/**
 * 음식의 100그램당 영양. 영양 정보와 원시 값이 같지만 뜻과 자릿수가 달라 따로 둔다. 음식 목록의 값대로 소수 둘째 자리까지 두고, 음식 항목은 저장할 때의 값을 시점
 * 값으로 보관한다.
 */
@Embeddable
public record NutritionPer100g(
        @Column(name = "kcal_per_100g", precision = 8, scale = 2) BigDecimal kcal,
        @Column(name = "carbohydrate_g_per_100g", precision = 8, scale = 2)
                BigDecimal carbohydrateG,
        @Column(name = "protein_g_per_100g", precision = 8, scale = 2) BigDecimal proteinG,
        @Column(name = "fat_g_per_100g", precision = 8, scale = 2) BigDecimal fatG) {

    static final int SCALE = 2;

    /** 음식 목록에 없는 음식의 100그램당 영양. */
    public static final NutritionPer100g ZERO =
            new NutritionPer100g(
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public NutritionPer100g {
        kcal = Nutrition.normalize(kcal, SCALE, "칼로리");
        carbohydrateG = Nutrition.normalize(carbohydrateG, SCALE, "탄수화물");
        proteinG = Nutrition.normalize(proteinG, SCALE, "단백질");
        fatG = Nutrition.normalize(fatG, SCALE, "지방");
    }

    /** 100그램당 값에 그램 수를 곱하고 100으로 나눈다. 이 계산은 정확하게 하고, 반올림은 영양 정보가 화면 자릿수로 한 번만 한다(Q-MEAL-04·19). */
    public Nutrition amountFor(FoodAmount amount) {
        return new Nutrition(
                scale(kcal, amount),
                scale(carbohydrateG, amount),
                scale(proteinG, amount),
                scale(fatG, amount));
    }

    private static BigDecimal scale(BigDecimal per100g, FoodAmount amount) {
        return per100g.multiply(BigDecimal.valueOf(amount.grams())).movePointLeft(2);
    }
}
