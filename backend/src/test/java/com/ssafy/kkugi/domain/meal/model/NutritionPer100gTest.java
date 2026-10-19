package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.NutritionTest.nutrition;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class NutritionPer100gTest {

    // T4
    @Test
    void 양을_곱해_둘째_자리까지_계산한다() {
        Nutrition amount = per100g("130", "28.1", "2.5", "0.3").amountFor(new FoodAmount(210));

        assertThat(amount).isEqualTo(nutrition("273.00", "59.01", "5.25", "0.63"));
        assertThat(amount.kcal().scale()).isEqualTo(2);
    }

    // T5
    @Test
    void 셋째_자리에서_반올림한다() {
        Nutrition amount = per100g("0", "0", "2.55", "0").amountFor(new FoodAmount(33));

        assertThat(amount.proteinG()).isEqualTo(new BigDecimal("0.84"));
    }

    // T24
    @Test
    void 셋째_자리가_5이면_올린다() {
        Nutrition amount = per100g("0", "0", "2.5", "0").amountFor(new FoodAmount(1));

        assertThat(amount.proteinG()).isEqualTo(new BigDecimal("0.03"));
    }

    static NutritionPer100g per100g(String kcal, String carbohydrate, String protein, String fat) {
        return new NutritionPer100g(
                new BigDecimal(kcal),
                new BigDecimal(carbohydrate),
                new BigDecimal(protein),
                new BigDecimal(fat));
    }
}
